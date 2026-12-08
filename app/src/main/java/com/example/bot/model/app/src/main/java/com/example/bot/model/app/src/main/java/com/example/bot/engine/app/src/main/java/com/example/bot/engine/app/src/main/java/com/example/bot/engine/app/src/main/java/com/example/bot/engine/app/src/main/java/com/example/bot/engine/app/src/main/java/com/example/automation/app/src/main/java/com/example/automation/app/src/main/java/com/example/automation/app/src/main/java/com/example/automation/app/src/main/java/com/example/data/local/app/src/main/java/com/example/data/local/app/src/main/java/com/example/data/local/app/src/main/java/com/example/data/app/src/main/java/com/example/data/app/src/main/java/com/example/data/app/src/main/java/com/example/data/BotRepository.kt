package com.example.data

import com.example.bot.engine.BotValidator
import com.example.bot.model.BacktestReport
import com.example.bot.model.BotLanguage
import com.example.bot.model.BotProject
import com.example.bot.model.BotStrategyConfig
import com.example.bot.model.BotVersionRecord
import com.example.data.local.BacktestRunEntity
import com.example.data.local.BotProjectEntity
import com.example.data.local.BotVersionEntity
import com.example.data.local.StudioDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class BotRepository(
    private val dao: StudioDao,
    private val validator: BotValidator,
    private val logManager: LogManager
) {
    val botsFlow: Flow<List<BotProject>> = dao.observeBots().map { list ->
        list.map { it.toDomain() }
    }

    val backtestHistoryFlow: Flow<List<BacktestReport>> = dao.observeBacktestRuns().map { list ->
        list.map { it.toDomain() }
    }

    fun observeVersions(botId: Long): Flow<List<BotVersionRecord>> =
        dao.observeVersionsForBot(botId).map { list ->
            list.map {
                BotVersionRecord(
                    id = it.id,
                    botId = it.botId,
                    version = it.version,
                    sourceCode = it.sourceCode,
                    notes = it.notes,
                    createdAt = it.createdAt
                )
            }
        }

    suspend fun ensureSeedTemplates() {
        if (dao.getAllBotsOnce().isNotEmpty()) return

        val starterBots = listOf(
            BotProject(
                name = "Sentinel LineClear",
                description = "Balanced 10x10 look-ahead solver prioritizing multi-line clears and zero isolated holes.",
                version = "1.2.0",
                language = BotLanguage.NAOL_SCRIPT,
                sourceCode = DEFAULT_NAOL_SCRIPT,
                strategyConfig = validator.validate(DEFAULT_NAOL_SCRIPT, BotLanguage.NAOL_SCRIPT).parsedStrategy,
                isActive = true
            ),
            BotProject(
                name = "Apex Lookahead Pro",
                description = "Native Kotlin NaolBot contract using depth-2 permutation search and corner anchoring.",
                version = "2.0.1",
                language = BotLanguage.KOTLIN,
                sourceCode = DEFAULT_KOTLIN_BOT,
                strategyConfig = validator.validate(DEFAULT_KOTLIN_BOT, BotLanguage.KOTLIN).parsedStrategy,
                isActive = false
            ),
            BotProject(
                name = "Legacy Grid Heuristic",
                description = "Java-compatible puzzle strategy prioritizing surface flatness and rapid step execution.",
                version = "1.0.4",
                language = BotLanguage.JAVA,
                sourceCode = DEFAULT_JAVA_BOT,
                strategyConfig = validator.validate(DEFAULT_JAVA_BOT, BotLanguage.JAVA).parsedStrategy,
                isActive = false
            )
        )

        starterBots.forEach { bot ->
            val id = dao.insertBot(bot.toEntity())
            dao.insertVersion(
                BotVersionEntity(
                    botId = id,
                    version = bot.version,
                    sourceCode = bot.sourceCode,
                    notes = "Initial studio template"
                )
            )
        }
        logManager.info("BotRepository", "Initialized 3 starter bot templates in local Room workspace.")
    }

    suspend fun createBot(
        name: String,
        description: String,
        language: BotLanguage,
        sourceCode: String? = null
    ): Long {
        val code = sourceCode ?: when (language) {
            BotLanguage.NAOL_SCRIPT -> DEFAULT_NAOL_SCRIPT.replace("Sentinel LineClear", name)
            BotLanguage.KOTLIN -> DEFAULT_KOTLIN_BOT.replace("SentinelKotlinBot", sanitizeClassName(name))
            BotLanguage.JAVA -> DEFAULT_JAVA_BOT.replace("LegacyJavaBot", sanitizeClassName(name))
        }
        val parsed = validator.validate(code, language).parsedStrategy
        val now = System.currentTimeMillis()
        val id = dao.insertBot(
            BotProject(
                name = name.ifBlank { "Untitled Bot" },
                description = description.ifBlank { "Custom puzzle automation bot" },
                version = "1.0.0",
                language = language,
                sourceCode = code,
                strategyConfig = parsed,
                isActive = false,
                createdAt = now,
                updatedAt = now
            ).toEntity()
        )
        dao.insertVersion(
            BotVersionEntity(
                botId = id,
                version = "1.0.0",
                sourceCode = code,
                notes = "Created project"
            )
        )
        logManager.info("BotLibrary", "Created bot project '$name' (${language.displayName}).")
        return id
    }

    suspend fun saveBotCode(bot: BotProject, newSourceCode: String, bumpVersion: String? = null, versionNotes: String = "Saved edits") {
        val validation = validator.validate(newSourceCode, bot.language)
        val nextVersion = bumpVersion ?: bot.version
        val updated = bot.copy(
            sourceCode = newSourceCode,
            version = nextVersion,
            strategyConfig = validation.parsedStrategy,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateBot(updated.toEntity())
        if (bumpVersion != null) {
            dao.insertVersion(
                BotVersionEntity(
                    botId = bot.id,
                    version = nextVersion,
                    sourceCode = newSourceCode,
                    notes = versionNotes
                )
            )
        }
        logManager.info("CodeEditor", "Saved '${bot.name}' v$nextVersion (${validation.summary})")
    }

    suspend fun renameBot(bot: BotProject, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        dao.updateBot(bot.copy(name = clean, updatedAt = System.currentTimeMillis()).toEntity())
        logManager.info("BotLibrary", "Renamed bot '${bot.name}' -> '$clean'.")
    }

    suspend fun duplicateBot(bot: BotProject): Long {
        val now = System.currentTimeMillis()
        val copyName = "${bot.name} Copy"
        val id = dao.insertBot(
            bot.copy(
                id = 0L,
                name = copyName,
                isActive = false,
                createdAt = now,
                updatedAt = now,
                totalTests = 0,
                lastBacktestScore = 0,
                lastSuccessRate = 0.0
            ).toEntity()
        )
        dao.insertVersion(
            BotVersionEntity(
                botId = id,
                version = bot.version,
                sourceCode = bot.sourceCode,
                notes = "Duplicated from ${bot.name}"
            )
        )
        logManager.info("BotLibrary", "Duplicated '${bot.name}' as '$copyName'.")
        return id
    }

    suspend fun deleteBot(bot: BotProject) {
        dao.deleteBotById(bot.id)
        logManager.warning("BotLibrary", "Deleted bot project '${bot.name}'.")
    }

    suspend fun activateBot(botId: Long) {
        dao.setActiveBot(botId)
        val bot = dao.getBotById(botId)
        logManager.info("BotLibrary", "Activated bot '${bot?.name ?: botId}'.")
    }

    suspend fun deactivateAllBots() {
        dao.deactivateAllBots()
        logManager.info("BotLibrary", "Deactivated active bot.")
    }

    suspend fun recordBacktestReport(bot: BotProject, report: BacktestReport) {
        dao.insertBacktestRun(
            BacktestRunEntity(
                botId = bot.id,
                botName = report.botName,
                botVersion = report.botVersion,
                scenarioName = report.scenarioName,
                totalScenarios = report.totalScenarios,
                completedScenarios = report.completedScenarios,
                failedScenarios = report.failedScenarios,
                totalMoves = report.totalMoves,
                validMoves = report.validMoves,
                invalidMoves = report.invalidMoves,
                validMovePct = report.validMovePercentage,
                avgMoves = report.averageMovesPerSession,
                avgProcessingMs = report.averageProcessingTimeMs,
                scoreAchieved = report.scoreAchieved,
                scoreImprovement = report.scoreImprovement,
                createdAt = report.completedAt
            )
        )
        dao.updateBot(
            bot.copy(
                totalTests = bot.totalTests + 1,
                lastBacktestScore = report.scoreAchieved,
                lastSuccessRate = report.validMovePercentage,
                updatedAt = System.currentTimeMillis()
            ).toEntity()
        )
    }

    suspend fun clearBacktestHistory() {
        dao.clearBacktestRuns()
    }

    private fun sanitizeClassName(name: String): String {
        val alpha = name.replace(Regex("[^A-Za-z0-9]"), "")
        return if (alpha.isEmpty() || alpha.first().isDigit()) "CustomNaolBot" else alpha
    }

    private fun BotProjectEntity.toDomain(): BotProject {
        val lang = runCatching { BotLanguage.valueOf(language) }.getOrDefault(BotLanguage.NAOL_SCRIPT)
        return BotProject(
            id = id,
            name = name,
            description = description,
            version = version,
            language = lang,
            sourceCode = sourceCode,
            strategyConfig = decodeStrategy(strategyJson),
            isActive = isActive,
            createdAt = createdAt,
            updatedAt = updatedAt,
            totalTests = totalTests,
            lastBacktestScore = lastBacktestScore,
            lastSuccessRate = lastSuccessRate
        )
    }

    private fun BotProject.toEntity(): BotProjectEntity {
        return BotProjectEntity(
            id = id,
            name = name,
            description = description,
            version = version,
            language = language.name,
            sourceCode = sourceCode,
            strategyJson = encodeStrategy(strategyConfig),
            isActive = isActive,
            createdAt = createdAt,
            updatedAt = updatedAt,
            totalTests = totalTests,
            lastBacktestScore = lastBacktestScore,
            lastSuccessRate = lastSuccessRate
        )
    }

    private fun BacktestRunEntity.toDomain(): BacktestReport {
        return BacktestReport(
            id = id,
            botId = botId,
            botName = botName,
            botVersion = botVersion,
            scenarioName = scenarioName,
            totalScenarios = totalScenarios,
            completedScenarios = completedScenarios,
            failedScenarios = failedScenarios,
            totalMoves = totalMoves,
            validMoves = validMoves,
            invalidMoves = invalidMoves,
            validMovePercentage = validMovePct,
            averageMovesPerSession = avgMoves,
            averageProcessingTimeMs = avgProcessingMs,
            scoreAchieved = scoreAchieved,
            scoreImprovement = scoreImprovement,
            completedAt = createdAt
        )
    }

    private fun encodeStrategy(config: BotStrategyConfig): String {
        return JSONObject().apply {
            put("lineClearWeight", config.lineClearWeight)
            put("comboBonusWeight", config.comboBonusWeight)
            put("holePenaltyWeight", config.holePenaltyWeight)
            put("bumpinessWeight", config.bumpinessWeight)
            put("edgeAffinityWeight", config.edgeAffinityWeight)
            put("lookAheadDepth", config.lookAheadDepth)
            put("stepDelayMs", config.stepDelayMs)
            put("minVisionConfidence", config.minVisionConfidence)
            put("verifyAfterMove", config.verifyAfterMove)
            put("preferCorners", config.preferCorners)
            put("maxMovesPerSession", config.maxMovesPerSession)
        }.toString()
    }

    private fun decodeStrategy(json: String): BotStrategyConfig {
        return runCatching {
            val obj = JSONObject(json)
            BotStrategyConfig(
                lineClearWeight = obj.optDouble("lineClearWeight", 120.0),
                comboBonusWeight = obj.optDouble("comboBonusWeight", 65.0),
                holePenaltyWeight = obj.optDouble("holePenaltyWeight", -45.0),
                bumpinessWeight = obj.optDouble("bumpinessWeight", -12.0),
                edgeAffinityWeight = obj.optDouble("edgeAffinityWeight", 14.0),
                lookAheadDepth = obj.optInt("lookAheadDepth", 2),
                stepDelayMs = obj.optLong("stepDelayMs", 350L),
                minVisionConfidence = obj.optDouble("minVisionConfidence", 0.78),
                verifyAfterMove = obj.optBoolean("verifyAfterMove", true),
                preferCorners = obj.optBoolean("preferCorners", true),
                maxMovesPerSession = obj.optInt("maxMovesPerSession", 500)
            )
        }.getOrDefault(BotStrategyConfig())
    }

    companion object {
        val DEFAULT_NAOL_SCRIPT = """
            // Naol Game Bot Studio - Sandboxed Strategy Script
            bot "Sentinel LineClear"
            version "1.2.0"

            strategy {
                weight line_clear = 140.0
                weight combo_bonus = 75.0
                weight hole_penalty = -55.0
                weight bumpiness = -14.0
                weight edge_affinity = 16.0
                lookahead = 2
                step_delay_ms = 320
                min_confidence = 0.78
                verify_after_move = true
                prefer_corners = true
                max_moves = 500
                rule avoid_isolated_holes
                rule prioritize_multi_line_clear
            }
        """.trimIndent()

        val DEFAULT_KOTLIN_BOT = """
            package com.naol.bots

            import com.example.bot.model.*

            /**
             * Native Kotlin Bot Strategy Contract
             */
            class SentinelKotlinBot : NaolBot {
                val lineClearWeight = 160.0
                val comboBonusWeight = 90.0
                val holePenaltyWeight = -60.0
                val bumpinessWeight = -10.0
                val edgeAffinityWeight = 18.0
                val lookAheadDepth = 2
                val stepDelayMs = 280
                val verifyAfterMove = true
                val preferCorners = true

                override fun onSelectMove(board: BoardGrid, pieces: List<BlockPiece>): MoveCandidate? {
                    // Delegated to sandboxed PuzzleSolver with configured heuristic weights
                    return solver.findBestMove(board, pieces, strategyConfig)
                }
            }
        """.trimIndent()

        val DEFAULT_JAVA_BOT = """
            package com.naol.bots;

            import com.example.bot.model.*;

            public class LegacyJavaBot implements NaolBot {
                public final double lineClearWeight = 110.0;
                public final double holePenaltyWeight = -40.0;
                public final double bumpinessWeight = -18.0;
                public final int lookAheadDepth = 1;
                public final long stepDelayMs = 400;
                public final boolean verifyAfterMove = true;

                @Override
                public MoveCandidate onSelectMove(BoardGrid board, List<BlockPiece> pieces) {
                    return solver.findBestMove(board, pieces, strategyConfig);
                }
            }
        """.trimIndent()
    }
}
