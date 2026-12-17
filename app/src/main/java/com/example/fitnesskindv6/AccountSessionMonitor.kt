package com.example.fitnesskindv6

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.work.WorkManager
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * App-weiter Echtzeit-Monitor für den aktuell eingeloggten Cloud-Nutzer.
 * Erkennt live (per Snapshot-Listener + Server-Check), wenn der Nutzer im WebTool
 * oder auf einem anderen Gerät gelöscht oder gesperrt wurde, und loggt ihn sofort aus.
 */
object AccountSessionMonitor : Application.ActivityLifecycleCallbacks {

    const val EXTRA_FORCED_LOGOUT_REASON = "FORCED_LOGOUT_REASON"
    private const val TAG = "AccountSessionMonitor"
    private const val SERVER_CHECK_THROTTLE_MS = 3000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isLoggingOut = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var activeListener: ListenerRegistration? = null

    @Volatile
    private var monitoredUid: String? = null

    @Volatile
    private var monitoredDocId: String? = null

    @Volatile
    private var lastServerCheckMs: Long = 0L

    fun init(app: Application) {
        if (appContext == null) {
            appContext = app.applicationContext
            app.registerActivityLifecycleCallbacks(this)
        }
        startMonitoring(app.applicationContext)
    }

    fun startMonitoring(context: Context) {
        ensureMonitoringAndVerify(context, forceServerCheck = true)
    }

    fun stopMonitoring() {
        try {
            activeListener?.remove()
        } catch (_: Exception) {
        }
        activeListener = null
        monitoredUid = null
        monitoredDocId = null
        CloudNotificationManager.stopListening()
    }

    fun ensureMonitoringAndVerify(context: Context, forceServerCheck: Boolean = false) {
        val ctx = context.applicationContext ?: appContext ?: return
        appContext = ctx
        if (isLoggingOut.get()) return

        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            val currentUser = db.userDao().getCurrentUser()
            val sharedUid = ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE).getString("uid", null)
            val effectiveUid = when {
                currentUser != null && !currentUser.isGuestAccount && currentUser.uid.isNotBlank() -> currentUser.uid
                currentUser == null && !sharedUid.isNullOrBlank() && !sharedUid.startsWith("T-Uid") -> sharedUid
                else -> null
            }

            if (effectiveUid.isNullOrBlank()) {
                stopMonitoring()
                return@launch
            }

            val now = System.currentTimeMillis()
            val needServerCheck = forceServerCheck ||
                monitoredUid != effectiveUid ||
                activeListener == null ||
                (now - lastServerCheckMs >= SERVER_CHECK_THROTTLE_MS)

            if (!needServerCheck) return@launch
            lastServerCheckMs = now

