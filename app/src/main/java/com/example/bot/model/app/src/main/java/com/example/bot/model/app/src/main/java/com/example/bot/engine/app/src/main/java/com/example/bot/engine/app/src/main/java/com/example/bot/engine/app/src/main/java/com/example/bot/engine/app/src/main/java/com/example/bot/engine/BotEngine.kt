package com.example.bot.engine

import android.content.Context
import android.graphics.Bitmap
import com.example.automation.AutomationForegroundService
import com.example.automation.NaolAccessibilityService
import com.example.automation.PermissionManager
import com.example.automation.ScreenCaptureManager
import com.example.bot.model.BotEngineState
import com.example.bot.model.BotEngineTelemetry
import com.example.bot.model.BotProject
import com.example.bot.model.BotValidationResult
import com.example.bot.model.ExecutionMode
import com.example.bot.model.MoveCandidate
import com.example.bot.model.PuzzleGameState
import com.example.bot.model.TargetGameProfile
import com.example.bot.model.VisionRecognitionResult
import com.example.data.LogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Independent Bot Engine coordinating BotManager, BotLoader, BotValidator,
 * StrategyManager, ExecutionController, StateManager, and ErrorHandler.
 */
class BotEngine(
    private val context: Context,
    val validator: BotValidator,
    val solver: PuzzleSolver,
    val blockDetector: BlockDetector,
    val screenCaptureManager: ScreenCaptureManager,
    val permissionManager: PermissionManager,
    val logManager: LogManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var executionJob: Job? = null

    private val _telemetry = MutableStateFlow(BotEngineTelemetry())
    val telemetry: StateFlow<BotEngineTelemetry> = _telemetry.asStateFlow()

    private val _lastVisionResult = MutableStateFlow<VisionRecognitionResult?>(null)
    val lastVisionResult: StateFlow<VisionRecognitionResult?> = _lastVisionResult.asStateFlow()

    private val _lastRankedMoves = MutableStateFlow<List<MoveCandidate>>(emptyList())
    val lastRankedMoves: StateFlow<List<MoveCandidate>> = _lastRankedMoves.asStateFlow()

    private var activeBot: BotProject? = null

    fun refreshPermissionIndicators() {
        val perms = permissionManager.currentSnapshot()
        _telemetry.update {
            it.copy(
                isAccessibilityConnected = perms.accessibilityEnabled,
                isMediaProjectionActive = perms.mediaProjectionGranted,
                isOverlayActive = AutomationForegroundService.isOverlayVisible.value,
                isForegroundServiceRunning = perms.foregroundServiceActive
            )
        }
    }

    fun selectActiveBot(bot: BotProject?) {
        activeBot = bot
        _telemetry.update {
            it.copy(
                activeBotId = bot?.id,
                activeBotName = bot?.name ?: "No Active Bot"
            )
        }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        _telemetry.update { it.copy(executionMode = mode) }
        logManager.info("ExecutionController", "Execution mode switched to ${mode.label}.")
    }

    fun setTargetGame(profile: TargetGameProfile) {
        _telemetry.update { it.copy(targetGame = profile) }
        logManager.info("StrategyManager", "Target game profile set to ${profile.displayName}.")
    }

    fun recordBacktestSessionMetrics(
        scoreAchieved: Int,
        succeeded: Boolean,
        validMoves: Int,
        failedMoves: Int,
        avgProcessingMs: Long,
        overallSuccessRate: Double
    ) {
        _telemetry.update { prev ->
            val nextTotal = prev.totalGamesTested + 1
            val nextSuccess = prev.successfulSessions + if (succeeded) 1 else 0
            val nextFailed = prev.failedSessions + if (succeeded) 0 else 1
            prev.copy(
                totalGamesTested = nextTotal,
                successfulSessions = nextSuccess,
                failedSessions = nextFailed,
                totalAutomatedMoves = prev.totalAutomatedMoves + validMoves + failedMoves,
                successfulMoves = prev.successfulMoves + validMoves,
                failedMoves = prev.failedMoves + failedMoves,
                averageExecutionTimeMs = avgProcessingMs,
                backtestingSuccessRate = overallSuccessRate,
                currentScore = scoreAchieved
            )
        }
    }

    fun startBot(bot: BotProject, floatingControlsEnabled: Boolean): Boolean {
        if (executionJob?.isActive == true) {
            logManager.warning("BotEngine", "Bot execution is already active.")
            return false
        }

        _telemetry.update {
            it.copy(
                engineState = BotEngineState.INITIALIZING,
                activeBotId = bot.id,
                activeBotName = bot.name,
                lastErrorMessage = null
            )
        }
        logManager.info("BotLoader", "Initializing '${bot.name}' v${bot.version} (${bot.language.displayName}).")

        // Step 1: Validate bot code
        _telemetry.update { it.copy(engineState = BotEngineState.VALIDATING) }
        val validation: BotValidationResult = validator.validate(bot.sourceCode, bot.language)
        if (!validation.isValid) {
            val errMsg = validation.diagnostics.firstOrNull()?.message ?: "Validation failed."
            handleError("BotValidator", "Cannot start '${bot.name}': $errMsg")
            return false
        }

        val mode = _telemetry.value.executionMode
        val perms = permissionManager.currentSnapshot()
        refreshPermissionIndicators()

        // Step 2: Enforce real permissions before claiming RUNNING
        if (mode == ExecutionMode.LIVE_ACCESSIBILITY) {
            if (!perms.accessibilityEnabled) {
                handleError("PermissionGuard", "AccessibilityService is not enabled. Enable Naol Bot Studio in Android Accessibility Settings first.")
                return false
            }
            if (!perms.mediaProjectionGranted) {
                handleError("PermissionGuard", "Screen Capture (MediaProjection) is not active. Grant Screen Capture consent in Permissions or Vision.")
                return false
            }
        } else if (mode == ExecutionMode.VISION_DRY_RUN && !perms.mediaProjectionGranted) {
            handleError("PermissionGuard", "Vision Dry-Run requires active MediaProjection screen capture. Grant Screen Capture first or use Backtesting.")
            return false
        }

        NaolAccessibilityService.resetCancelFlag()
        if (perms.mediaProjectionGranted) {
            AutomationForegroundService.startService(context, floatingControlsEnabled)
        }

        val strategy = validation.parsedStrategy
        val targetGame = _telemetry.value.targetGame

        _telemetry.update {
            it.copy(
                engineState = BotEngineState.RUNNING,
                gameStatus = "Scanning Live Frame",
                isForegroundServiceRunning = AutomationForegroundService.isRunning.value
            )
        }
        logManager.execution("BotEngine", "Confirmed RUNNING state for '${bot.name}' in ${mode.label} mode.")

        executionJob = scope.launch {
            var sessionMoves = 0
            var sessionScore = 0
            var consecutiveEmptyFrames = 0

            try {
                while (isActive && sessionMoves < strategy.maxMovesPerSession) {
                    if (_telemetry.value.engineState == BotEngineState.PAUSED) {
                        delay(200L)
                        continue
                    }
                    if (_telemetry.value.engineState != BotEngineState.RUNNING &&
                        _telemetry.value.engineState != BotEngineState.VERIFYING_BOARD
                    ) {
                        break
                    }

                    val frame = screenCaptureManager.captureLatestBitmap()
                    if (frame == null) {
                        consecutiveEmptyFrames++
                        if (consecutiveEmptyFrames >= 10) {
                            handleError("ScreenCapture", "No frames received from MediaProjection after 10 attempts. Stopping engine safely.")
                            break
                        }
                        delay(250L)
                        continue
                    }
                    consecutiveEmptyFrames = 0

                    val startNs = System.nanoTime()
                    val vision = blockDetector.analyzeBitmap(frame, targetGame, "MediaProjection")
                    _lastVisionResult.value = vision

                    if (vision.confidence < strategy.minVisionConfidence) {
                        logManager.warning(
                            "AIVision",
                            "Low vision confidence (${"%.2f".format(vision.confidence)} < ${strategy.minVisionConfidence}). Skipping gesture."
                        )
                        _telemetry.update { it.copy(gameStatus = "Low Confidence (${"%.0f".format(vision.confidence * 100)}%)") }
                        delay(strategy.stepDelayMs)
                        continue
                    }

                    if (vision.gameState == PuzzleGameState.GAME_OVER) {
                        logManager.info("BotEngine", "Game-over state detected. Halting session cleanly.")
                        _telemetry.update {
                            it.copy(
                                engineState = BotEngineState.STOPPED,
                                gameStatus = "GAME OVER",
                                totalGamesTested = it.totalGamesTested + 1,
                                successfulSessions = it.successfulSessions + 1
                            )
                        }
                        break
                    }

                    val ranked = solver.rankMoves(vision.board, vision.availablePieces, strategy, limit = 5)
                    _lastRankedMoves.value = ranked
                    val bestMove = ranked.firstOrNull()

                    if (bestMove == null) {
                        logManager.warning("PuzzleSolver", "No valid move available for current board.")
                        _telemetry.update { it.copy(gameStatus = "No Valid Moves") }
                        delay(strategy.stepDelayMs)
                        continue
                    }

                    if (mode == ExecutionMode.LIVE_ACCESSIBILITY) {
                        val service = NaolAccessibilityService.current()
                        if (service == null) {
                            handleError("AccessibilityController", "AccessibilityService disconnected mid-run.")
                            break
                        }

                        val coords = computeDragCoordinates(frame, vision, bestMove)
                        val gestureOk = service.performDragAndDrop(
                            startX = coords.startX,
                            startY = coords.startY,
                            endX = coords.endX,
                            endY = coords.endY
                        )

                        if (!gestureOk) {
                            logManager.warning("AccessibilityController", "Gesture dispatch cancelled or failed.")
                            _telemetry.update {
                                it.copy(
                                    failedMoves = it.failedMoves + 1,
                                    totalAutomatedMoves = it.totalAutomatedMoves + 1
                                )
                            }
                            delay(strategy.stepDelayMs)
                            continue
                        }

                        if (strategy.verifyAfterMove) {
                            _telemetry.update { it.copy(engineState = BotEngineState.VERIFYING_BOARD) }
                            delay(350L)
                            val verifyFrame = screenCaptureManager.captureLatestBitmap()
                            if (verifyFrame != null) {
                                val postVision = blockDetector.analyzeBitmap(verifyFrame, targetGame, "PostMoveVerify")
                                val matches = solver.verifyExpectedBoard(bestMove.resultingBoard, postVision.board)
                                if (!matches) {
                                    logManager.warning(
                                        "StateVerification",
                                        "Post-move board mismatch detected. Entering RECOVERING state and recalculating."
                                    )
                                    _telemetry.update {
                                        it.copy(
                                            engineState = BotEngineState.RECOVERING,
                                            gameStatus = "Board Mismatch - Recalculating",
                                            failedMoves = it.failedMoves + 1,
                                            totalAutomatedMoves = it.totalAutomatedMoves + 1
                                        )
                                    }
                                    delay(300L)
                                    _telemetry.update { it.copy(engineState = BotEngineState.RUNNING) }
                                    continue
                                }
                            }
                            _telemetry.update { it.copy(engineState = BotEngineState.RUNNING) }
                        }
                    }

                    sessionMoves++
                    sessionScore += bestMove.scoreGained
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

                    _telemetry.update { prev ->
                        val totalMoves = prev.totalAutomatedMoves + 1
                        val avgMs = ((prev.averageExecutionTimeMs * prev.totalAutomatedMoves) + elapsedMs) / totalMoves
                        prev.copy(
                            gameStatus = vision.gameState.name,
                            currentScore = sessionScore,
                            totalAutomatedMoves = totalMoves,
                            successfulMoves = prev.successfulMoves + 1,
                            averageExecutionTimeMs = avgMs,
                            lastMoveSummary = "${bestMove.piece.name} -> (${bestMove.targetRow},${bestMove.targetCol})"
                        )
                    }

                    logManager.execution(
                        "PuzzleSolver",
                        "Executed ${bestMove.piece.name} -> (${bestMove.targetRow}, ${bestMove.targetCol}) | +${bestMove.scoreGained} pts | ${elapsedMs}ms"
                    )

                    delay(strategy.stepDelayMs)
                }
            } catch (e: Exception) {
                handleError("ErrorHandler", "Unhandled engine exception: ${e.message ?: e::class.java.simpleName}")
            }
        }
        return true
    }

    fun analyzeBitmapOnDemand(bitmap: Bitmap, sourceLabel: String): VisionRecognitionResult {
        val profile = _telemetry.value.targetGame
        val result = blockDetector.analyzeBitmap(bitmap, profile, sourceLabel)
        _lastVisionResult.value = result
        val strategy = activeBot?.strategyConfig ?: validator.validate(
            activeBot?.sourceCode.orEmpty(),
            activeBot?.language ?: com.example.bot.model.BotLanguage.NAOL_SCRIPT
        ).parsedStrategy
        _lastRankedMoves.value = solver.rankMoves(result.board, result.availablePieces, strategy, limit = 5)
        logManager.info(
            "AIVision",
            "Analyzed $sourceLabel frame (${bitmap.width}x${bitmap.height}): ${result.occupiedCells.size} occupied, ${result.availablePieces.size} pieces, conf=${"%.2f".format(result.confidence)}"
        )
        return result
    }

    fun pauseBot() {
        if (_telemetry.value.engineState == BotEngineState.RUNNING) {
            _telemetry.update { it.copy(engineState = BotEngineState.PAUSED) }
            logManager.info("BotEngine", "Automation paused by user.")
        }
    }

    fun resumeBot() {
        if (_telemetry.value.engineState == BotEngineState.PAUSED) {
            _telemetry.update { it.copy(engineState = BotEngineState.RUNNING) }
            logManager.info("BotEngine", "Automation resumed by user.")
        }
    }

    fun pauseOrResumeToggle() {
        when (_telemetry.value.engineState) {
            BotEngineState.RUNNING -> pauseBot()
            BotEngineState.PAUSED -> resumeBot()
            else -> Unit
        }
    }

    fun stopBot() {
        executionJob?.cancel()
        executionJob = null
        NaolAccessibilityService.requestEmergencyCancel()
        AutomationForegroundService.stopService(context)
        _telemetry.update {
            it.copy(
                engineState = BotEngineState.STOPPED,
                gameStatus = "Stopped",
                isForegroundServiceRunning = false,
                isOverlayActive = false
            )
        }
        logManager.info("BotEngine", "Automation stopped cleanly.")
    }

    fun emergencyStop(reason: String = "Emergency stop pressed") {
        executionJob?.cancel()
        executionJob = null
        NaolAccessibilityService.requestEmergencyCancel()
        AutomationForegroundService.stopService(context)
        _telemetry.update {
            it.copy(
                engineState = BotEngineState.STOPPED,
                gameStatus = "EMERGENCY STOPPED",
                lastErrorMessage = reason,
                isForegroundServiceRunning = false,
                isOverlayActive = false
            )
        }
        logManager.error("EmergencyStop", reason)
    }

    private fun handleError(category: String, message: String) {
        executionJob?.cancel()
        executionJob = null
        logManager.error(category, message)
        _telemetry.update {
            it.copy(
                engineState = BotEngineState.ERROR,
                lastErrorMessage = message,
                gameStatus = "Error"
            )
        }
    }

    private data class DragPoints(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float
    )

    private fun computeDragCoordinates(
        bitmap: Bitmap,
        vision: VisionRecognitionResult,
        move: MoveCandidate
    ): DragPoints {
        val bounds = vision.boardBounds
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()

        val boardLeft = (bounds?.left ?: 0.07f) * w
        val boardTop = (bounds?.top ?: 0.20f) * h
        val boardRight = (bounds?.right ?: 0.93f) * w
        val boardBottom = (bounds?.bottom ?: 0.68f) * h

        val cellW = (boardRight - boardLeft) / vision.board.cols.toFloat()
        val cellH = (boardBottom - boardTop) / vision.board.rows.toFloat()

        val slotW = (boardRight - boardLeft) / 3f
        val startX = boardLeft + slotW * (move.pieceIndex.coerceIn(0, 2) + 0.5f)
        val startY = (boardBottom + h * 0.12f).coerceAtMost(h - 40f)

        val endX = boardLeft + (move.targetCol + move.piece.width / 2f) * cellW
        val endY = boardTop + (move.targetRow + move.piece.height / 2f) * cellH

        return DragPoints(startX, startY, endX, endY)
    }
}
