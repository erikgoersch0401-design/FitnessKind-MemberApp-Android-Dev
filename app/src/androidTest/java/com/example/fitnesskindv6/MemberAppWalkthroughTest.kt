package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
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

/**
 * Wiederholbarer, fehlertoleranter automatischer Klick- & Screenshot-Durchlauf
 * fuer die komplette Member App (Android).
 *
 * - Nutzt ausschliesslich synthetische Testkonten (keine echten Nutzerdaten, keine privaten Chats,
 *   kein echter CrownBot-Verlauf, keine echte Zahlung, keine echte Nachricht, keine echte Loeschung).
 * - Bricht bei einem einzelnen Fehler NICHT ab: protokolliert Fehler, erstellt Fehler-Screenshot,
 *   kehrt sicher zurueck und laeuft weiter.
 * - Prueft automatisch Systemleisten-/Cutout-Ueberlappungen ueber echte WindowInsetsCompat-Werte.
 * - Startbar lokal oder per GitHub Actions (scripts/run-member-app-screenshots.sh).
 */
@RunWith(AndroidJUnit4::class)
class MemberAppWalkthroughTest {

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

        val baseDir = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        outDir = File(baseDir, "walkthrough_screenshots/$profileTag")
        if (outDir.exists()) outDir.deleteRecursively()
        outDir.mkdirs()
        logFile = File(outDir, "walkthrough_log.jsonl")
    }

    @After
    fun tearDown() {
        clearSyntheticUser()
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

    private fun seedSyntheticUser(
        roleStatus: String,
        displayName: String,
        username: String,
        isMember: Boolean,
        isGuest: Boolean
    ) {
        val db = AppDatabase.getDatabase(appContext)
        runBlocking {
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
            if (existing != null) {
                db.userDao().updateUser(testUser)
            } else {
                db.userDao().insertUser(testUser)
            }
        }
        val prefs = appContext.getSharedPreferences("user_data", Context.MODE_PRIVATE)
        prefs.edit()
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

    private fun settle(ms: Long = 900L) {
        device.waitForIdle(1500L)
        Thread.sleep(ms)
    }

    /**
     * Prueft automatisch echte WindowInsetsCompat-Abstaende gegen sichtbare oberste/unterste Views.
     */
    private fun inspectSystemBarOverlap(activity: Activity?): Pair<String, String> {
        if (activity == null) return "geprueft_extern" to "Screenshot via UiDevice (kein direkter Activity-Zugriff)"
        var result = "ok" to "Keine Ueberlappung durch Statusleiste/Cutout/Navigationsleiste gemessen"
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val decor = activity.window?.decorView ?: return@runOnMainSync
                val rootInsets = ViewCompat.getRootWindowInsets(decor)
                val safe = rootInsets?.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                val topSafe = safe?.top ?: 0
                val bottomSafe = safe?.bottom ?: 0
                val screenH = decor.height
                val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return@runOnMainSync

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
                if (issues.isNotEmpty()) {
                    result = "ueberlappung" to issues.take(3).joinToString(" | ")
                } else {
                    result = "ok" to "Top-Inset=${topSafe}px, Bottom-Inset=${bottomSafe}px, 0 Ueberlappungen gemessen"
                }
            }
        } catch (t: Throwable) {
            result = "pruefung_hinweis" to "Insets-Check uebersprungen: ${t.javaClass.simpleName}"
        }
        return result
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
        seqCounter += 1
        val numStr = String.format(Locale.US, "%03d", seqCounter)
        val fileName = "${numStr}_${sanitizeFileToken(functionName)}_${sanitizeFileToken(screenName)}_${sanitizeFileToken(stateName)}_${sanitizeFileToken(roleName)}_${sanitizeFileToken(buildLabel)}.png"
        val subDir = File(outDir, folder)
        subDir.mkdirs()
        val pngFile = File(subDir, fileName)

        var shotOk = false
        try {
            device.waitForIdle(1000L)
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
    }

    private fun dismissSystemPopupsIfAny() {
        val allowTexts = listOf("While using the app", "Allow", "Beim Nutzen der App", "Zulassen", "OK", "Später", "Schließen")
        for (txt in allowTexts) {
            val btn = device.findObject(By.text(txt))
            if (btn != null) {
                try {
                    btn.click()
                    Thread.sleep(300)
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun clickViewById(activity: Activity, viewId: Int): Boolean {
        var clicked = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val v = activity.findViewById<View>(viewId)
            if (v != null && v.visibility == View.VISIBLE) {
                v.performClick()
                clicked = true
            }
        }
        if (clicked) settle(700L)
        return clicked
    }

    private fun clickUiByRes(resName: String): Boolean {
        val obj = device.wait(Until.findObject(By.res(appContext.packageName, resName)), 2200L) ?: return false
        obj.click()
        settle(700L)
        return true
    }

    private fun clickUiByText(text: String): Boolean {
        val obj = device.wait(Until.findObject(By.textContains(text)), 1800L) ?: return false
        obj.click()
        settle(700L)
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
                settle(400L)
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
        crossinline intentBuilder: (Intent) -> Unit = {},
        crossinline afterLaunch: (ActivityScenario<T>, T) -> Unit = { _, _ -> }
    ) {
        runSafe(folder, functionName, screenName, roleName, clickPath) {
            val intent = Intent(appContext, T::class.java).apply(intentBuilder)
            ActivityScenario.launch<T>(intent).use { scenario ->
                settle(1100L)
                dismissSystemPopupsIfAny()
                var actRef: T? = null
                scenario.onActivity { actRef = it }
                capture(folder, functionName, screenName, stateName, roleName, clickPath, actRef)
                val ref = actRef
                if (ref != null) {
                    afterLaunch(scenario, ref)
                }
            }
        }
    }

    @Test
    fun runCompleteMemberAppWalkthrough() {
        if (runMode == "matrix") {
            runMatrixScreensOnly()
            return
        }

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
            clickPath = "App-Start -> Startbildschirm"
        ) { _, act ->
            // Hilfe & Rechtstexte (AGB, Datenschutz, Hausordnung, Impressum, Kontakt)
            if (clickViewById(act, R.id.tvHilfe)) {
                capture("13_Hilfe_Rechtstexte", "Hilfe", "Hilfe-und-Rechtliches", "Geoeffnet", "Gast", "Start -> Hilfe & Informationen", act)
                clickUiByRes("headerImprint")
                capture("13_Hilfe_Rechtstexte", "Impressum", "Impressum-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> Impressum", act)
                clickUiByRes("headerPrivacy")
                capture("13_Hilfe_Rechtstexte", "Datenschutz", "Datenschutz-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> Datenschutz", act)
                clickUiByRes("headerAgb")
                capture("13_Hilfe_Rechtstexte", "AGB", "AGB-Aufgeklappt", "Geladen", "Gast", "Start -> Hilfe -> AGB", act)
                device.pressBack()
                settle(500L)
            }
            // Globales Menue am Startbildschirm
            if (clickViewById(act, R.id.btnMenu)) {
                capture("00_Start_Anmeldung", "Einstellungen", "Start-Menue", "Geoeffnet", "Gast", "Start -> Menue", act)
                if (clickUiByRes("btnMainMenuUpdater")) {
                    settle(900L)
                    capture("09_Einstellungen", "App-Updater", "Updater-Dialog", "Geladen", "Gast", "Start -> Menue -> App-Updater", act)
                    device.pressBack()
                    settle(400L)
                }
                device.pressBack()
                settle(400L)
            }
        }

        launchAndCapture<LoginFormActivity>(
            folder = "00_Start_Anmeldung",
            functionName = "Anmeldung",
            screenName = "Anmeldeformular",
            stateName = "Leer",
            roleName = "Gast",
            clickPath = "Start -> Anmelden"
        ) { _, act ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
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
            settle(700L)
            capture("00_Start_Anmeldung", "Anmeldung", "Anmeldeformular", "Ausgefuellt-Ohne-Absenden", "Gast", "Start -> Anmelden -> Testdaten", act)
        }

        launchAndCapture<RegisterActivity>(
            folder = "00_Start_Anmeldung",
            functionName = "Registrierung",
            screenName = "Registrierungsformular",
            stateName = "Leer",
            roleName = "Gast",
            clickPath = "Start -> Registrieren"
        )

        launchAndCapture<JoinActivity>(
            folder = "00_Start_Anmeldung",
            functionName = "Beitreten",
            screenName = "Mitglied-werden",
            stateName = "Geladen",
            roleName = "Gast",
            clickPath = "Start -> Mitglied werden"
        )

        launchAndCapture<ContestActivity>(
            folder = "10_Kurse_Challenges",
            functionName = "Challenges",
            screenName = "Gewinnspiel",
            stateName = "Geladen",
            roleName = "Gast",
            clickPath = "Start -> Gewinnspiel"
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
            clickPath = "Anmeldung -> Tab Home"
        ) { _, act ->
            // Home Popups: Profilbild-Anzeige, Check-In QR, Benachrichtigungen, Steckbrief, Profil-Dialog
            if (clickUiByRes("ivProfilePicContainer")) {
                capture("12_Profil_BitMe", "Profilbild-und-BitMe", "Anzeige-Dialog", "Geoeffnet", "Mitglied", "Home -> Profilbild", act)
                device.pressBack()
                settle(400L)
            }
            if (clickUiByRes("btnCheckIn")) {
                capture("11_Studios_CheckIn", "Studios", "QR-Check-In-Popup", "Geoeffnet", "Mitglied", "Home -> Check-In", act)
                device.pressBack()
                settle(400L)
            }
            if (clickUiByRes("btnNotifications")) {
                capture("09_Einstellungen", "Benachrichtigungen", "Benachrichtigungen-Liste", "Leer", "Mitglied", "Home -> Benachrichtigungen", act)
                device.pressBack()
                settle(400L)
            }
            if (clickUiByRes("btnSteckbrief")) {
                capture("12_Profil_BitMe", "Profil", "Steckbrief-Bearbeiten", "Geoeffnet", "Mitglied", "Home -> Steckbrief", act)
                device.pressBack()
                settle(400L)
            }
            if (clickViewById(act, R.id.btnProfileUser)) {
                capture("12_Profil_BitMe", "Profil", "Profil-Einstellungen", "Geoeffnet", "Mitglied", "Topbar -> Profil-Symbol", act)
                device.pressBack()
                settle(400L)
            }

            // Hauptmenue & alle Unter-BottomSheets (inkl. Konto loeschen nur bis Bestaetigung -> Abbrechen!)
            if (clickViewById(act, R.id.btnMenu)) {
                capture("09_Einstellungen", "Einstellungen", "Hauptmenue", "Geoeffnet", "Mitglied", "Topbar -> Menue", act)

                if (clickUiByRes("menu_appearance")) {
                    capture("09_Einstellungen", "Einstellungen", "Erscheinungsbild", "Geoeffnet", "Mitglied", "Menue -> Erscheinungsbild", act)
                    device.pressBack()
                    settle(400L)
                }
                if (clickUiByRes("menu_communication")) {
                    capture("09_Einstellungen", "Benachrichtigungen", "Benachrichtigungen-Einstellungen", "Geoeffnet", "Mitglied", "Menue -> Benachrichtigungen", act)
                    device.pressBack()
                    settle(400L)
                }
                if (clickUiByRes("menu_system_data")) {
                    capture("09_Einstellungen", "Einstellungen", "System-und-Daten", "Geoeffnet", "Mitglied", "Menue -> System & Daten", act)
                    if (clickUiByRes("btnDeleteOwnAccount")) {
                        capture("09_Einstellungen", "Einstellungen", "Konto-Loeschen-Bestaetigung", "Abgebrochen-Sicher", "Mitglied", "Menue -> System & Daten -> Konto loeschen (Abbrechen)", act)
                        clickUiByText("Abbrechen")
                        settle(300L)
                    }
                    device.pressBack()
                    settle(400L)
                }
                if (clickUiByRes("menu_map_settings")) {
                    capture("04_Community-Map", "Community-Map", "Map-Einstellungen", "Geoeffnet", "Mitglied", "Menue -> Community Map (C.Map)", act)
                    device.pressBack()
                    settle(400L)
                }
                device.pressBack()
                settle(500L)
            }

            // Tab 1: Training
            if (clickViewById(act, R.id.navTraining)) {
                capture("02_Training", "Training", "Training-Uebersicht", "Geladen", "Mitglied", "Unten -> Training", act)
            }

            // Tab 2: Community (Kopf, Suche, Plus-Menue mit Iron Soul oben, Moments, Mein Bereich)
            if (clickViewById(act, R.id.navCommunity)) {
                settle(900L)
                capture("03_Community", "Community", "Community-Feed", "Geladen", "Mitglied", "Unten -> Community", act)

                if (clickUiByRes("navExpCreate")) {
                    capture("03_Community", "Community", "Plus-Menue-Iron-Soul-Oben", "Geoeffnet", "Mitglied", "Community -> Plus-Knopf", act)
                    device.pressBack()
                    settle(400L)
                }
                if (clickUiByRes("navExpClips")) {
                    capture("03_Community", "Community", "Moments-Ansicht", "Geladen", "Mitglied", "Community -> Moments", act)
                }
                if (clickUiByRes("navExpMine")) {
                    settle(700L)
                    capture("07_Mein-Bereich", "Mein-Bereich", "Mein-Bereich-Profil", "Geladen", "Mitglied", "Community -> Mein Bereich", act)
                }
                if (clickUiByRes("navExpFeed")) {
                    settle(400L)
                }
            }

            // Tab 3: CrownBot (nur leerer Willkommens-Screen + Einstellungen, KEIN echter Chat-Verlauf!)
            if (clickViewById(act, R.id.navKiCoach)) {
                settle(800L)
                capture("06_CrownBot", "CrownBot", "CrownBot-Start", "Leer", "Mitglied", "Unten -> CrownBot", act)
                if (clickUiByRes("btnKiSettings")) {
                    capture("06_CrownBot", "CrownBot", "CrownBot-Einstellungen", "Geoeffnet", "Mitglied", "CrownBot -> Einstellungen", act)
                    device.pressBack()
                    settle(400L)
                }
            }
        }

        // =========================================================================
        // 3. IRON SOUL (FEHLERZUSTAND + EHRLICHE WISCHBARE LEER-KARTE + FILTER + MATCHES)
        // =========================================================================
        launchAndCapture<IronSoulActivity>(
            folder = "05_Iron-Soul",
            functionName = "Iron-Soul",
            screenName = "Iron-Soul-Ohne-Auth-Fehler",
            stateName = "Fehler-Sichtbar",
            roleName = "Mitglied",
            clickPath = "Community -> Plus -> Iron Soul (ohne Live-Token)"
        )

        launchAndCapture<IronSoulActivity>(
            folder = "05_Iron-Soul",
            functionName = "Iron-Soul",
            screenName = "Iron-Soul-Leer-Karte",
            stateName = "Leerzustand-Wischbar",
            roleName = "Mitglied",
            clickPath = "Community -> Plus -> Iron Soul",
            intentBuilder = { it.putExtra(IronSoulActivity.EXTRA_TEST_PREVIEW_EMPTY, true) }
        ) { _, act ->
            // Filter-Leiste aufklappen (Superlike-Quelle + MEZ-Zeitstempel sichtbar!)
            val filterBtn = device.findObject(By.descContains("Filter"))
            if (filterBtn != null) {
                filterBtn.click()
                settle(600L)
                capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Filter-Superlike", "Geoeffnet", "Mitglied", "Iron Soul -> Filter-Symbol", act)
                filterBtn.click()
                settle(400L)
            }
            // Runde Aktionsknoepfe (Passt nicht, Superlike, Passt) auf der Leer-Karte testen -> 0 Fehler!
            device.findObject(By.descContains("Passt (Rechts"))?.click()
            settle(500L)
            device.findObject(By.descContains("Superlike"))?.click()
            settle(500L)
            device.findObject(By.descContains("Passt nicht"))?.click()
            settle(500L)
            capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Nach-3-Swipes", "Leerzustand-Wischbar", "Mitglied", "Iron Soul -> Herz, Stern, X", act)

            // Matches-Tab
            clickUiByText("Matches (0)")
            settle(500L)
            capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Matches", "Leer", "Mitglied", "Iron Soul -> Matches", act)

            // Einstellungen-Dialog (Pausieren / Steckbrief / Austreten)
            device.findObject(By.descContains("Einstellungen"))?.click()
            settle(500L)
            capture("05_Iron-Soul", "Iron-Soul", "Iron-Soul-Einstellungen", "Geoeffnet", "Mitglied", "Iron Soul -> Einstellungen", act)
            device.pressBack()
            settle(300L)
        }

        // =========================================================================
        // 4. ALLE DETAIL-ACTIVITIES (TRAINING, KURSE, COMMUNITY MAP, CHAT, STUDIOS, BITME)
        // =========================================================================
        launchAndCapture<TrainingsplaeneActivity>(
            "02_Training", "Trainingsplaene", "Trainingsplaene-Liste", "Geladen", "Mitglied",
            "Training -> Trainingsplaene"
        )
        launchAndCapture<SearchTrainingPlansActivity>(
            "02_Training", "Trainingsplaene", "Trainingsplaene-Suche", "Geladen", "Mitglied",
            "Training -> Trainingsplaene -> Suchen"
        )
        launchAndCapture<CreateTrainingPlanActivity>(
            "02_Training", "Trainingsplaene", "Trainingsplan-Erstellen", "Leer", "Mitglied",
            "Training -> Trainingsplaene -> Erstellen"
        )
        launchAndCapture<TrainingPlanAssistantActivity>(
            "02_Training", "Trainingsplaene", "Trainingsplan-Assistent", "Geladen", "Mitglied",
            "Training -> Trainingsplaene -> Assistent"
        )
        launchAndCapture<WettkampfActivity>(
            "10_Kurse_Challenges", "Kurse", "Kurse-und-Challenges", "Geladen", "Mitglied",
            "Training -> Kurse & Challenges"
        )
        launchAndCapture<WettkampfSearchActivity>(
            "10_Kurse_Challenges", "Challenges", "Challenges-Suche", "Geladen", "Mitglied",
            "Training -> Kurse & Challenges -> Suche"
        )
        launchAndCapture<WorkoutHistoryActivity>(
            "02_Training", "Training", "Workout-Historie", "Leer", "Mitglied",
            "Training -> Historie"
        )
        launchAndCapture<TrainingCalendarActivity>(
            "02_Training", "Training", "Trainingskalender", "Geladen", "Mitglied",
            "Training -> Historie -> Kalender"
        )
        launchAndCapture<VitalwerteActivity>(
            "02_Training", "Training", "Vitalwerte", "Geladen", "Mitglied",
            "Training -> Vitalwerte"
        )
        launchAndCapture<CommunityMapActivity>(
            "04_Community-Map", "Community-Map", "Community-Map-Ansicht", "Geladen", "Mitglied",
            "Community -> Community Map (C.Map)"
        )
        launchAndCapture<ExperiencePostComposeActivity>(
            "03_Community", "Community", "Beitrag-Erstellen", "Leer", "Mitglied",
            "Community -> Plus -> Beitrag / Moment erstellen"
        )
        launchAndCapture<MessagesActivity>(
            "08_Nachrichten", "Nachrichten", "Nachrichten-und-Freunde", "Geladen", "Mitglied",
            "Community -> Nachrichten"
        )
        launchAndCapture<DirectChatActivity>(
            "08_Nachrichten", "Nachrichten", "Direkt-Chat-Test", "Leer-Mit-Tastatur", "Mitglied",
            "Nachrichten -> Test-Chat (keine echten Nachrichten)",
            intentBuilder = {
                it.putExtra(
                    "TARGET_USER",
                    UserProfile(
                        uid = "test_partner_walkthrough",
                        view_username = "Test Partner",
                        save_username = "test_partner"
                    )
                )
            }
        ) { _, act ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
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
            settle(600L)
            capture("08_Nachrichten", "Nachrichten", "Direkt-Chat-Eingabe", "Ausgefuellt-Nicht-Gesendet", "Mitglied", "Nachrichten -> Direkt-Chat -> Eingabe", act)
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
        launchAndCapture<StudiosActivity>(
            "11_Studios_CheckIn", "Studios", "Studios-Liste", "Geladen", "Mitglied",
            "Home -> Studios"
        )
        launchAndCapture<StudioMapActivity>(
            "11_Studios_CheckIn", "Studios", "Studio-Karte", "Geladen", "Mitglied",
            "Studios -> Karte"
        )
        launchAndCapture<CheckInHistoryActivity>(
            "11_Studios_CheckIn", "Studios", "Check-In-Verlauf", "Leer", "Mitglied",
            "Home -> Check-In -> Verlauf"
        )
        launchAndCapture<OwnMembershipDetailsActivity>(
            "12_Profil_BitMe", "Profil", "Mitgliedschaft-Details", "Geladen", "Mitglied",
            "Profil -> Mitgliedschaft"
        )
        launchAndCapture<BitMeEditorActivity>(
            "12_Profil_BitMe", "Profilbild-und-BitMe", "BitMe-Editor", "Geladen", "Mitglied",
            "Home -> Profilbild -> BitMe bearbeiten"
        )
        launchAndCapture<VoucherActivity>(
            "09_Einstellungen", "Einstellungen", "Mein-Gutschein", "Leer", "Mitglied",
            "Menue -> Mein Gutschein"
        )

        // =========================================================================
        // 5. ROLLEN-DURCHLAUF (GAST, INTERESSENT, EHEMALIGES MITGLIED)
        // =========================================================================
        // Rolle: Gast
        seedSyntheticUser(AccountStatus.GUEST, "Test Gast", "test_gast", isMember = false, isGuest = true)
        launchAndCapture<ProfileActivity>(
            "14_Rollen_Zustaende", "Home", "Home-Rolle-Gast", "Geladen", "Gast",
            "Als Gast fortfahren -> Home"
        ) { _, act ->
            if (clickViewById(act, R.id.navTraining)) {
                capture("14_Rollen_Zustaende", "Training", "Training-Gast-Sperre", "Gesperrt", "Gast", "Gast -> Training", act)
            }
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Gast-Sperre", "Gesperrt", "Gast", "Gast -> Community", act)
            }
        }

        // Rolle: Interessent
        seedSyntheticUser(AccountStatus.PROSPECT, "Test Interessent", "test_interessent", isMember = false, isGuest = false)
        launchAndCapture<ProfileActivity>(
            "14_Rollen_Zustaende", "Home", "Home-Rolle-Interessent", "Geladen", "Interessent",
            "Interessent -> Home"
        ) { _, act ->
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Rolle-Interessent", "Geladen", "Interessent", "Interessent -> Community", act)
            }
        }

        // Rolle: Ehemaliges Mitglied
        seedSyntheticUser(AccountStatus.FORMER_MEMBER, "Test Ehemalig", "test_ehemalig", isMember = false, isGuest = false)
        launchAndCapture<ProfileActivity>(
            "14_Rollen_Zustaende", "Home", "Home-Rolle-Ehemalig", "Geladen", "Ehemaliges-Mitglied",
            "Ehemaliges Mitglied -> Home"
        ) { _, act ->
            if (clickViewById(act, R.id.navCommunity)) {
                capture("14_Rollen_Zustaende", "Community", "Community-Rolle-Ehemalig", "Geladen", "Ehemaliges-Mitglied", "Ehemaliges Mitglied -> Community", act)
            }
        }
    }

    /**
     * Aufgabe 5: Kompakter Matrix-Durchlauf fuer weitere Geraetegroessen, 3-Knopf-Navigation & grosse Schrift.
     */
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
        ) { _, act ->
            if (clickViewById(act, R.id.navCommunity)) {
                settle(700L)
                capture(folder, "Community", "Community-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied", "Matrix ($profileTag) -> Community", act)
                if (clickUiByRes("navExpCreate")) {
                    capture(folder, "Community", "Plus-Menue-$profileTag", "Matrix-$navModeLabel-$fontScaleLabel", "Mitglied", "Matrix ($profileTag) -> Community Plus-Menue", act)
                    device.pressBack()
                    settle(400L)
                }
            }
            if (clickViewById(act, R.id.navKiCoach)) {
                settle(600L)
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
                it.putExtra(
                    "TARGET_USER",
                    UserProfile(uid = "test_partner_walkthrough", view_username = "Test Partner", save_username = "test_partner")
                )
            }
        )
    }
}
