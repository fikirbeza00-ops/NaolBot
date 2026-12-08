package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bot.model.BlockPiece
import com.example.bot.model.BoardGrid
import com.example.bot.model.MoveCandidate
import com.example.ui.theme.LocalStudioPalette

@Composable
fun StudioPanelCard(
    modifier: Modifier = Modifier,
    borderColor: Color = LocalStudioPalette.current.border,
    containerColor: Color = LocalStudioPalette.current.panel,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    accentColor: Color = LocalStudioPalette.current.textPrimary,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = palette.charcoal,
        border = BorderStroke(1.dp, palette.border.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun BoardGridCanvas(
    board: BoardGrid,
    highlightMove: MoveCandidate? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val highlightCells = highlightMove?.let { move ->
        move.piece.cells.map { (move.targetRow + it.row) to (move.targetCol + it.col) }.toSet()
    }.orEmpty()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.small)
            .background(palette.obsidian)
            .border(1.dp, palette.border, MaterialTheme.shapes.small)
            .padding(6.dp)
    ) {
        val rows = board.rows.coerceAtLeast(1)
        val cols = board.cols.coerceAtLeast(1)
        val gap = 3.dp.toPx()
        val cellW = (size.width - gap * (cols - 1)) / cols
        val cellH = (size.height - gap * (rows - 1)) / rows
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = c * (cellW + gap)
                val y = r * (cellH + gap)
                val valCode = board.cells.getOrElse(r * cols + c) { 0 }
                val isHighlight = (r to c) in highlightCells

                val fillColor = when {
                    isHighlight -> palette.emerald
                    valCode == 0 -> palette.panel
                    valCode % 2 == 0 -> palette.blue
                    else -> palette.gold
                }

                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(x, y),
                    size = Size(cellW, cellH),
                    cornerRadius = radius
                )

                if (isHighlight) {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.7f),
                        topLeft = Offset(x, y),
                        size = Size(cellW, cellH),
                        cornerRadius = radius,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
        }
    }
}

@Composable
fun PiecePreviewCanvas(
    piece: BlockPiece,
    modifier: Modifier = Modifier,
    accentColor: Color = LocalStudioPalette.current.gold
) {
    val palette = LocalStudioPalette.current
    Canvas(
        modifier = modifier
            .size(56.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(palette.obsidian)
            .border(1.dp, palette.border, MaterialTheme.shapes.extraSmall)
            .padding(6.dp)
    ) {
        val gridDim = maxOf(piece.width, piece.height, 3)
        val gap = 2.dp.toPx()
        val cellSize = (minOf(size.width, size.height) - gap * (gridDim - 1)) / gridDim
        val radius = CornerRadius(2.dp.toPx(), 2.dp.toPx())

        for (cell in piece.cells) {
            val x = cell.col * (cellSize + gap)
            val y = cell.row * (cellSize + gap)
            drawRoundRect(
                color = accentColor,
                topLeft = Offset(x, y),
                size = Size(cellSize, cellSize),
                cornerRadius = radius
            )
        }
    }
}
