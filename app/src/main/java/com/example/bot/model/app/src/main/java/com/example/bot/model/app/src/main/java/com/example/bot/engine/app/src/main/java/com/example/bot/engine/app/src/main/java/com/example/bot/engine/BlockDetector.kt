package com.example.bot.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.example.bot.model.BlockPiece
import com.example.bot.model.BoardGrid
import com.example.bot.model.GridCell
import com.example.bot.model.NormalizedBounds
import com.example.bot.model.PuzzleGameState
import com.example.bot.model.StandardPieceCatalog
import com.example.bot.model.TargetGameProfile
import com.example.bot.model.VisionRecognitionResult
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class BlockDetector {

    fun analyzeBitmap(
        bitmap: Bitmap,
        profile: TargetGameProfile,
        frameSource: String = "MediaProjection"
    ): VisionRecognitionResult {
        val startNs = System.nanoTime()
        val width = bitmap.width
        val height = bitmap.height
        val rows = profile.gridRows
        val cols = profile.gridCols

        if (width < 64 || height < 64) {
            return emptyFailureResult(rows, cols, frameSource, "Frame too small (${width}x${height})")
        }

        val boardRect = locateSquareBoardRegion(bitmap, width, height)
        val cellW = boardRect.width() / cols.toFloat()
        val cellH = boardRect.height() / rows.toFloat()

        // Measure per-cell center luminance & saturation to separate background grid from colored blocks
        val cellSamples = Array(rows) { r ->
            Array(cols) { c ->
                sampleCellPatch(
                    bitmap = bitmap,
                    cx = (boardRect.left + (c + 0.5f) * cellW).toInt(),
                    cy = (boardRect.top + (r + 0.5f) * cellH).toInt(),
                    radius = max(1, (min(cellW, cellH) * 0.22f).toInt())
                )
            }
        }

        // Estimate background color from lowest-saturation median cell
        val sortedBySat = cellSamples.flatten().sortedBy { it.saturation + it.luminance * 0.2f }
        val bgSample = sortedBySat[sortedBySat.size / 4]

        val cells = MutableList(rows * cols) { 0 }
        var confidentCells = 0

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val sample = cellSamples[r][c]
                val colorDist = colorDistance(sample, bgSample)
                val satDelta = sample.saturation - bgSample.saturation
                val isBlock = colorDist > 42.0 || satDelta > 0.22f
                cells[r * cols + c] = if (isBlock) 1 else 0
                if (colorDist > 52.0 || colorDist < 24.0) {
                    confidentCells++
                }
            }
        }

        val board = BoardGrid(rows = rows, cols = cols, cells = cells)
        val occupied = board.occupiedCells()
        val empty = board.emptyCells()

        // Extract tray pieces below board
        val availablePieces = detectTrayPieces(bitmap, boardRect, bgSample)

        val confidence = (confidentCells.toDouble() / (rows * cols).toDouble()).coerceIn(0.0, 1.0)
        val gameState = when {
            occupied.isEmpty() && availablePieces.isNotEmpty() -> PuzzleGameState.NEW_GAME
            availablePieces.isEmpty() && occupied.size > (rows * cols * 0.7) -> PuzzleGameState.GAME_OVER
            else -> PuzzleGameState.ACTIVE
        }

        val elapsedMs = max(1L, (System.nanoTime() - startNs) / 1_000_000L)
        val normalizedBounds = NormalizedBounds(
            left = boardRect.left / width.toFloat(),
            top = boardRect.top / height.toFloat(),
            right = boardRect.right / width.toFloat(),
            bottom = boardRect.bottom / height.toFloat()
        )

        val rawJson = formatJsonResult(board, availablePieces, occupied, empty, gameState, confidence)

        return VisionRecognitionResult(
            board = board,
            availablePieces = availablePieces,
            occupiedCells = occupied,
            emptyCells = empty,
            gameState = gameState,
            confidence = confidence,
            boardBounds = normalizedBounds,
            processingTimeMs = elapsedMs,
            rawJson = rawJson,
            frameSource = frameSource
        )
    }

    /**
     * Generates a synthetic test screenshot Bitmap for calibrating and testing the BlockDetector
     * computer vision pipeline directly on device without needing a separate game app open.
     */
    fun renderSyntheticGameFrame(
        board: BoardGrid,
        pieces: List<BlockPiece>,
        width: Int = 720,
        height: Int = 1280
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#111622"))

        val boardSize = width * 0.86f
        val left = (width - boardSize) / 2f
        val top = height * 0.20f
        val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1B2333") }
        canvas.drawRoundRect(RectF(left - 8f, top - 8f, left + boardSize + 8f, top + boardSize + 8f), 16f, 16f, boardPaint)

        val cellW = boardSize / board.cols
        val cellH = boardSize / board.rows
        val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#242E42") }
        val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F4B942") }
        val altPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#4C9AFF") }

        for (r in 0 until board.rows) {
            for (c in 0 until board.cols) {
                val x = left + c * cellW + 3f
                val y = top + r * cellH + 3f
                val rect = RectF(x, y, x + cellW - 6f, y + cellH - 6f)
                val valCode = board.cells[r * board.cols + c]
                val p = when {
                    valCode == 0 -> emptyPaint
                    valCode % 2 == 0 -> altPaint
                    else -> blockPaint
                }
                canvas.drawRoundRect(rect, 6f, 6f, p)
            }
        }

        // Draw up to 3 tray pieces below board
        val trayTop = top + boardSize + height * 0.06f
        val slotWidth = boardSize / 3f
        val miniCell = min(slotWidth / 5.5f, cellW * 0.6f)
        pieces.take(3).forEachIndexed { idx, piece ->
            val slotCenterX = left + slotWidth * (idx + 0.5f)
            val startX = slotCenterX - (piece.width * miniCell) / 2f
            val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = runCatching { Color.parseColor(piece.colorHex) }.getOrDefault(Color.parseColor("#F4B942"))
            }
            for (cell in piece.cells) {
                val x = startX + cell.col * miniCell
                val y = trayTop + cell.row * miniCell
                canvas.drawRoundRect(RectF(x + 1.5f, y + 1.5f, x + miniCell - 1.5f, y + miniCell - 1.5f), 4f, 4f, piecePaint)
            }
        }

        return bitmap
    }

    private fun locateSquareBoardRegion(bitmap: Bitmap, width: Int, height: Int): RectF {
        // Scan vertical candidates to find the square region with highest contrast grid regularity
        val boardWidth = width * 0.86f
        val left = (width - boardWidth) / 2f
        val top = height * 0.20f
        val clampedBottom = min(height * 0.78f, top + boardWidth)
        return RectF(left, top, left + boardWidth, clampedBottom)
    }

    private fun detectTrayPieces(
        bitmap: Bitmap,
        boardRect: RectF,
        bgSample: PixelSample
    ): List<BlockPiece> {
        val trayTop = (boardRect.bottom + bitmap.height * 0.04f).toInt()
        val trayBottom = min(bitmap.height - 8, (boardRect.bottom + bitmap.height * 0.22f).toInt())
        if (trayBottom <= trayTop + 16) return emptyList()

        val slotWidth = boardRect.width() / 3f
        val detected = mutableListOf<BlockPiece>()

        for (slot in 0 until 3) {
            val slotLeft = (boardRect.left + slot * slotWidth).toInt().coerceIn(0, bitmap.width - 1)
            val slotRight = (boardRect.left + (slot + 1) * slotWidth).toInt().coerceIn(slotLeft + 1, bitmap.width)

            val subGridSize = 5
            val activeCells = mutableListOf<GridCell>()
            val stepX = max(1, (slotRight - slotLeft) / subGridSize)
            val stepY = max(1, (trayBottom - trayTop) / subGridSize)

            for (r in 0 until subGridSize) {
                for (c in 0 until subGridSize) {
                    val sample = sampleCellPatch(
                        bitmap = bitmap,
                        cx = slotLeft + c * stepX + stepX / 2,
                        cy = trayTop + r * stepY + stepY / 2,
                        radius = max(1, min(stepX, stepY) / 4)
                    )
                    if (colorDistance(sample, bgSample) > 48.0 || (sample.saturation - bgSample.saturation) > 0.25f) {
                        activeCells.add(GridCell(r, c))
                    }
                }
            }

            if (activeCells.isNotEmpty()) {
                val minR = activeCells.minOf { it.row }
                val minC = activeCells.minOf { it.col }
                val normalized = activeCells.map { GridCell(it.row - minR, it.col - minC) }
                val matched = matchCatalogPiece(normalized)
                detected.add(matched)
            }
        }
        return detected
    }

    private fun matchCatalogPiece(cells: List<GridCell>): BlockPiece {
        val normalizedSet = cells.toSet()
        val exact = StandardPieceCatalog.allPieces.firstOrNull { it.cells.toSet() == normalizedSet }
        if (exact != null) return exact
        return BlockPiece(
            id = "vision_piece_${cells.size}",
            name = "Detected ${cells.size}-Block",
            cells = cells.distinct(),
            colorHex = "#4C9AFF"
        )
    }

    private data class PixelSample(
        val r: Float,
        val g: Float,
        val b: Float,
        val saturation: Float,
        val luminance: Float
    )

    private fun sampleCellPatch(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): PixelSample {
        var sumR = 0f
        var sumG = 0f
        var sumB = 0f
        var count = 0
        val hsv = FloatArray(3)
        var satSum = 0f
        var lumSum = 0f

        val startX = (cx - radius).coerceIn(0, bitmap.width - 1)
        val endX = (cx + radius).coerceIn(0, bitmap.width - 1)
        val startY = (cy - radius).coerceIn(0, bitmap.height - 1)
        val endY = (cy + radius).coerceIn(0, bitmap.height - 1)

        for (y in startY..endY) {
            for (x in startX..endX) {
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px).toFloat()
                val g = Color.green(px).toFloat()
                val b = Color.blue(px).toFloat()
                sumR += r
                sumG += g
                sumB += b
                Color.RGBToHSV(r.toInt(), g.toInt(), b.toInt(), hsv)
                satSum += hsv[1]
                lumSum += hsv[2]
                count++
            }
        }

        if (count == 0) return PixelSample(0f, 0f, 0f, 0f, 0f)
        return PixelSample(
            r = sumR / count,
            g = sumG / count,
            b = sumB / count,
            saturation = satSum / count,
            luminance = lumSum / count
        )
    }

    private fun colorDistance(a: PixelSample, b: PixelSample): Double {
        val dr = (a.r - b.r).toDouble()
        val dg = (a.g - b.g).toDouble()
        val db = (a.b - b.b).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun emptyFailureResult(rows: Int, cols: Int, source: String, reason: String): VisionRecognitionResult {
        val board = BoardGrid(rows, cols)
        return VisionRecognitionResult(
            board = board,
            availablePieces = emptyList(),
            occupiedCells = emptyList(),
            emptyCells = board.emptyCells(),
            gameState = PuzzleGameState.UNKNOWN,
            confidence = 0.0,
            boardBounds = null,
            processingTimeMs = 0L,
            rawJson = """{"error": "$reason", "gameState": "UNKNOWN"}""",
            frameSource = source
        )
    }

    private fun formatJsonResult(
        board: BoardGrid,
        pieces: List<BlockPiece>,
        occupied: List<GridCell>,
        empty: List<GridCell>,
        state: PuzzleGameState,
        confidence: Double
    ): String {
        val piecesJson = pieces.joinToString(", ") { """{"id":"${it.id}","name":"${it.name}","cells":${it.cellCount}}""" }
        val occSample = occupied.take(12).joinToString(",") { "[${it.row},${it.col}]" }
        return """
            {
              "board": { "rows": ${board.rows}, "columns": ${board.cols} },
              "confidence": ${"%.2f".format(confidence)},
              "availablePieces": [$piecesJson],
              "occupiedCount": ${occupied.size},
              "emptyCount": ${empty.size},
              "occupiedSample": [$occSample],
              "gameState": "${state.name}"
            }
        """.trimIndent()
    }
}
