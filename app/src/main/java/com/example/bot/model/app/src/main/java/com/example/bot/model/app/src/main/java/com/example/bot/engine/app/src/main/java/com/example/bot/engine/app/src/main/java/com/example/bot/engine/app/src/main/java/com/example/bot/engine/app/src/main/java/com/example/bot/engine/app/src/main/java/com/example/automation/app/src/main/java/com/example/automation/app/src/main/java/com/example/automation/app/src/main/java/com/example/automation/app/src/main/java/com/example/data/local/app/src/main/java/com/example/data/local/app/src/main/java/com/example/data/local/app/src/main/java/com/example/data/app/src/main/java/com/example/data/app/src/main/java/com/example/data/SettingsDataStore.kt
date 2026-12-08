package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.bot.model.TargetGameProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "naol_studio_settings")

data class StudioSettings(
    val githubRepoUrl: String = "https://github.com/naol-studio/NaolGameBotStudio",
    val autoVerifyBoardAfterMove: Boolean = true,
    val floatingControlsEnabled: Boolean = false,
    val defaultTargetGame: TargetGameProfile = TargetGameProfile.BLOCK_PUZZLE_10X10,
    val defaultStepDelayMs: Long = 350L,
    val batteryAwareThrottle: Boolean = true,
    val maxSessionMoves: Int = 500
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val GITHUB_REPO_URL = stringPreferencesKey("github_repo_url")
        val AUTO_VERIFY_BOARD = booleanPreferencesKey("auto_verify_board")
        val FLOATING_CONTROLS = booleanPreferencesKey("floating_controls")
        val TARGET_GAME = stringPreferencesKey("target_game")
        val STEP_DELAY_MS = longPreferencesKey("step_delay_ms")
        val BATTERY_THROTTLE = booleanPreferencesKey("battery_throttle")
        val MAX_SESSION_MOVES = intPreferencesKey("max_session_moves")
    }

    val settingsFlow: Flow<StudioSettings> = context.studioDataStore.data.map { prefs ->
        val profileName = prefs[Keys.TARGET_GAME] ?: TargetGameProfile.BLOCK_PUZZLE_10X10.name
        val profile = runCatching { TargetGameProfile.valueOf(profileName) }
            .getOrDefault(TargetGameProfile.BLOCK_PUZZLE_10X10)

        StudioSettings(
            githubRepoUrl = prefs[Keys.GITHUB_REPO_URL]
                ?: "https://github.com/naol-studio/NaolGameBotStudio",
            autoVerifyBoardAfterMove = prefs[Keys.AUTO_VERIFY_BOARD] ?: true,
            floatingControlsEnabled = prefs[Keys.FLOATING_CONTROLS] ?: false,
            defaultTargetGame = profile,
            defaultStepDelayMs = prefs[Keys.STEP_DELAY_MS] ?: 350L,
            batteryAwareThrottle = prefs[Keys.BATTERY_THROTTLE] ?: true,
            maxSessionMoves = prefs[Keys.MAX_SESSION_MOVES] ?: 500
        )
    }

    suspend fun updateGithubRepoUrl(url: String) {
        context.studioDataStore.edit { it[Keys.GITHUB_REPO_URL] = url.trim() }
    }

    suspend fun updateAutoVerifyBoard(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.AUTO_VERIFY_BOARD] = enabled }
    }

    suspend fun updateFloatingControls(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.FLOATING_CONTROLS] = enabled }
    }

    suspend fun updateTargetGame(profile: TargetGameProfile) {
        context.studioDataStore.edit { it[Keys.TARGET_GAME] = profile.name }
    }

    suspend fun updateStepDelayMs(delayMs: Long) {
        context.studioDataStore.edit { it[Keys.STEP_DELAY_MS] = delayMs.coerceIn(100L, 3000L) }
    }

    suspend fun updateBatteryThrottle(enabled: Boolean) {
        context.studioDataStore.edit { it[Keys.BATTERY_THROTTLE] = enabled }
    }

    suspend fun updateMaxSessionMoves(maxMoves: Int) {
        context.studioDataStore.edit { it[Keys.MAX_SESSION_MOVES] = maxMoves.coerceIn(25, 2000) }
    }
}
