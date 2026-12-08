package com.example.bot.engine

import com.example.bot.model.BlockPiece
import com.example.bot.model.BoardGrid
import com.example.bot.model.BotStrategyConfig
import com.example.bot.model.MoveCandidate
import com.example.bot.model.MoveScoreBreakdown

class PuzzleSolver {

    fun findBestMove(
        board: BoardGrid,
        availablePieces: List<BlockPiece>,
        strategy: BotStrategyConfig
    ): MoveCandidate? {
        return rankMoves(board, availablePieces, strategy).firstOrNull()
    }

    fun rankMoves(
        board: BoardGrid,
        availablePieces: List<BlockPiece>,
        strategy: BotStrategyConfig,
        limit: Int = 10
    ): List<MoveCandidate> {
        if (availablePieces.isEmpty()) return emptyList()

        val candidates = mutableListOf<MoveCandidate>()

        availablePieces.forEachIndexed { pieceIndex, piece ->
            val maxRow = board.rows - piece.height
            val maxCol = board.cols - piece.width
            if (maxRow < 0 || maxCol < 0) return@forEachIndexed

            for (r in 0..maxRow) {
                for (c in 0..maxCol) {
                    if (board.canPlace(piece, r, c)) {
                        val outcome = board.placeAndClear(piece, r, c, colorCode = pieceIndex + 1)
                        val immediateBreakdown = evaluateBoard(
                            boardAfter = outcome.resultingBoard,
                            linesCleared = outcome.linesCleared,
                            piece = piece,
                            originRow = r,
                            originCol = c,
                            strategy = strategy
                        )

                        val totalWithLookahead = if (strategy.lookAheadDepth > 1 && availablePieces.size > 1) {
                            val remaining = availablePieces.filterIndexed { idx, _ -> idx != pieceIndex }
                            val bestFollowUp = evaluateBestFollowUp(
                                board = outcome.resultingBoard,
                                remainingPieces = remaining,
                                depthRemaining = strategy.lookAheadDepth - 1,
                                strategy = strategy
                            )
                            immediateBreakdown.totalScore + bestFollowUp * 0.65
                        } else {
                            immediateBreakdown.totalScore
                        }

                        candidates.add(
                            MoveCandidate(
                                pieceIndex = pieceIndex,
                                piece = piece,
                                targetRow = r,
                                targetCol = c,
                                predictedLinesCleared = outcome.linesCleared,
                                scoreGained = outcome.scoreGained,
                                breakdown = immediateBreakdown.copy(totalScore = totalWithLookahead),
                                resultingBoard = outcome.resultingBoard
                            )
                        )
                    }
                }
            }
        }

        return candidates
            .sortedByDescending { it.breakdown.totalScore }
            .take(limit)
    }

    fun verifyExpectedBoard(expected: BoardGrid, observed: BoardGrid): Boolean {
        return expected.matchesOccupancy(observed)
    }

    private fun evaluateBestFollowUp(
        board: BoardGrid,
        remainingPieces: List<BlockPiece>,
        depthRemaining: Int,
        strategy: BotStrategyConfig
    ): Double {
        if (remainingPieces.isEmpty() || depthRemaining <= 0) return 0.0

        var bestScore = -1_000_000.0
        var foundAny = false

        // Keep branching factor fast for mobile real-time play by sampling top candidates
        remainingPieces.forEachIndexed { idx, piece ->
            val maxRow = board.rows - piece.height
            val maxCol = board.cols - piece.width
            if (maxRow < 0 || maxCol < 0) return@forEachIndexed

            for (r in 0..maxRow) {
                for (c in 0..maxCol) {
                    if (board.canPlace(piece, r, c)) {
                        foundAny = true
                        val outcome = board.placeAndClear(piece, r, c)
                        val score = evaluateBoard(
                            boardAfter = outcome.resultingBoard,
                            linesCleared = outcome.linesCleared,
                            piece = piece,
                            originRow = r,
                            originCol = c,
                            strategy = strategy
                        ).totalScore
                        if (score > bestScore) {
                            bestScore = score
                        }
                    }
                }
            }
        }

        return if (foundAny) bestScore else -250.0
    }

    private fun evaluateBoard(
        boardAfter: BoardGrid,
        linesCleared: Int,
        piece: BlockPiece,
        originRow: Int,
        originCol: Int,
        strategy: BotStrategyConfig
    ): MoveScoreBreakdown {
        val lineClearScore = linesCleared * strategy.lineClearWeight
        val comboScore = if (linesCleared > 1) (linesCleared - 1) * strategy.comboBonusWeight else 0.0
        val isolatedHoles = countIsolatedEmptyCells(boardAfter)
        val holePenalty = isolatedHoles * strategy.holePenaltyWeight
        val transitions = countTransitions(boardAfter)
        val bumpinessPenalty = transitions * strategy.bumpinessWeight

        val edgeAffinity = if (strategy.preferCorners) {
            computeEdgeScore(boardAfter, piece, originRow, originCol) * strategy.edgeAffinityWeight
        } else {
            0.0
        }

        val total = lineClearScore + comboScore + holePenalty + bumpinessPenalty + edgeAffinity + piece.cellCount * 2.0

        return MoveScoreBreakdown(
            lineClearScore = lineClearScore,
            comboScore = comboScore,
            holePenalty = holePenalty,
            bumpinessPenalty = bumpinessPenalty,
            edgeBonus = edgeAffinity,
            totalScore = total
        )
    }

    private fun countIsolatedEmptyCells(board: BoardGrid): Int {
        var isolated = 0
        for (r in 0 until board.rows) {
            for (c in 0 until board.cols) {
                if (!board.isOccupied(r, c)) {
                    val up = board.isOccupied(r - 1, c)
                    val down = board.isOccupied(r + 1, c)
                    val left = board.isOccupied(r, c - 1)
                    val right = board.isOccupied(r, c + 1)
                    if (up && down && left && right) {
                        isolated++
                    }
                }
            }
        }
        return isolated
    }

    private fun countTransitions(board: BoardGrid): Int {
        var transitions = 0
        for (r in 0 until board.rows) {
            for (c in 0 until board.cols - 1) {
                if (board.isOccupied(r, c) != board.isOccupied(r, c + 1)) {
                    transitions++
                }
            }
        }
        for (c in 0 until board.cols) {
            for (r in 0 until board.rows - 1) {
                if (board.isOccupied(r, c) != board.isOccupied(r + 1, c)) {
                    transitions++
                }
            }
        }
        return transitions
    }

    private fun computeEdgeScore(
        board: BoardGrid,
        piece: BlockPiece,
        originRow: Int,
        originCol: Int
    ): Double {
        var edgeTouches = 0
        for (cell in piece.cells) {
            val r = originRow + cell.row
            val c = originCol + cell.col
            if (r == 0 || r == board.rows - 1) edgeTouches++
            if (c == 0 || c == board.cols - 1) edgeTouches++
        }
        return edgeTouches.toDouble()
    }
}
