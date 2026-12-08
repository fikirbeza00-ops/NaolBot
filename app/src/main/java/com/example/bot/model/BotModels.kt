package com.example.bot.model

enum class BotLanguage(val displayName: String, val fileExtension: String) {
    NAOL_SCRIPT("NaolScript (Sandboxed)", ".naol"),
    KOTLIN("Kotlin Bot", ".kt"),
    JAVA("Java Bot", ".java")
}

enum class BotEngineState(val label: String) {
    IDLE("IDLE"),
    INITIALIZING("INITIALIZING"),
    VALIDATING("VALIDATING"),
    RUNNING("RUNNING"),
    PAUSED("PAUSED"),
    VERIFYING_BOARD("VERIFYING BOARD"),
    RECOVERING("RECOVERING"),
    STOPPED("STOPPED"),
    ERROR("ERROR")
}

enum class ExecutionMode(val label: String, val description: String) {
    LIVE_ACCESSIBILITY(
        "Live Accessibility",
        "Captures screen via MediaProjection and dispatches authorized AccessibilityService gestures."
    ),
    VISION_DRY_RUN(
        "Vision Dry-Run",
        "Runs screen capture, AI recognition, and puzzle solver calculations without touching the screen."
    ),
    BACKTEST_SANDBOX(
        "Backtest Sandbox",
        "Executes deterministic puzzle scenarios inside the isolated simulation harness."
    )
}

enum class TargetGameProfile(
    val displayName: String,
    val gridRows: Int,
    val gridCols: Int
) {
    BLOCK_PUZZLE_10X10("Block Puzzle 10x10", 10, 10),
    BLOCK_BLAST_8X8("Block Blast 8x8", 8, 8),
    CUSTOM_GRID("Custom Grid 9x9", 9, 9)
}

data class BotStrategyConfig(
    val lineClearWeight: Double = 120.0,
    val comboBonusWeight: Double = 65.0,
    val holePenaltyWeight: Double = -45.0,
    val bumpinessWeight: Double = -12.0,
    val edgeAffinityWeight: Double = 14.0,
    val lookAheadDepth: Int = 2,
    val stepDelayMs: Long = 350L,
    val minVisionConfidence: Double = 0.78,
    val verifyAfterMove: Boolean = true,
    val preferCorners: Boolean = true,
    val maxMovesPerSession: Int = 500
)

enum class DiagnosticSeverity {
    ERROR,
    WARNING,
    INFO
}

data class CodeDiagnostic(
    val line: Int,
    val column: Int,
    val message: String,
    val severity: DiagnosticSeverity
)

data class BotValidationResult(
    val isValid: Boolean,
    val diagnostics: List<CodeDiagnostic>,
    val parsedStrategy: BotStrategyConfig,
    val summary: String
)

data class BotProject(
    val id: Long = 0L,
    val name: String,
    val description: String,
    val version: String,
    val language: BotLanguage,
    val sourceCode: String,
    val strategyConfig: BotStrategyConfig,
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val totalTests: Int = 0,
    val lastBacktestScore: Int = 0,
    val lastSuccessRate: Double = 0.0
)

data class BotVersionRecord(
    val id: Long = 0L,
    val botId: Long,
    val version: String,
    val sourceCode: String,
    val notes: String,
    val createdAt: Long
)

data class BotEngineTelemetry(
    val engineState: BotEngineState = BotEngineState.IDLE,
    val activeBotId: Long? = null,
    val activeBotName: String = "No Active Bot",
    val targetGame: TargetGameProfile = TargetGameProfile.BLOCK_PUZZLE_10X10,
    val gameStatus: String = "Awaiting Frame",
    val executionMode: ExecutionMode = ExecutionMode.VISION_DRY_RUN,
    val currentScore: Int = 0,
    val totalGamesTested: Int = 0,
    val successfulSessions: Int = 0,
    val failedSessions: Int = 0,
    val totalAutomatedMoves: Int = 0,
    val successfulMoves: Int = 0,
    val failedMoves: Int = 0,
    val averageExecutionTimeMs: Long = 0L,
    val backtestingSuccessRate: Double = 0.0,
    val lastMoveSummary: String = "None",
    val lastErrorMessage: String? = null,
    val isAccessibilityConnected: Boolean = false,
    val isMediaProjectionActive: Boolean = false,
    val isOverlayActive: Boolean = false,
    val isForegroundServiceRunning: Boolean = false
)
