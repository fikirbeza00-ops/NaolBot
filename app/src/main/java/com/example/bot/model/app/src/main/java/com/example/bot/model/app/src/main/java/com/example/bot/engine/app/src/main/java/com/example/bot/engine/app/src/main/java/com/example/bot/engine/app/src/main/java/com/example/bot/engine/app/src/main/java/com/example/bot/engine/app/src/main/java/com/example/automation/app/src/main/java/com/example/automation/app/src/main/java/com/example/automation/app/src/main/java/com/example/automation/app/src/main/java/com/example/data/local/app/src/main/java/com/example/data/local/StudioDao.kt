package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StudioDao {
    @Query("SELECT * FROM bot_projects ORDER BY isActive DESC, updatedAt DESC")
    fun observeBots(): Flow<List<BotProjectEntity>>

    @Query("SELECT * FROM bot_projects")
    suspend fun getAllBotsOnce(): List<BotProjectEntity>

    @Query("SELECT * FROM bot_projects WHERE id = :id LIMIT 1")
    suspend fun getBotById(id: Long): BotProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBot(bot: BotProjectEntity): Long

    @Update
    suspend fun updateBot(bot: BotProjectEntity)

    @Query("UPDATE bot_projects SET isActive = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setActiveBot(id: Long)

    @Query("UPDATE bot_projects SET isActive = 0")
    suspend fun deactivateAllBots()

    @Query("DELETE FROM bot_projects WHERE id = :id")
    suspend fun deleteBotById(id: Long)

    @Query("SELECT * FROM bot_versions WHERE botId = :botId ORDER BY createdAt DESC")
    fun observeVersionsForBot(botId: Long): Flow<List<BotVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVersion(version: BotVersionEntity): Long

    @Query("SELECT * FROM backtest_runs ORDER BY createdAt DESC LIMIT 100")
    fun observeBacktestRuns(): Flow<List<BacktestRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBacktestRun(run: BacktestRunEntity): Long

    @Query("DELETE FROM backtest_runs")
    suspend fun clearBacktestRuns()

    @Query("SELECT * FROM studio_logs ORDER BY timestamp DESC, id DESC LIMIT 400")
    fun observeLogs(): Flow<List<StudioLogEntity>>

    @Query("SELECT * FROM studio_logs ORDER BY timestamp ASC, id ASC")
    suspend fun getAllLogsOnce(): List<StudioLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: StudioLogEntity): Long

    @Query("DELETE FROM studio_logs")
    suspend fun clearLogs()
}
