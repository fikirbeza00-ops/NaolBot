package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.NaolStudioApplication
import com.example.automation.PermissionSnapshot
import com.example.bot.model.BacktestReport
import com.example.bot.model.BacktestScenario
import com.example.bot.model.BoardGrid
import com.example.bot.model.BotEngineTelemetry
import com.example.bot.model.BotLanguage
import com.example.bot.model.BotProject
import com.example.bot.model.BotValidationResult
import com.example.bot.model.BotVersionRecord
import com.example.bot.model.ExecutionMode
import com.example.bot.model.MoveCandidate
import com.example.bot.model.StandardPieceCatalog
import com.example.bot.model.TargetGameProfile
import com.example.bot.model.VisionRecognitionResult
import com.example.data.LogLevel
import com.example.data.StudioLogEntry
import com.example.data.StudioSettings
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class GithubRepoStatus(
    val isChecking: Boolean = false,
    val statusText: String = "Not checked yet",
    val stars: Int? = null,
    val defaultBranch: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as NaolStudioApplication
    private val repo = app.botRepository
    private val engine = app.botEngine
    private val validator = app.botValidator
    private val backtestingEngine = app.backtestingEngine
    private val storage = app.storageManager
    private val logManager = app.logManager
    private val settingsStore = app.settingsDataStore
    private val httpClient = OkHttpClient()

    val bots: StateFlow<List<BotProject>> = repo.botsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backtestHistory: StateFlow<List<BacktestReport>> = repo.backtestHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val telemetry: StateFlow<BotEngineTelemetry> = engine.telemetry
    val lastVisionResult: StateFlow<VisionRecognitionResult?> = engine.lastVisionResult
    val lastRankedMoves: StateFlow<List<MoveCandidate>> = engine.lastRankedMoves

    val settings: StateFlow<StudioSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioSettings())

    private val _selectedEditorBotId = MutableStateFlow<Long?>(null)
    val selectedEditorBotId: StateFlow<Long?> = _selectedEditorBotId.asStateFlow()

    private val _editorCode = MutableStateFlow("")
    val editorCode: StateFlow<String> = _editorCode.asStateFlow()

    private val _editorDirty = MutableStateFlow(false)
    val editorDirty: StateFlow<Boolean> = _editorDirty.asStateFlow()

    private val _validationResult = MutableStateFlow<BotValidationResult?>(null)
    val validationResult: StateFlow<BotValidationResult?> = _validationResult.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedBotVersions: StateFlow<List<BotVersionRecord>> = _selectedEditorBotId
        .flatMapLatest { botId ->
            if (botId == null) flowOf(emptyList()) else repo.observeVersions(botId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _logFilter = MutableStateFlow<LogLevel?>(null)
    val logFilter: StateFlow<LogLevel?> = _logFilter.asStateFlow()

    val filteredLogs: StateFlow<List<StudioLogEntry>> = combine(
        logManager.logsFlow,
        _logFilter
    ) { logs, filter ->
        if (filter == null) logs else logs.filter { it.level == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _permissions = MutableStateFlow(app.permissionManager.currentSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _scenarios = MutableStateFlow(backtestingEngine.builtInScenarios())
    val scenarios: StateFlow<List<BacktestScenario>> = _scenarios.asStateFlow()

    private val _latestBacktestReport = MutableStateFlow<BacktestReport?>(null)
    val latestBacktestReport: StateFlow<BacktestReport?> = _latestBacktestReport.asStateFlow()

    private val _comparisonReport = MutableStateFlow<Pair<BacktestReport, BacktestReport>?>(null)
    val comparisonReport: StateFlow<Pair<BacktestReport, BacktestReport>?> = _comparisonReport.asStateFlow()

    private val _visionBitmap = MutableStateFlow<Bitmap?>(null)
    val visionBitmap: StateFlow<Bitmap?> = _visionBitmap.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _githubStatus = MutableStateFlow(GithubRepoStatus())
    val githubStatus: StateFlow<GithubRepoStatus> = _githubStatus.asStateFlow()

    init {
        viewModelScope.launch {
            bots.collect { list ->
                val active = list.firstOrNull { it.isActive } ?: list.firstOrNull()
                engine.selectActiveBot(active)
                if (_selectedEditorBotId.value == null && active != null) {
                    openBotInEditor(active)
                }
            }
        }
        refreshPermissions()
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun refreshPermissions() {
        _permissions.value = app.permissionManager.currentSnapshot()
        engine.refreshPermissionIndicators()
    }

    fun openBotInEditor(bot: BotProject) {
        _selectedEditorBotId.value = bot.id
        _editorCode.value = bot.sourceCode
        _editorDirty.value = false
        _validationResult.value = validator.validate(bot.sourceCode, bot.language)
    }

    fun updateEditorCode(newCode: String, language: BotLanguage) {
        _editorCode.value = newCode
        _editorDirty.value = true
        _validationResult.value = validator.validate(newCode, language)
    }

    fun validateCurrentEditor(language: BotLanguage) {
        val result = validator.validate(_editorCode.value, language)
        _validationResult.value = result
        postMessage(result.summary)
    }

    fun saveEditorChanges(bot: BotProject, bumpVersion: String? = null, notes: String = "Manual edit") {
        viewModelScope.launch {
            repo.saveBotCode(bot, _editorCode.value, bumpVersion, notes)
            _editorDirty.value = false
            _validationResult.value = validator.validate(_editorCode.value, bot.language)
            postMessage("Saved ${bot.name}" + (bumpVersion?.let { " (v$it)" } ?: ""))
        }
    }

    fun loadVersionIntoEditor(version: BotVersionRecord, language: BotLanguage) {
        _editorCode.value = version.sourceCode
        _editorDirty.value = true
        _validationResult.value = validator.validate(version.sourceCode, language)
        postMessage("Loaded snapshot v${version.version} into editor")
    }

    fun createBot(name: String, description: String, language: BotLanguage) {
        viewModelScope.launch {
            val id = repo.createBot(name, description, language)
            val created = bots.value.firstOrNull { it.id == id }
            if (created != null) openBotInEditor(created)
            postMessage("Created bot '$name'")
        }
    }

    fun renameBot(bot: BotProject, newName: String) {
        viewModelScope.launch {
            repo.renameBot(bot, newName)
            postMessage("Renamed to $newName")
        }
    }

    fun duplicateBot(bot: BotProject) {
        viewModelScope.launch {
            repo.duplicateBot(bot)
            postMessage("Duplicated ${bot.name}")
        }
    }

    fun deleteBot(bot: BotProject) {
        viewModelScope.launch {
            repo.deleteBot(bot)
            if (_selectedEditorBotId.value == bot.id) {
                _selectedEditorBotId.value = null
            }
            postMessage("Deleted ${bot.name}")
        }
    }

    fun activateBot(bot: BotProject) {
        viewModelScope.launch {
            repo.activateBot(bot.id)
            engine.selectActiveBot(bot.copy(isActive = true))
            postMessage("Activated ${bot.name}")
        }
    }

    fun deactivateBots() {
        viewModelScope.launch {
            repo.deactivateAllBots()
            engine.selectActiveBot(null)
            postMessage("Deactivated active bot")
        }
    }

    fun importBotFromUri(uri: Uri) {
        viewModelScope.launch {
            storage.readTextFromUri(uri).onSuccess { imported ->
                val lang = when {
                    imported.fileName.endsWith(".kt", ignoreCase = true) -> BotLanguage.KOTLIN
                    imported.fileName.endsWith(".java", ignoreCase = true) -> BotLanguage.JAVA
                    else -> BotLanguage.NAOL_SCRIPT
                }
                val botName = imported.fileName.substringBeforeLast(".").ifBlank { "Imported Bot" }
                val id = repo.createBot(botName, "Imported from ${imported.fileName}", lang, imported.content)
                _selectedEditorBotId.value = id
                _editorCode.value = imported.content
                _editorDirty.value = false
                _validationResult.value = validator.validate(imported.content, lang)
                postMessage("Imported ${imported.fileName}")
            }.onFailure {
                logManager.error("StorageManager", "Import bot failed: ${it.message}")
                postMessage("Failed to import bot file")
            }
        }
    }

    fun exportBotToUri(uri: Uri, content: String, label: String) {
        viewModelScope.launch {
            storage.writeTextToUri(uri, content).onSuccess {
                logManager.info("StorageManager", "Exported $label via SAF.")
                postMessage("Exported $label")
            }.onFailure {
                logManager.error("StorageManager", "Export failed: ${it.message}")
                postMessage("Export failed")
            }
        }
    }

    fun importBacktestScenario(uri: Uri) {
        viewModelScope.launch {
            storage.readTextFromUri(uri).onSuccess { file ->
                backtestingEngine.parseImportedScenarioJson(file.content, file.fileName)
                    .onSuccess { scenario ->
                        _scenarios.value = listOf(scenario) + _scenarios.value
                        postMessage("Imported scenario '${scenario.name}'")
                    }
                    .onFailure {
                        postMessage("Invalid scenario JSON: ${it.message}")
                    }
            }.onFailure {
                postMessage("Could not read scenario file")
            }
        }
    }

    fun runBacktest(bot: BotProject, scenario: BacktestScenario) {
        viewModelScope.launch(Dispatchers.Default) {
            val report = backtestingEngine.runBacktest(bot, scenario)
            _latestBacktestReport.value = report
            repo.recordBacktestReport(bot, report)

            val allReports = backtestHistory.value
            val totalCompleted = allReports.count { it.completedScenarios > 0 } + report.completedScenarios
            val totalRuns = allReports.size + 1
            val successRate = (totalCompleted.toDouble() / totalRuns.toDouble()) * 100.0

            engine.recordBacktestSessionMetrics(
                scoreAchieved = report.scoreAchieved,
                succeeded = report.completedScenarios > 0,
                validMoves = report.validMoves,
                failedMoves = report.invalidMoves,
                avgProcessingMs = report.averageProcessingTimeMs.toLong().coerceAtLeast(1L),
                overallSuccessRate = successRate
            )

            logManager.info(
                "Backtesting",
                "Completed '${scenario.name}' on '${bot.name}': score=${report.scoreAchieved}, valid=${report.validMoves}/${report.totalMoves} (${"%.1f".format(report.validMovePercentage)}%)"
            )
            postMessage("Backtest complete: ${report.scoreAchieved} pts (${report.validMoves} moves)")
        }
    }

    fun compareBots(botA: BotProject, botB: BotProject, scenario: BacktestScenario) {
        viewModelScope.launch(Dispatchers.Default) {
            val rA = backtestingEngine.runBacktest(botA, scenario)
            val rB = backtestingEngine.runBacktest(botB, scenario)
            _comparisonReport.value = rA to rB
            logManager.info(
                "Backtesting",
                "Compared ${botA.name} (${rA.scoreAchieved} pts) vs ${botB.name} (${rB.scoreAchieved} pts) on ${scenario.name}."
            )
        }
    }

    fun startBot() {
        val active = bots.value.firstOrNull { it.isActive } ?: bots.value.firstOrNull()
        if (active == null) {
            postMessage("Create or activate a bot first")
            return
        }
        val started = engine.startBot(active, settings.value.floatingControlsEnabled)
        if (!started) {
            postMessage(telemetry.value.lastErrorMessage ?: "Unable to start bot")
        }
    }

    fun pauseBot() = engine.pauseBot()
    fun resumeBot() = engine.resumeBot()
    fun stopBot() = engine.stopBot()
    fun emergencyStop() = engine.emergencyStop("Emergency Stop triggered from Studio UI")

    fun setExecutionMode(mode: ExecutionMode) = engine.setExecutionMode(mode)

    fun setTargetGame(profile: TargetGameProfile) {
        engine.setTargetGame(profile)
        viewModelScope.launch { settingsStore.updateTargetGame(profile) }
    }

    fun handleMediaProjectionConsent(resultCode: Int, data: Intent, width: Int, height: Int, densityDpi: Int) {
        com.example.automation.AutomationForegroundService.startService(
            app,
            settings.value.floatingControlsEnabled
        )
        val ok = app.screenCaptureManager.startProjection(resultCode, data, width, height, densityDpi)
        refreshPermissions()
        if (ok) {
            logManager.info("ScreenCapture", "MediaProjection started (${width}x${height}).")
            postMessage("Screen Capture active")
        } else {
            logManager.error("ScreenCapture", "MediaProjection initialization failed.")
            postMessage("Screen Capture failed to start")
        }
    }

    fun stopMediaProjection() {
        app.screenCaptureManager.stopProjection()
        refreshPermissions()
        postMessage("Screen Capture stopped")
    }

    fun captureLiveVisionFrame() {
        val frame = app.screenCaptureManager.captureLatestBitmap()
        if (frame == null) {
            postMessage("No active MediaProjection frame available. Enable Screen Capture or analyze a screenshot.")
            return
        }
        _visionBitmap.value = frame
        engine.analyzeBitmapOnDemand(frame, "MediaProjection")
    }

    fun analyzePickedScreenshot(uri: Uri) {
        viewModelScope.launch {
            storage.decodeBitmapFromUri(uri).onSuccess { bitmap ->
                _visionBitmap.value = bitmap
                engine.analyzeBitmapOnDemand(bitmap, "PickedImage")
                postMessage("Screenshot analyzed")
            }.onFailure {
                postMessage("Failed to decode image")
            }
        }
    }

    fun analyzeCalibrationFrame() {
        viewModelScope.launch(Dispatchers.Default) {
            val profile = telemetry.value.targetGame
            val rows = profile.gridRows
            val cols = profile.gridCols
            val cells = MutableList(rows * cols) { 0 }
            for (c in 0 until cols - 2) cells[2 * cols + c] = 1
            for (r in 4 until rows - 1) cells[r * cols + 3] = 2
            cells[0] = 1; cells[1] = 1; cells[cols] = 1
            val board = BoardGrid(rows, cols, cells)
            val pieces = listOf(
                StandardPieceCatalog.H3,
                StandardPieceCatalog.SQ2,
                StandardPieceCatalog.L_SMALL
            )
            val bitmap = app.blockDetector.renderSyntheticGameFrame(board, pieces)
            _visionBitmap.value = bitmap
            engine.analyzeBitmapOnDemand(bitmap, "CalibrationFrame")
            postMessage("Calibration frame analyzed")
        }
    }

    fun setLogFilter(level: LogLevel?) {
        _logFilter.value = level
    }

    fun clearLogs() {
        viewModelScope.launch {
            logManager.clearLogs()
            postMessage("Logs cleared")
        }
    }

    fun exportLogs(uri: Uri) {
        viewModelScope.launch {
            val text = logManager.exportLogsAsText()
            exportBotToUri(uri, text, "diagnostic logs")
        }
    }

    fun updateGithubRepoUrl(url: String) {
        viewModelScope.launch { settingsStore.updateGithubRepoUrl(url) }
    }

    fun updateAutoVerifyBoard(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateAutoVerifyBoard(enabled) }
    }

    fun updateFloatingControls(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateFloatingControls(enabled) }
    }

    fun updateStepDelay(delayMs: Long) {
        viewModelScope.launch { settingsStore.updateStepDelayMs(delayMs) }
    }

    fun updateBatteryThrottle(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateBatteryThrottle(enabled) }
    }

    fun updateMaxSessionMoves(maxMoves: Int) {
        viewModelScope.launch { settingsStore.updateMaxSessionMoves(maxMoves) }
    }

    fun checkGithubRepository(repoUrl: String) {
        val cleaned = repoUrl.trim().removeSuffix("/")
        val match = Regex("""github\.com/([^/]+)/([^/]+)""").find(cleaned)
        if (match == null) {
            _githubStatus.value = GithubRepoStatus(statusText = "Enter a valid https://github.com/owner/repo URL")
            return
        }
        val owner = match.groupValues[1]
        val repoName = match.groupValues[2]

        viewModelScope.launch {
            _githubStatus.value = GithubRepoStatus(isChecking = true, statusText = "Querying GitHub API...")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/$owner/$repoName")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IOException("HTTP ${resp.code}")
                        }
                        val body = resp.body?.string().orEmpty()
                        val json = JSONObject(body)
                        GithubRepoStatus(
                            isChecking = false,
                            statusText = "Connected to $owner/$repoName",
                            stars = json.optInt("stargazers_count", 0),
                            defaultBranch = json.optString("default_branch", "main")
                        )
                    }
                }
            }
            result.onSuccess {
                _githubStatus.value = it
                logManager.info("GitHubSync", "Verified repository $owner/$repoName (branch=${it.defaultBranch}).")
            }.onFailure { err ->
                _githubStatus.value = GithubRepoStatus(
                    isChecking = false,
                    statusText = "Sync error: ${err.message}"
                )
                logManager.warning("GitHubSync", "GitHub check failed: ${err.message}")
            }
        }
    }

    fun accessibilityIntent(): Intent = app.permissionManager.accessibilitySettingsIntent()
    fun overlayIntent(): Intent = app.permissionManager.overlaySettingsIntent()
    fun batteryIntent(): Intent = app.permissionManager.batterySettingsIntent()
    fun mediaProjectionConsentIntent(): Intent = app.screenCaptureManager.createConsentIntent()
}
