package com.example.fitnesskindv6

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Authentifizierter API-Client fuer die Iron-Soul-Funktion (Cloud Run Worker).
 * Alle Swipes, Tageslimits (Superlike), Matches, Blockierungen und Meldungen
 * laufen serverseitig transaktional – keine Manipulation auf dem Client moeglich.
 */
object IronSoulApiClient {

    private const val DEFAULT_BASE_URL = "https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app"
    @Volatile
    private var cachedBaseUrl: String = ""

    data class IronSoulCard(
        val uid: String,
        val displayName: String,
        val username: String,
        val bio: String,
        val studio: String,
        val studios: List<String>,
        val interests: List<String>,
        val age: Int?,
        val profilePicUrl: String,
        val bitMeImageUrl: String,
        val useBitMeAvatar: Boolean,
        val profileDisplayMode: String,
        val isVerified: Boolean
    )

    data class SuperlikeQuota(
        val dayKey: String,
        val used: Int,
        val limit: Int,
        val remaining: Int,
        val resetLabelBerlin: String,
        val source: String,
        val checkedAtBerlin: String
    )

    data class IronSoulMatch(
        val matchId: String,
        val chatId: String,
        val partnerUid: String,
        val partner: IronSoulCard,
        val wasSuperlike: Boolean,
        val partnerSentSuperlike: Boolean,
        val iSentSuperlike: Boolean,
        val matchedAt: Long,
        val matchedAtBerlin: String
    )

    data class IronSoulProfileState(
        val active: Boolean,
        val paused: Boolean,
        val suspended: Boolean,
        val suspendedReason: String,
        val age18Confirmed: Boolean,
        val ageVerificationMode: String,
        val filterStudioScope: String,
        val filterInterests: List<String>,
        val canUndoPass: Boolean,
        val updatedAtBerlin: String
    )

    data class IronSoulStateResponse(
        val ok: Boolean,
        val enabled: Boolean,
        val dailySuperlikeLimit: Int,
        val eligible: Boolean,
        val eligibilityCode: String,
        val eligibilityReasonGerman: String,
        val ageVerificationMode: String,
        val hasValidBio: Boolean,
        val liveBio: String,
        val profile: IronSoulProfileState?,
        val quota: SuperlikeQuota?,
        val matches: List<IronSoulMatch>,
        val checkedAtBerlin: String,
        val source: String,
        val errorGerman: String = ""
    )

    data class DeckResponse(
        val ok: Boolean,
        val paused: Boolean,
        val studioScope: String,
        val cards: List<IronSoulCard>,
        val availableInterests: List<String>,
        val quota: SuperlikeQuota?,
        val canUndoPass: Boolean,
        val checkedAtBerlin: String,
        val source: String,
        val errorGerman: String = ""
    )

    data class SwipeResponse(
        val ok: Boolean,
        val action: String,
        val matched: Boolean,
        val match: IronSoulMatch?,
        val canUndoPass: Boolean,
        val quota: SuperlikeQuota?,
        val errorCode: String = "",
        val errorGerman: String = "",
        val nextStepGerman: String = ""
    )

    data class ActionResponse(
        val ok: Boolean,
        val messageGerman: String = "",
        val errorGerman: String = "",
        val restoredCard: IronSoulCard? = null
    )

    private suspend fun resolveBaseUrl(): String {
        if (cachedBaseUrl.isNotBlank()) return cachedBaseUrl
        try {
            val snap = FirebaseFirestore.getInstance()
                .collection("public_config")
                .document("bitme_generator")
                .get()
                .await()
            val url = snap.getString("workerBaseUrl").orEmpty().trim().trimEnd('/')
            if (url.startsWith("https://")) {
                cachedBaseUrl = url
                return url
            }
        } catch (_: Exception) {
        }
        return DEFAULT_BASE_URL
    }

    private suspend fun getIdToken(): String {
        val user = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Bitte melde dich erneut in der App an.")
        return user.getIdToken(false).await()?.token.orEmpty()
    }

