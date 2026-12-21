package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Wiederholbarer, fehlertoleranter & blockierfreier automatischer Klick- & Screenshot-Durchlauf
 * fuer die komplette Member App (Android).
 *
 * - Nutzt bewusst startActivity + ActivityLifecycleMonitorRegistry statt blockierendem waitForIdleSync(),
 *   damit endlose Animationen (ProgressBar, ValueAnimator, Live-Banner) den Durchlauf niemals aufhalten.
 * - Nutzt ausschliesslich synthetische Testkonten (keine echten Nutzerdaten, keine privaten Chats,
 *   kein echter CrownBot-Verlauf, keine echte Zahlung, keine echte Nachricht, keine echte Loeschung).
 * - Prueft automatisch Systemleisten-/Cutout-Ueberlappungen ueber echte WindowInsetsCompat-Werte.
 */
@RunWith(AndroidJUnit4::class)
class MemberAppWalkthroughTest {

    companion object {
        private const val TAG = "FKWalkthrough"
    }

    private lateinit var device: UiDevice
    private lateinit var appContext: Context
    private lateinit var outDir: File
    private lateinit var logFile: File

    private var seqCounter = 0
    private var buildLabel = "Build-Dev"
    private var commitLabel = "local"
    private var profileTag = "narrow_gesture_font10"
    private var runMode = "full" // "full" | "matrix"
    private var navModeLabel = "Gestensteuerung"
    private var fontScaleLabel = "1.0x"

    @Before
    fun setUp() {
        val inst = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(inst)
        appContext = inst.targetContext

        val args = InstrumentationRegistry.getArguments()
        profileTag = args.getString("profileTag") ?: "narrow_gesture_font10"
        runMode = args.getString("mode") ?: "full"
        buildLabel = args.getString("buildLabel") ?: "Build-${BuildConfig.VERSION_CODE}"
        commitLabel = args.getString("gitCommit") ?: BuildConfig.APP_GIT_COMMIT.ifBlank { "local" }
        navModeLabel = args.getString("navMode") ?: "Gestensteuerung"
        fontScaleLabel = args.getString("fontScale") ?: "1.0x"

        // Standard-Design (FitnessKind Dark Mode) sauber fuer frischen Erststart pruefen
        appContext.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        val baseDir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        outDir = File(baseDir, "walkthrough_screenshots/$profileTag")
        if (outDir.exists()) outDir.deleteRecursively()
        outDir.mkdirs()
        logFile = File(outDir, "walkthrough_log.jsonl")
        Log.i(TAG, "START profile=$profileTag mode=$runMode build=$buildLabel out=${outDir.absolutePath}")
    }

