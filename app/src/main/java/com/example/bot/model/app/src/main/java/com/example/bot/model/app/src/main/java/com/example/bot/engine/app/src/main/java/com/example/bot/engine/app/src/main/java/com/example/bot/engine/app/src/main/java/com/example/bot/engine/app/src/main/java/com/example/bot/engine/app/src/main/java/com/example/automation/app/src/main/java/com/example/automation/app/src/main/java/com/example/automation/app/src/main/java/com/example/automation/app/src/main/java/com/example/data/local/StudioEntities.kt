package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bot_projects")
data class BotProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String,
    val version: String,
    val language: String,
    val sourceCode: String,
    val strategyJson: String,
    val isActive: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val totalTests: Int = 0,
    val lastBacktestScore: Int = 0,
    val lastSuccessRate: Double = 0.0
)

@Entity(tableName = "bot_versions")
data class BotVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val botId: Long,
    val version: String,
    val sourceCode: String,
    val notes: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "backtest_runs")
data class BacktestRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val botId: Long,
    val botName: String,
    val botVersion: String,
    val scenarioName: String,
    val totalScenarios: Int,
    val completedScenarios: Int,
    val failedScenarios: Int,
    val totalMoves: Int,
    val validMoves: Int,
    val invalidMoves: Int,
    val validMovePct: Double,
    val avgMoves: Double,
    val avgProcessingMs: Double,
    val scoreAchieved: Int,
    val scoreImprovement: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "studio_logs")
data class StudioLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val level: String,
    val category: String,
    val message: String,
    val details: String = ""
)