            val resolvedDoc = resolveUserSnapshotOnServer(effectiveUid)
            when (resolvedDoc.state) {
                ResolveState.MISSING -> {
                    forceLogoutDeletedUser(ctx, "deleted", effectiveUid)
                }
                ResolveState.FOUND -> {
                    val snap = resolvedDoc.snapshot ?: return@launch
                    if (snap.getBoolean("isBlocked") == true) {
                        forceLogoutDeletedUser(ctx, "blocked", effectiveUid)
                        return@launch
                    }
                    syncSnapshotToLocalDb(ctx, db, effectiveUid, snap)
                    attachRealtimeListener(ctx, effectiveUid, snap.id)
                }
                ResolveState.OFFLINE_OR_ERROR -> {
                    // Offline-Fallback: nicht fälschlich ausloggen, Listener trotzdem anhängen falls noch keiner aktiv ist
                    val fallbackDocId = monitoredDocId ?: effectiveUid
                    attachRealtimeListener(ctx, effectiveUid, fallbackDocId)
                }
            }
        }
    }

    private enum class ResolveState { FOUND, MISSING, OFFLINE_OR_ERROR }
    private data class ResolveResult(val state: ResolveState, val snapshot: DocumentSnapshot? = null)

    private suspend fun resolveUserSnapshotOnServer(uid: String): ResolveResult {
        val firestore = Firebase.firestore
        return try {
            val direct = firestore.collection("users").document(uid).get(Source.SERVER).await()
            if (direct.exists()) {
                return ResolveResult(ResolveState.FOUND, direct)
            }
            val q = firestore.collection("users").whereEqualTo("uid", uid).limit(1).get(Source.SERVER).await()
            if (!q.isEmpty) {
                ResolveResult(ResolveState.FOUND, q.documents[0])
            } else {
                ResolveResult(ResolveState.MISSING, null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Server check skipped/offline for $uid: ${e.message}")
            ResolveResult(ResolveState.OFFLINE_OR_ERROR, null)
        }
    }

    private fun attachRealtimeListener(ctx: Context, uid: String, docId: String) {
        if (monitoredUid == uid && monitoredDocId == docId && activeListener != null) return
        stopMonitoring()
        monitoredUid = uid
        monitoredDocId = docId
        CloudNotificationManager.startListening(ctx, uid, docId)

        activeListener = Firebase.firestore.collection("users")
            .document(docId)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener

                if (!snapshot.exists()) {
                    scope.launch {
                        val serverCheck = resolveUserSnapshotOnServer(uid)
                        if (serverCheck.state == ResolveState.MISSING) {
                            forceLogoutDeletedUser(ctx, "deleted", uid)
                        } else if (serverCheck.state == ResolveState.FOUND && serverCheck.snapshot != null) {
                            val newId = serverCheck.snapshot.id
                            if (newId != docId) {
                                attachRealtimeListener(ctx, uid, newId)
                            }
                        }
                    }
                    return@addSnapshotListener
                }

                if (snapshot.getBoolean("isBlocked") == true) {
                    forceLogoutDeletedUser(ctx, "blocked", uid)
                    return@addSnapshotListener
                }

                scope.launch {
                    val db = AppDatabase.getDatabase(ctx)
                    syncSnapshotToLocalDb(ctx, db, uid, snapshot)
                }
            }
    }

    private suspend fun syncSnapshotToLocalDb(
        ctx: Context,
        db: AppDatabase,
        uid: String,
        snapshot: DocumentSnapshot
    ) {
        val remoteProfile = snapshot.toObject(UserProfile::class.java) ?: return
        val cloudStatus = AccountStatus.fromFirestoreDocument(snapshot)
        val localUser = db.userDao().getCurrentUser() ?: return
        if (localUser.uid != uid || localUser.isGuestAccount) return

        val derivedIsMember = cloudStatus == AccountStatus.MEMBER
        val derivedIsGuest = cloudStatus == AccountStatus.GUEST
        val derivedIsAdmin = if (snapshot.contains("rolesList") || snapshot.contains("isAdmin")) {
            remoteProfile.rolesList.contains("admin") ||
                remoteProfile.isAdmin ||
                remoteProfile.save_username.lowercase() == "admin"
        } else {
            localUser.isAdmin
        }

        val updatedUser = localUser.copy(
            save_username = remoteProfile.save_username.ifBlank { localUser.save_username },
            view_username = remoteProfile.view_username.ifBlank { localUser.view_username },
            profileImageUri = remoteProfile.profilePicUrl.ifBlank { localUser.profileImageUri },
            accountStatus = cloudStatus,
            isMember = derivedIsMember,
            isGuest = derivedIsGuest,
            isAdmin = derivedIsAdmin,
            userLabel = remoteProfile.userLabel,
            isVerified = remoteProfile.isVerified,
            gender = remoteProfile.gender.ifBlank { localUser.gender },
            favoriteStudio = remoteProfile.favoriteStudio,
            account_since_date = if (remoteProfile.account_since_date > 0L) {
                remoteProfile.account_since_date
            } else {
                localUser.account_since_date
            }
        )

        if (updatedUser != localUser) {
            db.userDao().updateUser(updatedUser)
            ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                putString("save_username", updatedUser.save_username)
                putString("view_username", updatedUser.view_username)
                putString("display_name", updatedUser.view_username)
                putString("profile_image_uri", updatedUser.profileImageUri)
                apply()
            }
        }
    }

    fun forceLogoutDeletedUser(context: Context, reason: String = "deleted", targetUid: String? = null) {
        if (!isLoggingOut.compareAndSet(false, true)) return
        val ctx = context.applicationContext ?: appContext ?: run {
            isLoggingOut.set(false)
            return
        }
        stopMonitoring()
        try {
            WorkManager.getInstance(ctx).cancelAllWorkByTag("offline_worker")
        } catch (_: Exception) {
        }

        scope.launch {
            try {
                val db = AppDatabase.getDatabase(ctx)
                val current = db.userDao().getCurrentUser()
                if (current != null && (targetUid.isNullOrBlank() || current.uid == targetUid)) {
                    db.userDao().deleteUser(current)
                }
                if (!targetUid.isNullOrBlank()) {
                    db.userDao().getUserByUid(targetUid)?.let { db.userDao().deleteUser(it) }
                }
                db.userDao().resetCurrentUsers()
                PrefsHelper.logout(ctx)

                withContext(Dispatchers.Main) {
                    val msg = if (reason == "blocked") {
                        "Dein Konto wurde gesperrt. Du wurdest ausgeloggt."
                    } else {
                        "Dein Konto ist nicht mehr in der Datenbank. Du wurdest ausgeloggt."
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

                    val intent = Intent(ctx, LoginActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        putExtra(EXTRA_FORCED_LOGOUT_REASON, reason)
                    }
                    val curAct = currentActivityRef?.get()
                    ctx.startActivity(intent)
                    if (curAct != null && !curAct.isFinishing && curAct !is LoginActivity) {
                        curAct.finish()
                    }
                }
            } finally {
                mainHandler.postDelayed({ isLoggingOut.set(false) }, 1200L)
            }
        }
    }

    override fun onActivityResumed(activity: Activity) {
        currentActivityRef = WeakReference(activity)
        when (activity) {
            is MainActivity,
            is LoginActivity,
            is LoginFormActivity,
            is RegisterActivity,
            is JoinActivity -> return
        }
        ensureMonitoringAndVerify(activity, forceServerCheck = false)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }
}
