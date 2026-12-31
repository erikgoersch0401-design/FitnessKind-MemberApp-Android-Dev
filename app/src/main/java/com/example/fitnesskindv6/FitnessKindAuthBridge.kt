package com.example.fitnesskindv6

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AuthBridgeLoginResult(
    val ok: Boolean,
    val uid: String = "",
    val docId: String = "",
    val reason: String = "",
    val errorGerman: String = ""
)

/**
 * Serverseitige Firebase Custom-Token Auth Bridge fuer FitnessKindV6.
 * - Verifiziert bestehende Nutzerkonten (users/{uid}) serverseitig ohne Datenverlust oder Passwortaenderung.
 * - Meldet den Android-Client per FirebaseAuth.signInWithCustomToken() an, sodass alle gehaerteten
 *   firestore.rules (4/5) und storage.rules (5/5) dauerhaft funktionieren.
 */
object FitnessKindAuthBridge {

    private const val BASE_URL = "https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app"

    suspend fun loginAndSignIn(
        username: String,
        password: String,
        isAlreadyHashed: Boolean = false
    ): AuthBridgeLoginResult = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("username", username.trim())
            put("password", password)
            put("isAlreadyHashed", isAlreadyHashed)
        }
        val (httpCode, json) = postJson("$BASE_URL/api/auth/login-user", body)
        val ok = httpCode in 200..299 && json.optBoolean("ok", false)
        if (!ok) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = json.optString("reason", "server_error"),
                errorGerman = json.optString("errorGerman", "Anmeldung fehlgeschlagen (HTTP $httpCode).")
            )
        }
        val customToken = json.optString("customToken", "").trim()
        val uid = json.optString("uid", "").trim()
        val docId = json.optString("docId", uid).trim()
        if (customToken.isEmpty() || uid.isEmpty()) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "invalid_token",
                errorGerman = "Auth-Token konnte nicht erstellt werden."
            )
        }
        FirebaseAuth.getInstance().signInWithCustomToken(customToken).await()
        AuthBridgeLoginResult(ok = true, uid = uid, docId = docId)
    }

    suspend fun checkUsernameAvailable(saveUsername: String): Boolean? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply { put("saveUsername", saveUsername.trim().lowercase()) }
            val (httpCode, json) = postJson(
                "$BASE_URL/api/auth/check-username",
                body,
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000
            )
            if (httpCode in 200..299 && json.optBoolean("ok", false)) {
                json.optBoolean("available", false)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun registerAndSignIn(
        uid: String,
        saveUsername: String,
        viewUsername: String,
        passwordHash: String,
        firstName: String = "",
        lastName: String = "",
        email: String = "",
        gender: String = "",
        birthDate: String = "",
        favoriteStudio: String = ""
    ): AuthBridgeLoginResult = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("uid", uid)
            put("save_username", saveUsername)
            put("view_username", viewUsername)
            put("password", passwordHash)
            put("isAlreadyHashed", true)
            put("firstName", firstName)
            put("lastName", lastName)
            put("email", email)
            put("gender", gender)
            put("birthDate", birthDate)
            put("favoriteStudio", favoriteStudio)
        }
        val (httpCode, json) = postJson("$BASE_URL/api/auth/register-user", body)
        val ok = httpCode in 200..299 && json.optBoolean("ok", false)
        if (!ok) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = json.optString("reason", "register_failed"),
                errorGerman = json.optString("errorGerman", "Registrierung fehlgeschlagen.")
            )
        }
        val customToken = json.optString("customToken", "").trim()
        val createdUid = json.optString("uid", uid).trim()
        if (customToken.isNotEmpty()) {
            FirebaseAuth.getInstance().signInWithCustomToken(customToken).await()
        }
        AuthBridgeLoginResult(ok = true, uid = createdUid, docId = createdUid)
    }

    suspend fun deleteOwnAccount(confirmText: String): AuthBridgeLoginResult = withContext(Dispatchers.IO) {
        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "unauthenticated",
                errorGerman = "Bitte melde dich zuerst an, um dein Konto zu löschen."
            )
        val idToken = try {
            currentUser.getIdToken(true).await()?.token.orEmpty()
        } catch (e: Exception) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "token_error",
                errorGerman = "Sitzung konnte nicht bestätigt werden. Bitte kurz neu anmelden und erneut versuchen."
            )
        }
        if (idToken.isBlank()) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "token_empty",
                errorGerman = "Kein gültiges Anmelde-Token vorhanden."
            )
        }
        val body = JSONObject().apply { put("confirmText", confirmText.trim()) }
        val (httpCode, json) = postJson("$BASE_URL/api/account/delete", body, bearerToken = idToken)
        val ok = httpCode in 200..299 && json.optBoolean("ok", false)
        if (!ok) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = json.optString("reason", "delete_failed"),
                errorGerman = json.optString("errorGerman", "Kontolöschung fehlgeschlagen (HTTP $httpCode).")
            )
        }
        AuthBridgeLoginResult(
            ok = true,
            uid = currentUser.uid,
            errorGerman = json.optString("messageGerman", "Dein Konto wurde dauerhaft gelöscht.")
        )
    }

    suspend fun completeMembership(profile: UserProfile): AuthBridgeLoginResult = withContext(Dispatchers.IO) {
        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "unauthenticated",
                errorGerman = "Keine aktive Anmeldung gefunden. Bitte erneut versuchen."
            )
        val idToken = try {
            currentUser.getIdToken(false).await()?.token.orEmpty()
        } catch (_: Exception) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "token_error",
                errorGerman = "Sitzung konnte nicht bestätigt werden. Bitte kurz neu anmelden."
            )
        }
        if (idToken.isBlank()) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = "token_empty",
                errorGerman = "Kein gültiges Anmelde-Token vorhanden."
            )
        }
        val body = JSONObject().apply {
            put("view_username", profile.view_username)
            put("profileName", profile.profileName)
            put("firstName", profile.firstName)
            put("lastName", profile.lastName)
            put("birthDate", profile.birthDate)
            put("isMinor", profile.isMinor)
            put("guardianFirstName", profile.guardianFirstName)
            put("guardianLastName", profile.guardianLastName)
            put("guardianGender", profile.guardianGender)
            put("gender", profile.gender)
            put("city", profile.city)
            put("zipCode", profile.zipCode)
            put("street", profile.street)
            put("houseNumber", profile.houseNumber)
            put("email", profile.email)
            put("phoneMobile", profile.phoneMobile)
            put("phoneLandline", profile.phoneLandline)
            put("accountHolder", profile.accountHolder)
            put("iban", profile.iban)
            put("bic", profile.bic)
            put("membershipTier", profile.membershipTier)
            put("membershipPrice", profile.membershipPrice)
            put("starterPackagePrice", profile.starterPackagePrice)
            put("discountedMonthsCount", profile.discountedMonthsCount)
            put("discountedPrice", profile.discountedPrice)
            put("isDiscountAtStart", profile.isDiscountAtStart)
            put("membershipServices", profile.membershipServices)
            if (profile.contractDurationMonths != null) {
                put("contractDurationMonths", profile.contractDurationMonths)
            }
            if (profile.profilePicUrl.isNotBlank() && profile.profilePicUrl != "default") {
                put("profilePicUrl", profile.profilePicUrl)
            }
        }
        val (httpCode, json) = postJson("$BASE_URL/api/auth/complete-membership", body, bearerToken = idToken)
        val ok = httpCode in 200..299 && json.optBoolean("ok", false)
        if (!ok) {
            return@withContext AuthBridgeLoginResult(
                ok = false,
                reason = json.optString("reason", "membership_failed"),
                errorGerman = json.optString("errorGerman", "Mitgliedschaft konnte nicht abgeschlossen werden (HTTP $httpCode).")
            )
        }
        AuthBridgeLoginResult(
            ok = true,
            uid = json.optString("uid", currentUser.uid).ifBlank { currentUser.uid },
            docId = json.optString("docId", currentUser.uid).ifBlank { currentUser.uid }
        )
    }

    private fun postJson(
        urlStr: String,
        payload: JSONObject,
        bearerToken: String = "",
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 25_000
    ): Pair<Int, JSONObject> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (bearerToken.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
        }
        return try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            Pair(code, parsed)
        } finally {
            conn.disconnect()
        }
    }
}