    private suspend fun requestJson(method: String, path: String, body: JSONObject? = null): Pair<Int, JSONObject> =
        withContext(Dispatchers.IO) {
            val token = getIdToken()
            if (token.isBlank()) {
                return@withContext 401 to JSONObject().put("ok", false)
                    .put("errorGerman", "Anmeldung abgelaufen. Bitte melde dich neu an.")
            }
            val base = resolveBaseUrl()
            val conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }
            try {
                if (body != null) {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { w ->
                        w.write(body.toString())
                    }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = if (stream != null) {
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                } else ""
                val json = try {
                    if (raw.isNotBlank()) JSONObject(raw) else JSONObject()
                } catch (_: Exception) {
                    JSONObject().put("ok", false).put("errorGerman", "Unerwartete Server-Antwort (HTTP $code).")
                }
                code to json
            } finally {
                conn.disconnect()
            }
        }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun parseCard(o: JSONObject?): IronSoulCard {
        if (o == null) {
            return IronSoulCard("", "Mitglied", "", "", "", emptyList(), emptyList(), null, "", "", false, "photo", false)
        }
        val ageVal = if (o.has("age") && !o.isNull("age")) o.optInt("age", -1).takeIf { it >= 18 } else null
        return IronSoulCard(
            uid = o.optString("uid", ""),
            displayName = o.optString("displayName", "Mitglied"),
            username = o.optString("username", ""),
            bio = o.optString("bio", ""),
            studio = o.optString("studio", ""),
            studios = parseStringList(o.optJSONArray("studios")),
            interests = parseStringList(o.optJSONArray("interests")),
            age = ageVal,
            profilePicUrl = o.optString("profilePicUrl", ""),
            bitMeImageUrl = o.optString("bitMeImageUrl", ""),
            useBitMeAvatar = o.optBoolean("useBitMeAvatar", false),
            profileDisplayMode = o.optString("profileDisplayMode", "photo"),
            isVerified = o.optBoolean("isVerified", false)
        )
    }

    private fun parseQuota(o: JSONObject?): SuperlikeQuota? {
        if (o == null) return null
        return SuperlikeQuota(
            dayKey = o.optString("dayKey", ""),
            used = o.optInt("used", 0),
            limit = o.optInt("limit", 1),
            remaining = o.optInt("remaining", 0),
            resetLabelBerlin = o.optString("resetLabelBerlin", "00:00 Uhr (Europe/Berlin)"),
            source = o.optString("source", "Server-Tageslimit"),
            checkedAtBerlin = o.optString("checkedAtBerlin", "")
        )
    }

    private fun parseMatch(o: JSONObject): IronSoulMatch {
        return IronSoulMatch(
            matchId = o.optString("matchId", ""),
            chatId = o.optString("chatId", ""),
            partnerUid = o.optString("partnerUid", ""),
            partner = parseCard(o.optJSONObject("partner")),
            wasSuperlike = o.optBoolean("wasSuperlike", false),
            partnerSentSuperlike = o.optBoolean("partnerSentSuperlike", false),
            iSentSuperlike = o.optBoolean("iSentSuperlike", false),
            matchedAt = o.optLong("matchedAt", 0L),
            matchedAtBerlin = o.optString("matchedAtBerlin", "")
        )
    }

