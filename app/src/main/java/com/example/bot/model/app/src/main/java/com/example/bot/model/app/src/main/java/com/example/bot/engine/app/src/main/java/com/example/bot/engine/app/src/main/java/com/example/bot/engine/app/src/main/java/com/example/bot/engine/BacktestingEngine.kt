package com.example.bot.engine

import com.example.bot.model.BacktestMoveRecord
import com.example.bot.model.BacktestReport
import com.example.bot.model.BacktestScenario
import com.example.bot.model.BlockPiece
import com.example.bot.model.BoardGrid
import com.example.bot.model.BotProject
import com.example.bot.model.GridCell
import com.example.bot.model.StandardPieceCatalog
import kotlin.math.max

class BacktestingEngine(
    private val validator: BotValidator,
    private val solver: PuzzleSolver
) {

    fun builtInScenarios(): List<BacktestScenario> {
        return listOf(
            createOpeningScenario(),
            createComboChainScenario(),
            createEndgameSqueezeScenario(),
            createBlast8x8Scenario()
        )
    }

    fun runBacktest(
        bot: BotProject,
        scenario: BacktestScenario
    ): BacktestReport {
        val validation = validator.validate(bot.sourceCode, bot.language)
        if (!validation.isValid) {
            return BacktestReport(
                botId = bot.id,
                botName = bot.name,
                botVersion = bot.version,
                scenarioName = scenario.name,
                totalScenarios = 1,
                completedScenarios = 0,
                failedScenarios = 1,
                totalMoves = 0,
                validMoves = 0,
                invalidMoves = 1,
                validMovePercentage = 0.0,
                averageMovesPerSession = 0.0,
                averageProcessingTimeMs = 0.0,
                scoreAchieved = 0,
                scoreImprovement = 0,
                moveRecords = emptyList()
            )
        }

        val strategy = validation.parsedStrategy
        var currentBoard = scenario.initialBoard
        var totalScore = 0
        var validMoves = 0
        var invalidMoves = 0
        var totalProcessingMs = 0.0
        val records = mutableListOf<BacktestMoveRecord>()
        var stepIndex = 0
        var sessionFailed = false

        for (batch in scenario.pieceBatches) {
            val remainingInTray = batch.toMutableList()
            while (remainingInTray.isNotEmpty() && stepIndex < strategy.maxMovesPerSession) {
                val startNs = System.nanoTime()
                val bestMove = solver.findBestMove(currentBoard, remainingInTray, strategy)
                val elapsedMs = max(0.05, (System.nanoTime() - startNs) / 1_000_000.0)
                totalProcessingMs += elapsedMs

                if (bestMove == null) {
                    invalidMoves++
                    sessionFailed = true
                    break
                }

                val canActuallyPlace = currentBoard.canPlace(bestMove.piece, bestMove.targetRow, bestMove.targetCol)
                if (!canActuallyPlace) {
                    invalidMoves++
                    sessionFailed = true
                    break
                }

                validMoves++
                totalScore += bestMove.scoreGained
                val boardBefore = currentBoard
                currentBoard = bestMove.resultingBoard
                stepIndex++

                records.add(
                    BacktestMoveRecord(
                        stepIndex = stepIndex,
                        pieceName = bestMove.piece.name,
                        targetRow = bestMove.targetRow,
                        targetCol = bestMove.targetCol,
                        scoreGained = bestMove.scoreGained,
                        linesCleared = bestMove.predictedLinesCleared,
                        processingTimeMs = elapsedMs,
                        isValid = true,
                        breakdown = bestMove.breakdown,
                        boardBefore = boardBefore,
                        boardAfter = currentBoard
                    )
                )

                if (bestMove.pieceIndex in remainingInTray.indices) {
                    remainingInTray.removeAt(bestMove.pieceIndex)
                } else {
                    remainingInTray.removeAt(0)
                }
            }
            if (sessionFailed) break
        }

        val totalMoves = validMoves + invalidMoves
        val validPct = if (totalMoves > 0) (validMoves.toDouble() / totalMoves) * 100.0 else 0.0
        val avgMs = if (totalMoves > 0) totalProcessingMs / totalMoves else 0.0
        val baselineScore = totalMoves * 3
        val improvement = totalScore - baselineScore

        return BacktestReport(
            botId = bot.id,
            botName = bot.name,
            botVersion = bot.version,
            scenarioName = scenario.name,
            totalScenarios = 1,
            completedScenarios = if (!sessionFailed && validMoves > 0) 1 else 0,
            failedScenarios = if (sessionFailed || validMoves == 0) 1 else 0,
            totalMoves = totalMoves,
            validMoves = validMoves,
            invalidMoves = invalidMoves,
            validMovePercentage = validPct,
            averageMovesPerSession = validMoves.toDouble(),
            averageProcessingTimeMs = avgMs,
            scoreAchieved = totalScore,
            scoreImprovement = improvement,
            moveRecords = records
        )
    }

    fun parseImportedScenarioJson(rawJson: String, fileName: String): Result<BacktestScenario> = runCatching {
        if (!rawJson.trim().startsWith("{")) {
            error("Scenario file must be a JSON object.")
        }
        val rows = Regex(""""rows"\s*:\s*(\d+)""").find(rawJson)?.groupValues?.get(1)?.toIntOrNull() ?: 10
        val cols = Regex(""""columns"\s*:\s*(\d+)""").find(rawJson)?.groupValues?.get(1)?.toIntOrNull() ?: 10
        val name = Regex(""""name"\s*:\s*"([^"]+)"""").find(rawJson)?.groupValues?.get(1)
            ?: fileName.substringBeforeLast(".")
        val description = Regex(""""description"\s*:\s*"([^"]+)"""").find(rawJson)?.groupValues?.get(1)
            ?: "Imported recorded puzzle session"
        val difficulty = Regex(""""difficulty"\s*:\s*"([^"]+)"""").find(rawJson)?.groupValues?.get(1)
            ?: "Custom"

        val cells = MutableList(rows * cols) { 0 }
        val occupiedStart = rawJson.indexOf("\"occupiedCells\"")
        if (occupiedStart >= 0) {
            val openIdx = rawJson.indexOf('[', occupiedStart)
            if (openIdx >= 0) {
                var depth = 0
                var closeIdx = -1
                for (i in openIdx until rawJson.length) {
                    if (rawJson[i] == '[') depth++
                    else if (rawJson[i] == ']') {
                        depth--
                        if (depth == 0) {
                            closeIdx = i
                            break
                        }
                    }
                }
                if (closeIdx > openIdx) {
                    val occupiedBlock = rawJson.substring(openIdx + 1, closeIdx)
                    Regex("""\[\s*(\d+)\s*,\s*(\d+)\s*]""").findAll(occupiedBlock).forEach { match ->
                        val r = match.groupValues[1].toIntOrNull() ?: -1
                        val c = match.groupValues[2].toIntOrNull() ?: -1
                        if (r in 0 until rows && c in 0 until cols) {
                            cells[r * cols + c] = 1
                        }
                    }
                }
            }
        }

        val batches = mutableListOf<List<BlockPiece>>()
        val batchesBlock = Regex(""""pieceBatches"\s*:\s*\[(.*)]\s*\}""", RegexOption.DOT_MATCHES_ALL)
            .find(rawJson)?.groupValues?.get(1)
        if (!batchesBlock.isNullOrBlank()) {
            Regex("""\[([^\[\]]+)]""").findAll(batchesBlock).forEach { arrMatch ->
                val batch = mutableListOf<BlockPiece>()
                Regex(""""([^"]+)"""").findAll(arrMatch.groupValues[1]).forEach { idMatch ->
                    val id = idMatch.groupValues[1]
                    val matched = StandardPieceCatalog.allPieces.firstOrNull { it.id == id }
                        ?: StandardPieceCatalog.DOT
                    batch.add(matched)
                }
                if (batch.isNotEmpty()) batches.add(batch)
            }
        }
        if (batches.isEmpty()) {
            batches.addAll(createOpeningScenario().pieceBatches.take(4))
        }

        BacktestScenario(
            id = "imported_${System.currentTimeMillis()}",
            name = name,
            description = description,
            difficulty = difficulty,
            initialBoard = BoardGrid(rows, cols, cells),
            pieceBatches = batches
        )
    }

    private fun createOpeningScenario(): BacktestScenario {
        val batches = listOf(
            listOf(StandardPieceCatalog.H3, StandardPieceCatalog.SQ2, StandardPieceCatalog.V4),
            listOf(StandardPieceCatalog.L_BIG, StandardPieceCatalog.H4, StandardPieceCatalog.DOT),
            listOf(StandardPieceCatalog.H5, StandardPieceCatalog.V3, StandardPieceCatalog.L_SMALL),
            listOf(StandardPieceCatalog.SQ3, StandardPieceCatalog.H2, StandardPieceCatalog.V2),
            listOf(StandardPieceCatalog.T_SHAPE, StandardPieceCatalog.J_BIG, StandardPieceCatalog.H3),
            listOf(StandardPieceCatalog.H5, StandardPieceCatalog.V5, StandardPieceCatalog.SQ2)
        )
        return BacktestScenario(
            id = "opening_10x10",
            name = "10x10 Standard Opening",
            description = "Clean 10x10 board with 6 sequential 3-piece batches testing line-building efficiency.",
            difficulty = "Standard",
            initialBoard = BoardGrid(10, 10),
            pieceBatches = batches
        )
    }

    private fun createComboChainScenario(): BacktestScenario {
        val cells = MutableList(100) { 0 }
        // Pre-fill row 0 and row 1 leaving 2-cell gaps, and col 9 leaving 2-cell gap
        for (c in 0 until 8) cells[0 * 10 + c] = 1
        for (c in 0 until 8) cells[1 * 10 + c] = 2
        for (r in 2 until 9) cells[r * 10 + 9] = 3
        for (c in 0 until 7) cells[9 * 10 + c] = 1

        val batches = listOf(
            listOf(StandardPieceCatalog.SQ2, StandardPieceCatalog.V2, StandardPieceCatalog.H3),
            listOf(StandardPieceCatalog.H4, StandardPieceCatalog.L_SMALL, StandardPieceCatalog.DOT),
            listOf(StandardPieceCatalog.V4, StandardPieceCatalog.H5, StandardPieceCatalog.T_SHAPE),
            listOf(StandardPieceCatalog.SQ2, StandardPieceCatalog.J_BIG, StandardPieceCatalog.Z_SHAPE)
        )
        return BacktestScenario(
            id = "combo_chain_10x10",
            name = "Multi-Line Combo Chain",
            description = "Pre-populated 10x10 board with simultaneous row + column clear opportunities.",
            difficulty = "Tactical",
            initialBoard = BoardGrid(10, 10, cells),
            pieceBatches = batches
        )
    }

    private fun createEndgameSqueezeScenario(): BacktestScenario {
        val cells = MutableList(100) { 0 }
        val occupiedCoords = listOf(
            0 to 0, 0 to 1, 0 to 4, 0 to 5, 0 to 8,
            1 to 0, 1 to 2, 1 to 4, 1 to 6, 1 to 8,
            2 to 1, 2 to 3, 2 to 5, 2 to 7, 2 to 9,
            3 to 0, 3 to 1, 3 to 2, 3 to 6, 3 to 7,
            4 to 4, 4 to 5, 4 to 8, 4 to 9,
            6 to 0, 6 to 1, 6 to 2, 6 to 3, 6 to 6, 6 to 7,
            7 to 0, 7 to 5, 7 to 6, 7 to 8, 7 to 9,
            8 to 2, 8 to 3, 8 to 4, 8 to 8
        )
        occupiedCoords.forEach { (r, c) -> cells[r * 10 + c] = 1 }

        val batches = listOf(
            listOf(StandardPieceCatalog.H3, StandardPieceCatalog.V3, StandardPieceCatalog.L_SMALL),
            listOf(StandardPieceCatalog.SQ2, StandardPieceCatalog.DOT, StandardPieceCatalog.H4),
            listOf(StandardPieceCatalog.V2, StandardPieceCatalog.H2, StandardPieceCatalog.T_SHAPE)
        )
        return BacktestScenario(
            id = "endgame_squeeze",
            name = "Endgame Squeeze Stress",
            description = "Dense fragmented board requiring look-ahead hole avoidance to survive.",
            difficulty = "Hard",
            initialBoard = BoardGrid(10, 10, cells),
            pieceBatches = batches
        )
    }

    private fun createBlast8x8Scenario(): BacktestScenario {
        val cells = MutableList(64) { 0 }
        for (c in 0 until 6) cells[7 * 8 + c] = 2
        for (r in 0 until 5) cells[r * 8 + 7] = 1

        val batches = listOf(
            listOf(StandardPieceCatalog.H2, StandardPieceCatalog.V3, StandardPieceCatalog.SQ2),
            listOf(StandardPieceCatalog.L_SMALL, StandardPieceCatalog.H4, StandardPieceCatalog.DOT),
            listOf(StandardPieceCatalog.T_SHAPE, StandardPieceCatalog.V2, StandardPieceCatalog.H3)
        )
        return BacktestScenario(
            id = "blast_8x8",
            name = "Block Blast 8x8 Survival",
            description = "Compact 8x8 grid testing tight placement fit and combo multipliers.",
            difficulty = "Medium",
            initialBoard = BoardGrid(8, 8, cells),
            pieceBatches = batches
        )
    }
}
