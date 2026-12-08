package com.example.bot.engine

import com.example.bot.model.BotLanguage
import com.example.bot.model.BotStrategyConfig
import com.example.bot.model.BotValidationResult
import com.example.bot.model.CodeDiagnostic
import com.example.bot.model.DiagnosticSeverity

class BotValidator {

    private val forbiddenTokens = listOf(
        "DexClassLoader",
        "PathClassLoader",
        "Runtime.getRuntime",
        "ProcessBuilder",
        "System.load",
        "System.loadLibrary",
        "exec(",
        "Class.forName"
    )

    fun validate(sourceCode: String, language: BotLanguage): BotValidationResult {
        val diagnostics = mutableListOf<CodeDiagnostic>()
        val lines = sourceCode.lines()

        if (sourceCode.isBlank()) {
            diagnostics.add(
                CodeDiagnostic(
                    line = 1,
                    column = 1,
                    message = "Bot source code cannot be empty.",
                    severity = DiagnosticSeverity.ERROR
                )
            )
            return BotValidationResult(
                isValid = false,
                diagnostics = diagnostics,
                parsedStrategy = BotStrategyConfig(),
                summary = "Validation failed: empty source file."
            )
        }

        // Security sandbox check across all languages
        lines.forEachIndexed { index, rawLine ->
            val trimmed = rawLine.trim()
            if (!trimmed.startsWith("//") && !trimmed.startsWith("#")) {
                for (token in forbiddenTokens) {
                    val col = rawLine.indexOf(token)
                    if (col >= 0) {
                        diagnostics.add(
                            CodeDiagnostic(
                                line = index + 1,
                                column = col + 1,
                                message = "Security policy violation: '$token' is prohibited inside the sandboxed bot runtime.",
                                severity = DiagnosticSeverity.ERROR
                            )
                        )
                    }
                }
            }
        }

        // Brace balance check
        var braceBalance = 0
        lines.forEachIndexed { index, line ->
            val stripped = stripInlineComment(line, language)
            for (ch in stripped) {
                if (ch == '{') braceBalance++
                if (ch == '}') braceBalance--
                if (braceBalance < 0) {
                    diagnostics.add(
                        CodeDiagnostic(
                            line = index + 1,
                            column = 1,
                            message = "Unexpected closing brace '}'.",
                            severity = DiagnosticSeverity.ERROR
                        )
                    )
                    braceBalance = 0
                }
            }
        }
        if (braceBalance > 0) {
            diagnostics.add(
                CodeDiagnostic(
                    line = lines.size,
                    column = 1,
                    message = "Unclosed block: missing $braceBalance closing brace(s) '}'.",
                    severity = DiagnosticSeverity.ERROR
                )
            )
        }

        var config = BotStrategyConfig()

        when (language) {
            BotLanguage.NAOL_SCRIPT -> {
                config = validateNaolScript(lines, diagnostics, config)
            }
            BotLanguage.KOTLIN -> {
                config = validateJvmBot(lines, diagnostics, config, isKotlin = true)
            }
            BotLanguage.JAVA -> {
                config = validateJvmBot(lines, diagnostics, config, isKotlin = false)
            }
        }

        val errors = diagnostics.count { it.severity == DiagnosticSeverity.ERROR }
        val warnings = diagnostics.count { it.severity == DiagnosticSeverity.WARNING }
        val isValid = errors == 0
        val summary = if (isValid) {
            "Validated ${language.displayName}: 0 errors, $warnings warning(s). Lookahead=${config.lookAheadDepth}, StepDelay=${config.stepDelayMs}ms."
        } else {
            "Compilation failed: $errors error(s), $warnings warning(s)."
        }

        return BotValidationResult(
            isValid = isValid,
            diagnostics = diagnostics,
            parsedStrategy = config,
            summary = summary
        )
    }

