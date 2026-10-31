package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MigrationActivity : AppCompatActivity() {

    private lateinit var btnStartMigration: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var tvStatus: TextView
    private val db = Firebase.firestore

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_migration)

        btnStartMigration = findViewById(R.id.btnStartMigration)
        progressBar = findViewById(R.id.progressBarMigration)
        tvStatus = findViewById(R.id.tvMigrationStatus)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }

        btnStartMigration.setOnClickListener {
            startUidMigration()
        }
    }

    private fun startUidMigration() {
        btnStartMigration.isEnabled = false
        progressBar.visibility = android.view.View.VISIBLE
        tvStatus.text = "Suche Benutzer ohne UID..."

        lifecycleScope.launch {
            try {
                // 1. Alle Benutzer laden
                val usersSnap = db.collection("users").get().await()
                val usersToMigrate = usersSnap.documents.filter { 
                    val uid = it.getString("uid")
                    uid == null || uid.isEmpty() || !uid.all { char -> char.isDigit() }
                }

                if (usersToMigrate.isEmpty()) {
                    tvStatus.text = "Alle Benutzer haben bereits eine gültige sequenzielle UID."
                    btnStartMigration.isEnabled = true
                    progressBar.visibility = android.view.View.GONE
                    return@launch
                }

                tvStatus.text = "Migriere ${usersToMigrate.size} Benutzer..."
                
                var migratedCount = 0
                for (doc in usersToMigrate) {
                    val oldId = doc.id
                    val nextUid = getNextSequentialUid()
                    
                    val data = doc.data?.toMutableMap() ?: mutableMapOf()
                    data["uid"] = nextUid
                    
                    // Neues Dokument mit UID als ID erstellen
                    db.collection("users").document(nextUid).set(data).await()
                    
                    // Altes Dokument löschen, wenn die ID nicht bereits die UID war
                    if (oldId != nextUid) {
                        db.collection("users").document(oldId).delete().await()
                    }
                    
                    migratedCount++
                    tvStatus.text = "Migriert: $migratedCount / ${usersToMigrate.size}"
                }

                tvStatus.text = "Migration abgeschlossen! $migratedCount Benutzer aktualisiert."
                Toast.makeText(this@MigrationActivity, "Migration erfolgreich!", Toast.LENGTH_SHORT).show()

            } catch (e: Exception) {
                tvStatus.text = "Fehler: ${e.message}"
                btnStartMigration.isEnabled = true
            } finally {
                progressBar.visibility = android.view.View.GONE
            }
        }
    }

    private suspend fun getNextSequentialUid(): String {
        val counterRef = db.collection("metadata").document("user_counter")
        return db.runTransaction { transaction ->
            val snapshot = transaction.get(counterRef)
            val currentMax = snapshot.getLong("currentMax") ?: 0L
            val next = currentMax + 1
            
            transaction.set(counterRef, mapOf("currentMax" to next), com.google.firebase.firestore.SetOptions.merge())
            
            val registryRef = db.collection("uid_registry").document(next.toString())
            transaction.set(registryRef, mapOf(
                "assignedAt" to FieldValue.serverTimestamp(),
                "status" to "migrated"
            ))

            next.toString()
        }.await()
    }
}
