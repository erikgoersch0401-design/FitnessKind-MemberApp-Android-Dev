package com.example.fitnesskindv6

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

class StatusWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val username = inputData.getString("username") ?: return Result.failure()
        
        try {
            Firebase.firestore.collection("users").document(username)
                .update("isOnline", false)
            return Result.success()
        } catch (e: Exception) {
            return Result.retry()
        }
    }
}