    private fun ensureSyntheticPlaceholderImageUri(): String {
        val file = File(appContext.cacheDir, "fk_test_post_placeholder.png")
        if (!file.exists() || file.length() == 0L) {
            val bmp = android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(android.graphics.Color.parseColor("#16181E"))
            val borderPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.parseColor("#C8102E")
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 10f
            }
            canvas.drawRect(12f, 12f, 308f, 308f, borderPaint)
            val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 26f
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            canvas.drawText("TEST-BILD", 160f, 152f, textPaint)
            textPaint.textSize = 18f
            textPaint.color = android.graphics.Color.parseColor("#B0B5C0")
            canvas.drawText("Synthetischer Platzhalter", 160f, 186f, textPaint)
            file.outputStream().use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 92, out)
            }
            bmp.recycle()
        }
        return android.net.Uri.fromFile(file).toString()
    }

    @After
    fun tearDown() {
        clearSyntheticUser()
        Log.i(TAG, "DONE profile=$profileTag captured=$seqCounter")
    }

    private fun nowBerlin(): String {
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm:ss 'MEZ'", Locale.GERMANY)
        sdf.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        return sdf.format(Date())
    }

    private fun screenSizeLabel(): String {
        val dm = appContext.resources.displayMetrics
        val wDp = (dm.widthPixels / dm.density).toInt()
        val hDp = (dm.heightPixels / dm.density).toInt()
        return "${dm.widthPixels}x${dm.heightPixels}px (${wDp}x${hDp}dp, d=${String.format(Locale.US, "%.2f", dm.density)})"
    }

    private fun sanitizeFileToken(raw: String): String {
        return raw
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
            .replace("Ä", "Ae").replace("Ö", "Oe").replace("Ü", "Ue")
            .replace(Regex("[^A-Za-z0-9_-]+"), "-")
            .trim('-')
            .take(42)
            .ifBlank { "Screen" }
    }

    private fun runOnMainTimed(timeoutMs: Long = 3500L, action: () -> Unit): Boolean {
        val latch = CountDownLatch(1)
        try {
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            handler.post {
                try {
                    action()
                } catch (t: Throwable) {
                    Log.w(TAG, "Main action error: ${t.message}")
                } finally {
                    latch.countDown()
                }
            }
            return latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
            return false
        }
    }

    private fun currentResumedActivity(): Activity? {
        var found: Activity? = null
        runOnMainTimed(2500L) {
            found = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
                .firstOrNull()
        }
        return found
    }

    private fun seedSyntheticUser(
        roleStatus: String,
        displayName: String,
        username: String,
        isMember: Boolean,
        isGuest: Boolean
    ) {
        val db = AppDatabase.getDatabase(appContext)
        runBlocking<Unit> {
            db.userDao().resetCurrentUsers()
            val uid = "test_walkthrough_${roleStatus}"
            val existing = db.userDao().getUserByUid(uid)
            val testUser = User(
                id = existing?.id ?: 0,
                uid = uid,
                save_username = username,
                view_username = displayName,
                bio = "Test-Steckbrief fuer automatisierten UI-Durchlauf (keine echten Daten).",
                profileImageUri = null,
                isVerified = false,
                userLabel = "",
                statusList = "",
                rolesList = "",
                gender = "keine Angabe",
                favoriteStudio = "Test-Studio Koblenz",
                isCurrent = true,
                isStayLoggedIn = true,
                isOnline = true,
                accountStatus = roleStatus,
                isMember = isMember,
                isGuest = isGuest,
                isAdmin = false,
                account_since_date = 1735689600000L,
                referralCode = "TEST-FK-00"
            )
            if (existing != null) db.userDao().updateUser(testUser) else db.userDao().insertUser(testUser)
        }
        appContext.getSharedPreferences("user_data", Context.MODE_PRIVATE).edit()
            .putString("save_username", username)
            .putString("view_username", displayName)
            .putString("uid", "test_walkthrough_${roleStatus}")
            .putString("accountStatus", roleStatus)
            .putBoolean("is_guest", isGuest)
            .putBoolean("is_member", isMember)
            .putString("steckbrief", "Test-Steckbrief fuer automatisierten UI-Durchlauf (keine echten Daten).")
            .remove("simulated_user")
            .apply()
    }

    private fun clearSyntheticUser() {
        try {
            val db = AppDatabase.getDatabase(appContext)
            runBlocking<Unit> { db.userDao().resetCurrentUsers() }
            appContext.getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().clear().apply()
        } catch (_: Throwable) {
        }
    }

    private fun pause(ms: Long = 750L) {
        Thread.sleep(ms)
    }

    /**
     * Prueft echte WindowInsetsCompat-Abstaende gegen sichtbare oberste/unterste Views (non-blocking).
     */
    private fun inspectSystemBarOverlap(activity: Activity?): Pair<String, String> {
        val act = activity ?: currentResumedActivity()
            ?: return "geprueft_extern" to "Screenshot via UiDevice (kein aktiver Activity-Fokus)"
        var result = "ok" to "Keine Ueberlappung durch Statusleiste/Cutout/Navigationsleiste gemessen"
        val finished = runOnMainTimed(3000L) {
            val decor = act.window?.decorView ?: return@runOnMainTimed
            val rootInsets = ViewCompat.getRootWindowInsets(decor)
            val safe = rootInsets?.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val topSafe = safe?.top ?: 0
            val bottomSafe = safe?.bottom ?: 0
            val screenH = decor.height
            val content = act.findViewById<ViewGroup>(android.R.id.content) ?: return@runOnMainTimed

            val issues = mutableListOf<String>()
            fun walk(v: View) {
                if (v.visibility != View.VISIBLE || v.width <= 0 || v.height <= 0) return
                val isInteractiveOrText = v.isClickable || v is TextView || v is EditText
                if (isInteractiveOrText && v !is ViewGroup) {
                    val r = Rect()
                    if (v.getGlobalVisibleRect(r) && r.height() >= 12) {
                        if (topSafe > 0 && r.top < topSafe - 4 && r.bottom > 0) {
                            val label = (v as? TextView)?.text?.toString()?.take(24)
                                ?: v.contentDescription?.toString()?.take(24)
                                ?: v.javaClass.simpleName
                            issues.add("Oben unter Statusleiste (${r.top} < $topSafe): $label")
                        }
                        if (bottomSafe > 0 && screenH > 0 && r.bottom > (screenH - bottomSafe + 4) && r.top < screenH) {
                            val label = (v as? TextView)?.text?.toString()?.take(24)
                                ?: v.contentDescription?.toString()?.take(24)
                                ?: v.javaClass.simpleName
                            issues.add("Unten unter Navigationsleiste (${r.bottom} > ${screenH - bottomSafe}): $label")
                        }
                    }
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(content)
            result = if (issues.isNotEmpty()) {
                "ueberlappung" to issues.take(3).joinToString(" | ")
            } else {
                "ok" to "Top-Inset=${topSafe}px, Bottom-Inset=${bottomSafe}px, 0 Ueberlappungen gemessen"
            }
        }
        if (!finished) {
            return "pruefung_hinweis" to "Insets-Check Timeout (UI-Thread beschaeftigt)"
        }
        return result
    }

    private fun dismissSystemAnrIfPresent() {
        try {
            val anr = device.findObject(By.textContains("isn't responding"))
                ?: device.findObject(By.textContains("reagiert nicht"))
            if (anr != null) {
                val closeBtn = device.findObject(By.text("Close app"))
                    ?: device.findObject(By.text("App schließen"))
                    ?: device.findObject(By.text("Wait"))
                    ?: device.findObject(By.text("Warten"))
                closeBtn?.click()
                pause(450L)
            }
        } catch (_: Throwable) {
        }
    }

    private fun capture(
        folder: String,
        functionName: String,
        screenName: String,
        stateName: String,
        roleName: String,
        clickPath: String,
        activity: Activity? = null,
        status: String = "reached",
        errorMsg: String = ""
    ) {
        dismissSystemAnrIfPresent()
        seqCounter += 1
        val numStr = String.format(Locale.US, "%03d", seqCounter)
        val fileName = "${numStr}_${sanitizeFileToken(functionName)}_${sanitizeFileToken(screenName)}_${sanitizeFileToken(stateName)}_${sanitizeFileToken(roleName)}_${sanitizeFileToken(buildLabel)}.png"
        val subDir = File(outDir, folder)
        subDir.mkdirs()
        val pngFile = File(subDir, fileName)

        var shotOk = false
        try {
            shotOk = device.takeScreenshot(pngFile)
        } catch (_: Throwable) {
            shotOk = false
        }

        val (overlapStatus, overlapDetail) = if (status == "reached") {
            inspectSystemBarOverlap(activity)
        } else {
            "fehler" to errorMsg
        }

        val entry = JSONObject().apply {
            put("seq", seqCounter)
            put("folder", folder)
            put("filename", fileName)
            put("relativePath", "$folder/$fileName")
            put("screenshotSaved", shotOk)
            put("functionName", functionName)
            put("screen", screenName)
            put("clickPath", clickPath)
            put("role", roleName)
            put("state", stateName)
            put("status", status)
            put("error", errorMsg)
            put("build", buildLabel)
            put("commit", commitLabel)
            put("profileTag", profileTag)
            put("device", "${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT})")
            put("screenSize", screenSizeLabel())
            put("navMode", navModeLabel)
            put("fontScale", fontScaleLabel)
            put("timestampBerlin", nowBerlin())
            put("overlapStatus", overlapStatus)
            put("overlapDetail", overlapDetail)
        }
        FileWriter(logFile, true).use { fw ->
            fw.write(entry.toString())
            fw.write("\n")
        }
        Log.i(TAG, "#$numStr [$status|$overlapStatus] $folder/$fileName saved=$shotOk")
    }

    private fun dismissSystemPopupsIfAny() {
        val allowTexts = listOf("While using the app", "Allow", "Beim Nutzen der App", "Zulassen")
        for (txt in allowTexts) {
            val btn = device.findObject(By.text(txt))
            if (btn != null) {
                try {
                    btn.click()
                    pause(300L)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun clickViewById(activity: Activity?, viewId: Int): Boolean {
        val act = activity ?: currentResumedActivity() ?: return false
        var clicked = false
        runOnMainTimed(2500L) {
            val v = act.findViewById<View>(viewId)
            if (v != null && v.visibility == View.VISIBLE) {
                v.performClick()
                clicked = true
            }
        }
        if (clicked) pause(650L)
        return clicked
    }

    private fun clickUiByRes(resName: String): Boolean {
        val obj = device.findObject(By.res(appContext.packageName, resName)) ?: return false
        obj.click()
        pause(650L)
        return true
    }

    private fun clickUiByText(text: String): Boolean {
        val obj = device.findObject(By.textContains(text)) ?: return false
        obj.click()
        pause(650L)
        return true
    }

    private fun clickUiByDesc(desc: String): Boolean {
        val obj = device.findObject(By.descContains(desc)) ?: return false
        obj.click()
        pause(650L)
        return true
    }

    private fun runSafe(
        folder: String,
        functionName: String,
        screenName: String,
        roleName: String,
        clickPath: String,
        block: () -> Unit
    ) {
        try {
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "Step error ($screenName): ${t.message}")
            capture(
                folder = folder,
                functionName = functionName,
                screenName = screenName,
                stateName = "Fehler",
                roleName = roleName,
                clickPath = clickPath,
                activity = null,
                status = "error",
                errorMsg = "${t.javaClass.simpleName}: ${t.message?.take(160)}"
            )
            try {
                device.pressBack()
                pause(350L)
            } catch (_: Throwable) {
            }
        }
    }

    private inline fun <reified T : Activity> launchAndCapture(
        folder: String,
        functionName: String,
        screenName: String,
        stateName: String,
        roleName: String,
        clickPath: String,
        waitMs: Long = 1300L,
        crossinline intentBuilder: (Intent) -> Unit = {},
        crossinline afterLaunch: (Activity?) -> Unit = {}
    ) {
        runSafe(folder, functionName, screenName, roleName, clickPath) {
            val intent = Intent(appContext, T::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                intentBuilder(this)
            }
            appContext.startActivity(intent)
            pause(waitMs)
            dismissSystemPopupsIfAny()
            val act = currentResumedActivity()
            capture(folder, functionName, screenName, stateName, roleName, clickPath, act)
            afterLaunch(act)
        }
    }

    @Test
    fun runCompleteMemberAppWalkthrough() {
        when (runMode) {
            "matrix" -> {
                runMatrixScreensOnly()
                return
            }
            "part2" -> {
                runPart2DetailActivitiesAndRoles()
                return
            }
            "part1" -> {
                runPart1StartAndMainTabs()
                return
            }
            else -> {
                runPart1StartAndMainTabs()
                runPart2DetailActivitiesAndRoles()
            }
        }
    }

    private fun runPart1StartAndMainTabs() {

        // =========================================================================
        // 1. START, ANMELDUNG, REGISTRIERUNG, BEITRETEN, HILFE & RECHTSTEXTE (GAST)
        // =========================================================================
        clearSyntheticUser()

        launchAndCapture<LoginActivity>(
            folder = "00_Start_Anmeldung",
            functionName = "Anmeldung",
            screenName = "Startbildschirm",
            stateName = "Geladen",
            roleName = "Gast",
            clickPath = "App-Start -> Startbildschirm",
            waitMs = 2000L
        ) { act ->
            if (clickViewById(act, R.id.tvHilfe)) {
                capture("13_Hilfe_Rechtstexte", "Hilfe", "Hilfe-und-Rechtliches", "Geoeffnet", "Gast", "Start -> Hilfe & Informationen", act)
                clickUiByRes("headerImprint")
                capture("13_Hilfe_Rechtstexte", "Impressum", "Impressum-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> Impressum", act)
                clickUiByRes("headerPrivacy")
                capture("13_Hilfe_Rechtstexte", "Datenschutz", "Datenschutz-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> Datenschutz", act)
                clickUiByRes("headerAgb")
                capture("13_Hilfe_Rechtstexte", "AGB", "AGB-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> AGB", act)
                device.pressBack()
                pause(450L)
            }
            if (clickViewById(act, R.id.btnMenu)) {
                capture("00_Start_Anmeldung", "Einstellungen", "Start-Menue", "Geoeffnet", "Gast", "Start -> Menue", act)
                if (clickUiByRes("btnMainMenuUpdater")) {
                    pause(900L)
                    capture("09_Einstellungen", "App-Updater", "Updater-Dialog", "Geladen", "Gast", "Start -> Menue -> App-Updater", act)
                    device.pressBack()
                    pause(400L)
                }
                device.pressBack()
                pause(400L)
            }
        }

        launchAndCapture<LoginFormActivity>(
            folder = "00_Start_Anmeldung",
            functionName = "Anmeldung",
            screenName = "Anmeldeformular",
            stateName = "Leer",
            roleName = "Gast",
            clickPath = "Start -> Anmelden"
        ) { act ->
            if (act != null) {
                runOnMainTimed {
                    val edits = mutableListOf<EditText>()
                    fun findEdits(v: View) {
                        if (v is EditText) edits.add(v)
                        else if (v is ViewGroup) for (i in 0 until v.childCount) findEdits(v.getChildAt(i))
                    }
                    findEdits(act.findViewById(android.R.id.content))
                    edits.getOrNull(0)?.setText("test_mitglied_demo")
                    edits.getOrNull(1)?.setText("TestPasswort123!")
                    edits.getOrNull(0)?.requestFocus()
                }
                pause(600L)
                capture("00_Start_Anmeldung", "Anmeldung", "Anmeldeformular", "Ausgefuellt-Ohne-Absenden", "Gast", "Start -> Anmelden -> Testdaten", act)
            }
        }

        launchAndCapture<RegisterActivity>(
            "00_Start_Anmeldung", "Registrierung", "Registrierungsformular", "Leer", "Gast",
            "Start -> Registrieren"
        )

        launchAndCapture<JoinActivity>(
            "00_Start_Anmeldung", "Beitreten", "Mitglied-werden", "Geladen", "Gast",
            "Start -> Mitglied werden"
        )

        launchAndCapture<ContestActivity>(
            "10_Kurse_Challenges", "Challenges", "Gewinnspiel", "Geladen", "Gast",
            "Start -> Gewinnspiel"
        )

        // =========================================================================
        // 2. HAUPT-APP ALS SYNTHETISCHES MITGLIED (4 TABS + MENUES + POPUPS)
        // =========================================================================
        seedSyntheticUser(
            roleStatus = AccountStatus.MEMBER,
            displayName = "Test Mitglied",
            username = "test_mitglied",
            isMember = true,
            isGuest = false
        )

        launchAndCapture<ProfileActivity>(
            folder = "01_Home",
            functionName = "Home",
            screenName = "Home-Uebersicht",
            stateName = "Geladen",
            roleName = "Mitglied",
            clickPath = "Anmeldung -> Tab Home",
            waitMs = 1500L
        ) { act ->
            if (clickUiByRes("ivProfilePicContainer")) {
                capture("12_Profil_BitMe", "Profilbild-und-BitMe", "Anzeige-Dialog", "Geoeffnet", "Mitglied", "Home -> Profilbild", act)
                device.pressBack()
                pause(400L)
            }
            if (clickUiByRes("btnCheckIn")) {
                capture("11_Studios_CheckIn", "Studios", "QR-Check-In-Popup", "Geoeffnet", "Mitglied", "Home -> Check-In", act)
                device.pressBack()
                pause(400L)
            }
            if (clickUiByRes("btnNotifications")) {
                capture("09_Einstellungen", "Benachrichtigungen", "Benachrichtigungen-Liste", "Leer", "Mitglied", "Home -> Benachrichtigungen", act)
                device.pressBack()
                pause(400L)
            }
            if (clickUiByRes("btnSteckbrief")) {
                capture("12_Profil_BitMe", "Profil", "Steckbrief-Bearbeiten", "Geoeffnet", "Mitglied", "Home -> Steckbrief", act)
                device.pressBack()
                pause(400L)
            }
            if (clickViewById(act, R.id.btnProfileUser)) {
                capture("12_Profil_BitMe", "Profil", "Profil-Einstellungen", "Geoeffnet", "Mitglied", "Topbar -> Profil-Symbol", act)
                device.pressBack()
                pause(400L)
            }

            if (clickViewById(act, R.id.btnMenu)) {
                capture("09_Einstellungen", "Einstellungen", "Hauptmenue", "Geoeffnet", "Mitglied", "Topbar -> Menue", act)

                if (clickUiByRes("menu_appearance")) {
                    capture("09_Einstellungen", "Einstellungen", "Erscheinungsbild", "Geoeffnet", "Mitglied", "Menue -> Erscheinungsbild", act)
                    device.pressBack()
                    pause(400L)
                }
                if (clickUiByRes("menu_communication")) {
                    capture("09_Einstellungen", "Benachrichtigungen", "Benachrichtigungen-Einstellungen", "Geoeffnet", "Mitglied", "Menue -> Benachrichtigungen", act)
                    device.pressBack()
                    pause(400L)
                }
                if (clickUiByRes("menu_system_data")) {
                    capture("09_Einstellungen", "Einstellungen", "System-und-Daten", "Geoeffnet", "Mitglied", "Menue -> System & Daten", act)
                    if (clickUiByRes("btnDeleteOwnAccount")) {
                        capture("09_Einstellungen", "Einstellungen", "Konto-Loeschen-Bestaetigung", "Abgebrochen-Sicher", "Mitglied", "Menue -> System & Daten -> Konto loeschen (Abbrechen)", act)
                        clickUiByText("Abbrechen")
                        pause(350L)
                    }
                    device.pressBack()
                    pause(400L)
                }
                if (clickUiByRes("menu_map_settings")) {
                    capture("04_Community-Map", "Community-Map", "Map-Einstellungen", "Geoeffnet", "Mitglied", "Menue -> Community Map (C.Map)", act)
                    device.pressBack()
                    pause(400L)
                }
                device.pressBack()
                pause(450L)
            }

            // Tab 1: Training
            if (clickViewById(act, R.id.navTraining)) {
                capture("02_Training", "Training", "Training-Uebersicht", "Geladen", "Mitglied", "Unten -> Training", act)
            }

            // Tab 2: Community (Kopf, Suche, Wisch-Ansichten Feed <-> Moments <-> Mein Bereich, Plus-Menue mit Iron Soul oben)
            if (clickViewById(act, R.id.navCommunity)) {
                pause(900L)
                capture("03_Community", "Community", "Community-Feed", "Geladen", "Mitglied", "Unten -> Community", act)

                if (clickUiByRes("navExpCreate")) {
                    capture("03_Community", "Community", "Plus-Menue-Iron-Soul-Oben", "Geoeffnet", "Mitglied", "Community -> Plus-Knopf", act)
                    device.pressBack()
                    pause(400L)
                }

                // Echtes horizontales Swipen: Feed -> Moments -> Mein Bereich + Navigations-Sync
                val swipeY = (device.displayHeight * 0.68f).toInt()
                val swipeStartX = (device.displayWidth * 0.84f).toInt()
                val swipeEndX = (device.displayWidth * 0.18f).toInt()
                device.swipe(swipeStartX, swipeY, swipeEndX, swipeY, 18)
                pause(650L)
                capture("03_Community", "Community", "Moments-Ansicht", "Per-Swipe-Geladen", "Mitglied", "Community -> Wisch links -> Moments", act)

                device.swipe(swipeStartX, swipeY, swipeEndX, swipeY, 18)
                pause(750L)
                capture("07_Mein-Bereich", "Mein-Bereich", "Mein-Bereich-Profil", "Per-Swipe-Geladen", "Mitglied", "Community -> Wisch links -> Mein Bereich", act)

                // Zurueck-Swipen Mein Bereich -> Moments -> Feed
                device.swipe(swipeEndX, swipeY, swipeStartX, swipeY, 18)
                pause(500L)
                device.swipe(swipeEndX, swipeY, swipeStartX, swipeY, 18)
                pause(500L)
            }

            // Tab 3: CrownBot (leerer Willkommens-Screen + Einstellungen, KEIN echter Chat-Verlauf!)
            if (clickViewById(act, R.id.navKiCoach)) {
                pause(800L)
                capture("06_CrownBot", "CrownBot", "CrownBot-Start", "Leer", "Mitglied", "Unten -> CrownBot", act)
                if (clickUiByRes("btnKiSettings")) {
                    capture("06_CrownBot", "CrownBot", "CrownBot-Einstellungen", "Geoeffnet", "Mitglied", "CrownBot -> Einstellungen", act)
                    device.pressBack()
                    pause(400L)
                }
            }
        }
    }

    private fun runPart2DetailActivitiesAndRoles() {
        seedSyntheticUser(
            roleStatus = AccountStatus.MEMBER,
            displayName = "Test Mitglied",
            username = "test_mitglied",
            isMember = true,
            isGuest = false
        )

        // =========================================================================
        // 3. IRON SOUL (FEHLERZUSTAND + EHRLICHE WISCHBARE LEER-KARTE + FILTER + MATCHES)
        // =========================================================================
        launchAndCapture<IronSoulActivity>(
            "05_Iron-Soul", "Iron-Soul", "Iron-Soul-Ohne-Auth-Fehler", "Fehler-Sichtbar", "Mitglied",
            "Community -> Plus -> Iron Soul (ohne Live-Token)",
            waitMs = 1500L
        )

        launchAndCapture<IronSoulActivity>(
            folder = "05_Iron-Soul",
            functionName = "Iron-Soul",
            screenName = "Iron-Soul-Leer-Karte",
            stateName = "Leerzustand-Wischbar",
            roleName = "Mitglied",
            clickPath = "Community -> Plus -> Iron Soul",
            waitMs = 1200L,
            intentBuilder = { it.putExtra(IronSoulActivity.EXTRA_TEST_PREVIEW_EMPTY, true) }
        ) { act ->
            if (clickUiByDesc("Filter")) {
                capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Filter-Superlike", "Geoeffnet", "Mitglied", "Iron Soul -> Filter-Symbol", act)
                clickUiByDesc("Filter")
            }
            clickUiByDesc("Passt (Rechts")
            clickUiByDesc("Superlike")
            clickUiByDesc("Passt nicht")
            capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Nach-3-Swipes", "Leerzustand-Wischbar", "Mitglied", "Iron Soul -> Herz, Stern, X", act)

            if (clickUiByText("Matches (0)")) {
                capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Matches", "Leer", "Mitglied", "Iron Soul -> Matches", act)
            }
            if (clickUiByDesc("Einstellungen")) {
                capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Einstellungen", "Geoeffnet", "Mitglied", "Iron Soul -> Einstellungen", act)
                device.pressBack()
                pause(300L)
            }
        }

        // =========================================================================
        // 4. ALLE DETAIL-ACTIVITIES (TRAINING, KURSE, COMMUNITY MAP, CHAT, STUDIOS, BITME)
        // =========================================================================
        launchAndCapture<TrainingsplaeneActivity>("02_Training", "Trainingsplaene", "Trainingsplaene-Liste", "Geladen", "Mitglied", "Training -> Trainingsplaene")
        launchAndCapture<SearchTrainingPlansActivity>("02_Training", "Trainingsplaene", "Trainingsplaene-Suche", "Geladen", "Mitglied", "Training -> Trainingsplaene -> Suchen")
        launchAndCapture<CreateTrainingPlanActivity>("02_Training", "Trainingsplaene", "Trainingsplan-Erstellen", "Leer", "Mitglied", "Training -> Trainingsplaene -> Erstellen")
        launchAndCapture<TrainingPlanAssistantActivity>("02_Training", "Trainingsplaene", "Trainingsplan-Assistent", "Geladen", "Mitglied", "Training -> Trainingsplaene -> Assistent")
        launchAndCapture<WettkampfActivity>("10_Kurse_Challenges", "Kurse", "Kurse-und-Challenges", "Geladen", "Mitglied", "Training -> Kurse & Challenges")
        launchAndCapture<WettkampfSearchActivity>("10_Kurse_Challenges", "Challenges", "Challenges-Suche", "Geladen", "Mitglied", "Training -> Kurse & Challenges -> Suche")
        launchAndCapture<WorkoutHistoryActivity>("02_Training", "Training", "Workout-Historie", "Leer", "Mitglied", "Training -> Historie")
        launchAndCapture<TrainingCalendarActivity>("02_Training", "Training", "Trainingskalender", "Geladen", "Mitglied", "Training -> Historie -> Kalender")
        launchAndCapture<VitalwerteActivity>("02_Training", "Training", "Vitalwerte", "Geladen", "Mitglied", "Training -> Vitalwerte")
        launchAndCapture<CommunityMapActivity>("04_Community-Map", "Community-Map", "Community-Map-Ansicht", "Geladen", "Mitglied", "Community -> Community Map (C.Map)", waitMs = 1500L)
        launchAndCapture<ExperiencePostComposeActivity>(
            "03_Community", "Community", "Beitrag-Erstellen", "Geladen-Testbild", "Mitglied",
            "Community -> Plus -> Beitrag / Moment erstellen",
            intentBuilder = {
                it.putExtra("MEDIA_URI", ensureSyntheticPlaceholderImageUri())
                it.putExtra("MEDIA_MIME", "image/png")
                it.putExtra("EXPERIENCE_MEDIA_KIND", "image")
                it.putExtra("AUTHOR_UID", "test_member_uid")
                it.putExtra("AUTHOR_NAME", "Test Mitglied")
                it.putExtra("DEFAULT_STUDIO", "Test-Studio")
            }
        )
        launchAndCapture<MessagesActivity>("08_Nachrichten", "Nachrichten", "Nachrichten-und-Freunde", "Geladen", "Mitglied", "Community -> Nachrichten")
        launchAndCapture<DirectChatActivity>(
            "08_Nachrichten", "Nachrichten", "Direkt-Chat-Test", "Leer-Mit-Tastatur", "Mitglied",
            "Nachrichten -> Test-Chat (keine echten Nachrichten)",
            intentBuilder = {
                it.putExtra("TARGET_USER", UserProfile(uid = "test_partner_walkthrough", view_username = "Test Partner", save_username = "test_partner"))
            }
        ) { act ->
            if (act != null) {
                runOnMainTimed {
                    val edits = mutableListOf<EditText>()
                    fun findEdits(v: View) {
                        if (v is EditText) edits.add(v)
                        else if (v is ViewGroup) for (i in 0 until v.childCount) findEdits(v.getChildAt(i))
                    }
                    findEdits(act.findViewById(android.R.id.content))
                    edits.firstOrNull()?.apply {
                        setText("Test-Nachricht (nicht gesendet)")
                        requestFocus()
                    }
                }
                pause(600L)
                capture("08_Nachrichten", "Nachrichten", "Direkt-Chat-Eingabe", "Ausgefuellt-Nicht-Gesendet", "Mitglied", "Nachrichten -> Direkt-Chat -> Eingabe", act)
            }
        }
        launchAndCapture<GroupChatActivity>(
            "08_Nachrichten", "Gruppen", "Gruppen-Chat-Test", "Leer", "Mitglied",
            "Nachrichten -> Gruppen -> Test-Gruppe",
            intentBuilder = {
                it.putExtra("GROUP_ID", "test_group_walkthrough")
                it.putExtra("GROUP_NAME", "Test-Trainingsgruppe")
            }
        )
        launchAndCapture<OtherUserProfileActivity>(
            "07_Mein-Bereich", "Profil", "Fremdprofil-Test", "Geladen", "Mitglied",
            "Community -> Suche -> Test-Profil",
            intentBuilder = {
                it.putExtra("target_uid", "test_partner_walkthrough")
                it.putExtra("target_name", "Test Partner")
            }
        )
        launchAndCapture<StudiosActivity>("11_Studios_CheckIn", "Studios", "Studios-Liste", "Geladen", "Mitglied", "Home -> Studios")
        launchAndCapture<StudioMapActivity>("11_Studios_CheckIn", "Studios", "Studio-Karte", "Geladen", "Mitglied", "Studios -> Karte")
        launchAndCapture<CheckInHistoryActivity>("11_Studios_CheckIn", "Studios", "Check-In-Verlauf", "Leer", "Mitglied", "Home -> Check-In -> Verlauf")
        launchAndCapture<OwnMembershipDetailsActivity>("12_Profil_BitMe", "Profil", "Mitgliedschaft-Details", "Geladen", "Mitglied", "Profil -> Mitgliedschaft")
        launchAndCapture<BitMeEditorActivity>("12_Profil_BitMe", "Profilbild-und-BitMe", "BitMe-Editor", "Geladen", "Mitglied", "Home -> Profilbild -> BitMe bearbeiten")
        launchAndCapture<VoucherActivity>("09_Einstellungen", "Einstellungen", "Mein-Gutschein", "Leer", "Mitglied", "Menue -> Mein Gutschein")

        // =========================================================================
        // 5. ROLLEN-DURCHLAUF (GAST, INTERESSENT, EHEMALIGES MITGLIED)
        // =========================================================================
        seedSyntheticUser(AccountStatus.GUEST, "Test Gast", "test_gast", isMember = false, isGuest = true)
        launchAndCapture<ProfileActivity>("14_Rollen_Zustaende", "Home", "Home-Rolle-Gast", "Geladen", "Gast", "Als Gast fortfahren -> Home") { act ->
            if (clickViewById(act, R.id.navTraining)) {
                capture("14_Rollen_Zustaende", "Training", "Training-Gast-Sperre", "Gesperrt", "Gast", "Gast -> Training", act)
            }
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Gast-Sperre", "Gesperrt", "Gast", "Gast -> Community", act)
            }
        }

        seedSyntheticUser(AccountStatus.PROSPECT, "Test Interessent", "test_interessent", isMember = false, isGuest = false)
        launchAndCapture<ProfileActivity>("14_Rollen_Zustaende", "Home", "Home-Rolle-Interessent", "Geladen", "Interessent", "Interessent -> Home") { act ->
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Rolle-Interessent", "Geladen", "Interessent", "Interessent -> Community", act)
            }
        }

        seedSyntheticUser(AccountStatus.FORMER_MEMBER, "Test Ehemalig", "test_ehemalig", isMember = false, isGuest = false)
        launchAndCapture<ProfileActivity>("14_Rollen_Zustaende", "Home", "Home-Rolle-Ehemalig", "Geladen", "Ehemaliges-Mitglied", "Ehemaliges Mitglied -> Home") { act ->
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Rolle-Ehemalig", "Geladen", "Ehemaliges-Mitglied", "Ehemaliges Mitglied -> Community", act)
            }
        }
    }

    private fun runMatrixScreensOnly() {
        val folder = "15_Systemleisten_Groessen"
        clearSyntheticUser()
        launchAndCapture<LoginActivity>(
            folder, "Anmeldung", "Startbildschirm-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Gast",
            "Matrix ($profileTag) -> Start"
        )

        seedSyntheticUser(AccountStatus.MEMBER, "Test Mitglied", "test_mitglied", isMember = true, isGuest = false)
        launchAndCapture<ProfileActivity>(
            folder, "Home", "Home-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied",
            "Matrix ($profileTag) -> Home"
        ) { act ->
            if (clickViewById(act, R.id.navCommunity)) {
                pause(700L)
                capture(folder, "Community", "Community-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied", "Matrix ($profileTag) -> Community", act)
                if (clickUiByRes("navExpCreate")) {
                    capture(folder, "Community", "Plus-Menue-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied", "Matrix ($profileTag) -> Community Plus-Menue", act)
                    device.pressBack()
                    pause(400L)
                }
            }
            if (clickViewById(act, R.id.navKiCoach)) {
                pause(600L)
                capture(folder, "CrownBot", "CrownBot-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied", "Matrix ($profileTag) -> CrownBot", act)
            }
        }

        launchAndCapture<IronSoulActivity>(
            folder, "Iron-Soul", "Iron-Soul-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied",
            "Matrix ($profileTag) -> Iron Soul",
            intentBuilder = { it.putExtra(IronSoulActivity.EXTRA_TEST_PREVIEW_EMPTY, true) }
        )

        launchAndCapture<DirectChatActivity>(
            folder, "Nachrichten", "Direkt-Chat-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied",
            "Matrix ($profileTag) -> Direkt-Chat",
            intentBuilder = {
                it.putExtra("TARGET_USER", UserProfile(uid = "test_partner_walkthrough", view_username = "Test Partner", save_username = "test_partner"))
            }
        )
    }
}
