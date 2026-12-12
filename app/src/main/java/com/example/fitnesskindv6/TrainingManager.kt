package com.example.fitnesskindv6

import android.os.Handler
import android.os.Looper

object TrainingManager {
    var isTrainingRunning = false
    var isPaused = false
    var planId: Long = -1L
    var planName: String = ""
    
    var allExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()
    var currentExerciseIndex = -1
    var setDurationMillis: Long = 60000
    
    var totalStartTime: Long = 0
    var totalPausedTime: Long = 0
    var lastPauseTimestamp: Long = 0
    
    var currentSectionStartTime: Long = 0
    var currentSectionDurationMillis: Long = 0
    var isResting = false

    var planWarmup: Int = 5
    var planCooldown: Int = 5
    var restBasicSeconds: Int = 120
    var restIsoSeconds: Int = 60

    fun reset() {
        isTrainingRunning = false
        isPaused = false
        planId = -1L
        planName = ""
        allExercises.clear()
        currentExerciseIndex = -1
        totalStartTime = 0
        totalPausedTime = 0
        lastPauseTimestamp = 0
        currentSectionStartTime = 0
        isResting = false
    }
    
    fun getElapsedTotalTime(): Long {
        if (totalStartTime == 0L) return 0
        val now = System.currentTimeMillis()
        val total = if (isPaused) lastPauseTimestamp - totalStartTime else now - totalStartTime
        return total - totalPausedTime
    }
}