package com.example.fitnesskindv6

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

object FirestoreSyncHelper {

    private const val TAG = "FirestoreSyncHelper"
    
    private fun getDb(): FirebaseFirestore = FirebaseFirestore.getInstance()

    suspend fun syncMuscles(muscles: List<MuscleEntity>, studioName: String? = null) {
        try {
            val firestore = getDb()
            val batch = firestore.batch()
            
            // Wenn studioName vorhanden, speichern wir unter studios/{studioName}/muscles
            // Sonst im globalen "muscles" collection
            val collection = if (studioName != null) {
                firestore.collection("studios").document(studioName).collection("muscles")
            } else {
                firestore.collection("muscles")
            }

            muscles.forEach { muscle ->
                val docRef = collection.document(muscle.name.replace("/", "_"))
                val data = hashMapOf(
                    "id" to muscle.id,
                    "name" to muscle.name,
                    "category" to muscle.category,
                    "exercises" to muscle.exercises.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    "exerciseConfigsJson" to muscle.exerciseConfigsJson,
                    "studioName" to studioName,
                    "lastUpdated" to com.google.firebase.Timestamp.now()
                )
                batch.set(docRef, data)
            }

            batch.commit().await()
            Log.d(TAG, "Successfully synced ${muscles.size} muscles to Firestore ${if (studioName != null) "for $studioName" else "globally"}")
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing muscles: ${e.message}")
            throw e
        }
    }

    suspend fun fetchMusclesForStudio(studioName: String): List<MuscleEntity> {
        return try {
            val firestore = getDb()
            val snapshot = firestore.collection("studios").document(studioName).collection("muscles").get().await()
            snapshot.documents.map { doc ->
                MuscleEntity(
                    name = doc.getString("name") ?: "",
                    category = doc.getString("category") ?: "Studio",
                    exercises = (doc.get("exercises") as? List<*>)?.joinToString(", ") ?: "",
                    exerciseConfigsJson = doc.getString("exerciseConfigsJson"),
                    studioName = studioName
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching muscles for $studioName: ${e.message}")
            emptyList()
        }
    }

    suspend fun syncGlobalSettings(config: Map<String, Any>) {
        try {
            getDb().collection("admin_config").document("global_dashboard")
                .set(config)
                .await()
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing global settings: ${e.message}")
        }
    }

    suspend fun syncTrainingPlans(plans: List<TrainingPlanEntity>) {
        try {
            val firestore = getDb()
            val batch = firestore.batch()
            val collection = firestore.collection("training_plans")

            plans.forEach { plan ->
                val docRef = collection.document(plan.id.toString())
                val data = hashMapOf(
                    "id" to plan.id,
                    "name" to plan.name,
                    "category" to plan.category,
                    "description" to plan.description,
                    "exercisesJson" to plan.exercisesJson,
                    "creatorName" to plan.creatorName,
                    "lastUpdated" to com.google.firebase.Timestamp.now()
                )
                batch.set(docRef, data)
            }

            batch.commit().await()
            Log.d(TAG, "Successfully synced ${plans.size} training plans to Firestore")
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing training plans: ${e.message}")
        }
    }

    suspend fun syncContestEntry(entry: ContestEntry) {
        try {
            val firestore = getDb()
            val docId = if (entry.identifier.startsWith("guest_")) {
                "guest_${entry.identifier}_${entry.timestamp}"
            } else {
                "member_${entry.identifier}_${entry.timestamp}"
            }
            
            val data = hashMapOf(
                "name" to entry.name,
                "email" to entry.email,
                "phone" to entry.phone,
                "luckyNumber" to entry.luckyNumber,
                "winningNumber" to entry.winningNumber,
                "prizeName" to entry.prizeName,
                "identifier" to entry.identifier,
                "prizeCategory" to entry.prizeCategory,
                "timestamp" to entry.timestamp,
                "isWinner" to entry.isWinner,
                "whatsappConsent" to entry.whatsappConsent,
                "smsConsent" to entry.smsConsent,
                "isV2" to entry.isV2,
                "syncedAt" to com.google.firebase.Timestamp.now()
            )

            firestore.collection("contest_entries").document(docId).set(data).await()
            Log.d(TAG, "Successfully synced contest entry for ${entry.name} to Firestore")
        } catch (e: Exception) {
            Log.e(TAG, "Error syncing contest entry: ${e.message}")
        }
    }
}