    private fun validateNaolScript(
        lines: List<String>,
        diagnostics: MutableList<CodeDiagnostic>,
        initial: BotStrategyConfig
    ): BotStrategyConfig {
        var config = initial
        var hasBotHeader = false
        var hasStrategyBlock = false

        val allowedKeys = setOf(
            "line_clear",
            "combo_bonus",
            "hole_penalty",
            "bumpiness",
            "edge_affinity",
            "lookahead",
            "step_delay_ms",
            "min_confidence",
            "verify_after_move",
            "prefer_corners",
            "max_moves"
        )

        lines.forEachIndexed { index, raw ->
            val lineNum = index + 1
            val line = stripInlineComment(raw, BotLanguage.NAOL_SCRIPT).trim()
            if (line.isEmpty() || line == "{" || line == "}") return@forEachIndexed

            when {
                line.startsWith("bot ") -> {
                    hasBotHeader = true
                    if (!line.contains("\"")) {
                        diagnostics.add(
                            CodeDiagnostic(lineNum, 1, "Bot declaration requires a quoted name, e.g. bot \"Sentinel\".", DiagnosticSeverity.ERROR)
                        )
                    }
                }
                line.startsWith("version ") -> Unit
                line.startsWith("strategy") -> {
                    hasStrategyBlock = true
                }
                line.startsWith("rule ") -> {
                    val ruleName = line.removePrefix("rule ").trim()
                    if (ruleName.isEmpty()) {
                        diagnostics.add(
                            CodeDiagnostic(lineNum, 1, "Empty rule directive.", DiagnosticSeverity.WARNING)
                        )
                    }
                }
                line.contains("=") -> {
                    val clean = line.removePrefix("weight ").trim()
                    val parts = clean.split("=", limit = 2)
                    val key = parts[0].trim()
                    val valueStr = parts.getOrNull(1)?.trim().orEmpty()

                    if (key !in allowedKeys) {
                        diagnostics.add(
                            CodeDiagnostic(lineNum, 1, "Unknown strategy parameter '$key'.", DiagnosticSeverity.WARNING)
                        )
                    } else {
                        config = applyParameter(key, valueStr, lineNum, diagnostics, config)
                    }
                }
                else -> {
                    diagnostics.add(
                        CodeDiagnostic(lineNum, 1, "Unrecognized NaolScript statement: '$line'.", DiagnosticSeverity.ERROR)
                    )
                }
            }
        }

        if (!hasBotHeader) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Missing 'bot \"Name\"' header declaration.", DiagnosticSeverity.WARNING)
            )
        }
        if (!hasStrategyBlock) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Missing 'strategy { ... }' configuration block; default weights will apply.", DiagnosticSeverity.INFO)
            )
        }
        return config
    }

    private fun validateJvmBot(
        lines: List<String>,
        diagnostics: MutableList<CodeDiagnostic>,
        initial: BotStrategyConfig,
        isKotlin: Boolean
    ): BotStrategyConfig {
        var config = initial
        val fullText = lines.joinToString("\n")

        if (!fullText.contains("class ")) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Missing bot class declaration.", DiagnosticSeverity.ERROR)
            )
        }
        if (!fullText.contains("NaolBot")) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Bot class must implement or extend NaolBot contract.", DiagnosticSeverity.ERROR)
            )
        }
        if (!fullText.contains("onSelectMove")) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Missing required method 'onSelectMove(board, pieces)'.", DiagnosticSeverity.ERROR)
            )
        }
        if (isKotlin && !fullText.contains("fun ")) {
            diagnostics.add(
                CodeDiagnostic(1, 1, "Kotlin bot requires 'fun onSelectMove(...)' declaration.", DiagnosticSeverity.ERROR)
            )
        }

        // Extract numeric strategy parameters declared in Kotlin/Java source
        val kvRegex = Regex("""(lineClearWeight|comboBonusWeight|holePenaltyWeight|bumpinessWeight|edgeAffinityWeight|lookAheadDepth|stepDelayMs|minVisionConfidence|verifyAfterMove|preferCorners|maxMovesPerSession)\s*=\s*([-\d.]+|true|false)""")
        lines.forEachIndexed { idx, line ->
            val match = kvRegex.find(line)
            if (match != null) {
                val rawKey = match.groupValues[1]
                val rawVal = match.groupValues[2]
                val mappedKey = when (rawKey) {
                    "lineClearWeight" -> "line_clear"
                    "comboBonusWeight" -> "combo_bonus"
                    "holePenaltyWeight" -> "hole_penalty"
                    "bumpinessWeight" -> "bumpiness"
                    "edgeAffinityWeight" -> "edge_affinity"
                    "lookAheadDepth" -> "lookahead"
                    "stepDelayMs" -> "step_delay_ms"
                    "minVisionConfidence" -> "min_confidence"
                    "verifyAfterMove" -> "verify_after_move"
                    "preferCorners" -> "prefer_corners"
                    "maxMovesPerSession" -> "max_moves"
                    else -> rawKey
                }
                config = applyParameter(mappedKey, rawVal, idx + 1, diagnostics, config)
            }
        }
        return config
    }

    private fun applyParameter(
        key: String,
        valueStr: String,
        lineNum: Int,
        diagnostics: MutableList<CodeDiagnostic>,
        current: BotStrategyConfig
    ): BotStrategyConfig {
        return when (key) {
            "line_clear" -> parseDouble(valueStr, lineNum, key, diagnostics)?.let {
                current.copy(lineClearWeight = it)
            } ?: current
            "combo_bonus" -> parseDouble(valueStr, lineNum, key, diagnostics)?.let {
                current.copy(comboBonusWeight = it)
            } ?: current
            "hole_penalty" -> parseDouble(valueStr, lineNum, key, diagnostics)?.let {
                current.copy(holePenaltyWeight = it)
            } ?: current
            "bumpiness" -> parseDouble(valueStr, lineNum, key, diagnostics)?.let {
                current.copy(bumpinessWeight = it)
            } ?: current
            "edge_affinity" -> parseDouble(valueStr, lineNum, key, diagnostics)?.let {
                current.copy(edgeAffinityWeight = it)
            } ?: current
            "lookahead" -> {
                val v = valueStr.toIntOrNull()
                if (v == null || v !in 1..3) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "lookahead must be an integer between 1 and 3.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(lookAheadDepth = v)
                }
            }
            "step_delay_ms" -> {
                val v = valueStr.toLongOrNull()
                if (v == null || v !in 50L..5000L) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "step_delay_ms must be between 50 and 5000.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(stepDelayMs = v)
                }
            }
            "min_confidence" -> {
                val v = valueStr.toDoubleOrNull()
                if (v == null || v !in 0.3..1.0) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "min_confidence must be between 0.30 and 1.00.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(minVisionConfidence = v)
                }
            }
            "verify_after_move" -> {
                val v = valueStr.toBooleanStrictOrNull()
                if (v == null) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "verify_after_move must be true or false.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(verifyAfterMove = v)
                }
            }
            "prefer_corners" -> {
                val v = valueStr.toBooleanStrictOrNull()
                if (v == null) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "prefer_corners must be true or false.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(preferCorners = v)
                }
            }
            "max_moves" -> {
                val v = valueStr.toIntOrNull()
                if (v == null || v !in 10..5000) {
                    diagnostics.add(CodeDiagnostic(lineNum, 1, "max_moves must be between 10 and 5000.", DiagnosticSeverity.ERROR))
                    current
                } else {
                    current.copy(maxMovesPerSession = v)
                }
            }
            else -> current
        }
    }

    private fun parseDouble(
        raw: String,
        lineNum: Int,
        key: String,
        diagnostics: MutableList<CodeDiagnostic>
    ): Double? {
        val parsed = raw.toDoubleOrNull()
        if (parsed == null) {
            diagnostics.add(
                CodeDiagnostic(lineNum, 1, "Expected numeric value for '$key', found '$raw'.", DiagnosticSeverity.ERROR)
            )
        }
        return parsed
    }

    private fun stripInlineComment(line: String, language: BotLanguage): String {
        val slashIdx = line.indexOf("//")
        val hashIdx = if (language == BotLanguage.NAOL_SCRIPT) line.indexOf("#") else -1
        val cut = listOf(slashIdx, hashIdx).filter { it >= 0 }.minOrNull()
        return if (cut != null) line.substring(0, cut) else line
    }
}