    private fun parseStateJson(json: JSONObject): IronSoulStateResponse {
        val ok = json.optBoolean("ok", false)
        if (!ok) {
            return IronSoulStateResponse(
                ok = false, enabled = false, dailySuperlikeLimit = 1, eligible = false,
                eligibilityCode = json.optString("errorCode", "ERROR"),
                eligibilityReasonGerman = json.optString("errorGerman", "Status konnte nicht geladen werden."),
                ageVerificationMode = "", hasValidBio = false, liveBio = "",
                profile = null, quota = null, matches = emptyList(),
                checkedAtBerlin = json.optString("checkedAtBerlin", ""),
                source = json.optString("source", ""),
                errorGerman = json.optString("errorGerman", "Iron Soul Status konnte nicht geladen werden.")
            )
        }
        val cfg = json.optJSONObject("config")
        val elig = json.optJSONObject("eligibility")
        val profJson = json.optJSONObject("profile")
        val live = json.optJSONObject("liveProfileSummary")
        val matchesArr = json.optJSONArray("matches")
        val matches = ArrayList<IronSoulMatch>()
        if (matchesArr != null) {
            for (i in 0 until matchesArr.length()) {
                matchesArr.optJSONObject(i)?.let { matches.add(parseMatch(it)) }
            }
        }
        val profile = if (profJson != null) {
            IronSoulProfileState(
                active = profJson.optBoolean("active", false),
                paused = profJson.optBoolean("paused", false),
                suspended = profJson.optBoolean("suspended", false),
                suspendedReason = profJson.optString("suspendedReason", ""),
                age18Confirmed = profJson.optBoolean("age18Confirmed", false),
                ageVerificationMode = profJson.optString("ageVerificationMode", ""),
                filterStudioScope = profJson.optString("filterStudioScope", "all"),
                filterInterests = parseStringList(profJson.optJSONArray("filterInterests")),
                canUndoPass = profJson.optBoolean("canUndoPass", false),
                updatedAtBerlin = profJson.optString("updatedAtBerlin", "")
            )
        } else null

        return IronSoulStateResponse(
            ok = true,
            enabled = cfg?.optBoolean("enabled", true) ?: true,
            dailySuperlikeLimit = cfg?.optInt("dailySuperlikeLimit", 1) ?: 1,
            eligible = elig?.optBoolean("eligible", false) ?: false,
            eligibilityCode = elig?.optString("code", "") ?: "",
            eligibilityReasonGerman = elig?.optString("reasonGerman", "") ?: "",
            ageVerificationMode = elig?.optString("ageVerificationMode", "") ?: "",
            hasValidBio = live?.optBoolean("hasValidBio", false) ?: false,
            liveBio = live?.optString("bio", "") ?: "",
            profile = profile,
            quota = parseQuota(json.optJSONObject("superlikeQuota")),
            matches = matches,
            checkedAtBerlin = json.optString("checkedAtBerlin", ""),
            source = json.optString("source", "Cloud Run Worker")
        )
    }

    suspend fun fetchState(): IronSoulStateResponse {
        val (_, json) = requestJson("GET", "/api/iron-soul/state")
        return parseStateJson(json)
    }

    suspend fun optIn(consentAccepted: Boolean, age18Confirmed: Boolean, studioScope: String = "all"): IronSoulStateResponse {
        val body = JSONObject()
            .put("consentAccepted", consentAccepted)
            .put("age18Confirmed", age18Confirmed)
            .put("filterStudioScope", studioScope)
        val (_, json) = requestJson("POST", "/api/iron-soul/opt-in", body)
        return parseStateJson(json)
    }

    suspend fun updateSettings(paused: Boolean? = null, studioScope: String? = null): IronSoulStateResponse {
        val body = JSONObject()
        if (paused != null) body.put("paused", paused)
        if (studioScope != null) body.put("filterStudioScope", studioScope)
        val (_, json) = requestJson("POST", "/api/iron-soul/settings", body)
        return parseStateJson(json)
    }

    suspend fun fetchDeck(studioScope: String = "all", interest: String = ""): DeckResponse {
        val q = StringBuilder("?studioScope=").append(URLEncoder.encode(studioScope, "UTF-8"))
        if (interest.isNotBlank()) {
            q.append("&interest=").append(URLEncoder.encode(interest, "UTF-8"))
        }
        val (_, json) = requestJson("GET", "/api/iron-soul/deck$q")
        if (!json.optBoolean("ok", false)) {
            return DeckResponse(
                ok = false, paused = false, studioScope = studioScope, cards = emptyList(),
                availableInterests = emptyList(), quota = null, canUndoPass = false,
                checkedAtBerlin = "", source = "",
                errorGerman = json.optString("errorGerman", "Karten konnten nicht geladen werden.")
            )
        }
        val arr = json.optJSONArray("cards")
        val cards = ArrayList<IronSoulCard>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { cards.add(parseCard(it)) }
            }
        }
        return DeckResponse(
            ok = true,
            paused = json.optBoolean("paused", false),
            studioScope = json.optString("studioScope", studioScope),
            cards = cards,
            availableInterests = parseStringList(json.optJSONArray("availableInterests")),
            quota = parseQuota(json.optJSONObject("superlikeQuota")),
            canUndoPass = json.optBoolean("canUndoPass", false),
            checkedAtBerlin = json.optString("checkedAtBerlin", ""),
            source = json.optString("source", "Iron Soul Live-Stapel")
        )
    }

    suspend fun swipe(targetUid: String, action: String): SwipeResponse {
        val body = JSONObject().put("targetUid", targetUid).put("action", action)
        val (_, json) = requestJson("POST", "/api/iron-soul/swipe", body)
        if (!json.optBoolean("ok", false)) {
            return SwipeResponse(
                ok = false, action = action, matched = false, match = null, canUndoPass = false,
                quota = parseQuota(json.optJSONObject("superlikeQuota")),
                errorCode = json.optString("errorCode", "ERROR"),
                errorGerman = json.optString("errorGerman", "Entscheidung konnte nicht gespeichert werden."),
                nextStepGerman = json.optString("nextStepGerman", "")
            )
        }
        val mObj = json.optJSONObject("match")
        return SwipeResponse(
            ok = true,
            action = json.optString("action", action),
            matched = json.optBoolean("matched", false),
            match = mObj?.let { parseMatch(it) },
            canUndoPass = json.optBoolean("canUndoPass", false),
            quota = parseQuota(json.optJSONObject("superlikeQuota"))
        )
    }

    suspend fun undoLastPass(): ActionResponse {
        val (_, json) = requestJson("POST", "/api/iron-soul/undo-pass", JSONObject())
        return ActionResponse(
            ok = json.optBoolean("ok", false),
            errorGerman = json.optString("errorGerman", ""),
            restoredCard = json.optJSONObject("restoredCard")?.let { parseCard(it) }
        )
    }

    suspend fun unmatch(partnerUid: String): ActionResponse {
        val (_, json) = requestJson("POST", "/api/iron-soul/unmatch", JSONObject().put("partnerUid", partnerUid))
        return ActionResponse(
            ok = json.optBoolean("ok", false),
            messageGerman = json.optString("messageGerman", ""),
            errorGerman = json.optString("errorGerman", "")
        )
    }

    suspend fun blockUser(targetUid: String): ActionResponse {
        val (_, json) = requestJson("POST", "/api/iron-soul/block", JSONObject().put("targetUid", targetUid))
        return ActionResponse(
            ok = json.optBoolean("ok", false),
            messageGerman = json.optString("messageGerman", ""),
            errorGerman = json.optString("errorGerman", "")
        )
    }

    suspend fun reportUser(targetUid: String, reason: String, details: String, alsoBlock: Boolean = true): ActionResponse {
        val body = JSONObject()
            .put("targetUid", targetUid)
            .put("reason", reason)
            .put("details", details)
            .put("alsoBlock", alsoBlock)
        val (_, json) = requestJson("POST", "/api/iron-soul/report", body)
        return ActionResponse(
            ok = json.optBoolean("ok", false),
            messageGerman = json.optString("messageGerman", ""),
            errorGerman = json.optString("errorGerman", "")
        )
    }

    suspend fun leave(): ActionResponse {
        val (_, json) = requestJson("POST", "/api/iron-soul/leave", JSONObject().put("confirmed", true))
        return ActionResponse(
            ok = json.optBoolean("ok", false),
            messageGerman = json.optString("messageGerman", ""),
            errorGerman = json.optString("errorGerman", "")
        )
    }
}
