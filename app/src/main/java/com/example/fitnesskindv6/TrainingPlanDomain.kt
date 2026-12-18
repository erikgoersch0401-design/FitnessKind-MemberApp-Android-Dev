package com.example.fitnesskindv6

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Einheitliches Datenmodell fuer eine Uebung im Trainingsplan.
 * Ersetzt die zuvor doppelt gepflegten EditableExercise-Klassen in
 * CreateTrainingPlanActivity und TrainingsplaeneActivity sowie rohe Pipe-Strings.
 */
data class PlanExerciseItem(
    val name: String,
    var sets: String = "3",
    var reps: String = "12",
    var weight: String = "0",
    var time: String = "0",
    val machineSettings: MutableMap<String, String> = linkedMapOf(),
    var note: String = "",
    var category: String = "",
    var hasUserOverriddenValues: Boolean = false,
    var isShowingSettings: Boolean = false,
    var isShowingNote: Boolean = false
) {
    fun formattedStats(): String {
        val cleanWeight = weight.trim().ifBlank { "0" }
        val cleanSets = sets.trim().ifBlank { "3" }
        val cleanReps = reps.trim().ifBlank { "12" }
        return "$cleanSets x $cleanReps - ${cleanWeight}kg"
    }

    fun formattedMachineSettings(separator: String = " | "): String {
        return machineSettings.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() && it.value != "Nicht vorhanden" }
            .joinToString(separator) { "${it.key}: ${it.value}" }
    }

    fun compactMachineSettingsKeyValue(): String {
        return machineSettings.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() && it.value != "Nicht vorhanden" }
            .joinToString("|") { "${it.key}:${it.value}" }
    }

    fun toParsedExercise(): ParsedExercise = ParsedExercise(
        name = name,
        stats = formattedStats(),
        machineSettings = formattedMachineSettings(" | "),
        note = note
    )
}

/**
 * Zentraler Geraete- & Isolations-Katalog (Single Source of Truth).
 * Wird gemeinsam von TrainingsplaeneActivity, CreateTrainingPlanActivity,
 * TrainingPlanAssistantActivity und TrainingPlanPdfGenerator genutzt.
 */
object MachineSettingsCatalog {

    val machineConfigs: Map<String, Map<String, IntProgression>> = linkedMapOf(
        "Beinstrecker" to mapOf("Rückenpolster" to (1..8), "Fußpolster" to (1..4)),
        "Latzug" to mapOf("Beinpolster" to (1..4)),
        "Rückenzug (Latzug)" to mapOf("Beinpolster" to (1..4)),
        "Beinbeuger, liegend" to mapOf("Fußpolster" to (1..5), "Armpolster" to (1..4), "Hüftradius" to (1..5)),
        "Rückenstrecker" to mapOf("Beinpolster" to (1..8), "Hüftradius" to (1..5), "Schulterpolster" to (1..5)),
        "Abduktionsmaschine" to mapOf("Fußpolster" to (1..6)),
        "Adduktionsmaschine" to mapOf("Fußpolster" to (1..6)),
        "Butterfly" to mapOf("Griffe" to (1..6), "Sitzpolster" to (1..8)),
        "Rotatory Torso" to mapOf("Winkel" to (0..70 step 10)),
        "Butterfly und Reverse" to mapOf("Sitzpolster" to (1..7), "Vorne" to (0..4), "Hinten" to (0..4)),
        "Rudern, sitzend" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (1..8)),
        "Rudern sitzend" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (1..8)),
        "Brustpresse" to mapOf("Sitzpolster" to (1..7)),
        "Bauchmuskelmaschine" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (-1..4)),
        "Bauchmuskelmaschine MX-S51" to mapOf("Sitzpolster" to (1..7)),
        "Wadenpresse" to mapOf("Sitzpolster" to (1..8)),
        "Trizepsstrecker" to mapOf("Sitzpolster" to (1..8)),
        "Trizepsmaschine" to mapOf("Sitzpolster" to (1..8)),
        "Bizepsmaschine" to mapOf("Sitzpolster" to (1..8)),
        "Schulterdrücken" to mapOf("Sitzpolster" to (1..7)),
        "Schulterpresse" to mapOf("Sitzpolster" to (1..7)),
        "Seitehebemaschine" to mapOf("Sitzpolster" to (1..8))
    )

    private val isolationKeywords = listOf(
        "Butterfly", "Beinstrecker", "Bizepsmaschine", "Beinbeuger", "Adduktor",
        "Abduktor", "Trizepsmaschine", "Trizepsstrecker", "Seitehebemaschine",
        "Seitenheben", "Butterfly/Reverse", "Bauchmuskelmaschine", "Rotary Torso",
        "Rotatory Torso", "Wadenpresse", "Beinbeuger (liegend)", "Isolation"
    )

    fun isIsolationExercise(name: String): Boolean =
        isolationKeywords.any { name.contains(it, ignoreCase = true) }

    fun findConfigForExercise(exerciseName: String): Map<String, IntProgression>? {
        val exact = machineConfigs[exerciseName]
        if (exact != null) return exact
        return machineConfigs.entries.firstOrNull { (key, _) ->
            exerciseName.contains(key, ignoreCase = true)
        }?.value
    }
}

/**
 * Dual-Codec fuer Trainingsplan-Uebungen:
 * - Liest SOWOHL saubere JSON-Arrays (neues Standardformat, 1:1 kompatibel mit WebApp & Windows-Apps)
 *   ALS AUCH bestehende Legacy-Pipe/Semikolon-Strings ("Name|3 x 12 - 60kg[Sitz:4]{Notiz};") ohne Datenverlust.
 * - Schreibt ab sofort immer strukturiertes JSON, sodass Sonderzeichen wie '|', ';', '[' oder '{'
 *   in Uebungsnamen oder Notizen niemals mehr den Parser beschaedigen.
 */
object TrainingPlanCodec {

    private val gson = Gson()
    private val settingsRegex = Regex("\\[(.*?)\\]")
    private val noteRegex = Regex("\\{(.*?)\\}")
    private val setsRegex = Regex("(\\d+)\\s*x", RegexOption.IGNORE_CASE)
    private val repsRegex = Regex("x\\s*(\\d+(?:-\\d+)?)", RegexOption.IGNORE_CASE)
    private val weightRegex = Regex("-\\s*([\\d.,]+)\\s*kg", RegexOption.IGNORE_CASE)

    fun parseSettingsStringToMap(raw: String?): MutableMap<String, String> {
        val map = linkedMapOf<String, String>()
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return map
        val parts = clean.split("|", ";")
        for (part in parts) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val idx = trimmed.indexOf(':')
            if (idx > 0) {
                val k = trimmed.substring(0, idx).trim()
                val v = trimmed.substring(idx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) map[k] = v
            } else {
                map["Einstellung"] = trimmed
            }
        }
        return map
    }

    fun parseToItems(raw: String?): MutableList<PlanExerciseItem> {
        val input = raw?.trim().orEmpty()
        if (input.isEmpty()) return mutableListOf()

        // 1. Strukturiertes JSON-Array (neues Standardformat + WebApp-Format)
        if (input.startsWith("[")) {
            val parsedJson = runCatching { parseJsonArray(input) }.getOrNull()
            if (parsedJson != null) return parsedJson
        }

        // 2. Legacy Pipe/Semikolon-Format ("Name|3 x 12 - 60kg[Key:Val]{Note};")
        val items = mutableListOf<PlanExerciseItem>()
        for (segment in input.split(";")) {
            val trimmed = segment.trim()
            if (trimmed.isEmpty()) continue
            val name = trimmed.substringBefore("|").trim()
            if (name.isEmpty()) continue
            val rest = trimmed.substringAfter("|", "")
            val note = noteRegex.find(rest)?.groupValues?.get(1)?.trim().orEmpty()
            val restNoNote = rest.replace(noteRegex, "").trim()
            val settingsRaw = settingsRegex.find(restNoNote)?.groupValues?.get(1)?.trim().orEmpty()
            val statsPart = restNoNote.replace(settingsRegex, "").trim()

            val sets = setsRegex.find(statsPart)?.groupValues?.get(1) ?: "3"
            val reps = repsRegex.find(statsPart)?.groupValues?.get(1) ?: "12"
            val weight = (weightRegex.find(statsPart)?.groupValues?.get(1) ?: "0").replace(',', '.')

            items.add(
                PlanExerciseItem(
                    name = name,
                    sets = sets,
                    reps = reps,
                    weight = weight,
                    time = "60",
                    machineSettings = parseSettingsStringToMap(settingsRaw),
                    note = note
                )
            )
        }
        return items
    }

    fun parseToParsedExercises(raw: String?): List<ParsedExercise> =
        parseToItems(raw).map { it.toParsedExercise() }

    fun serializeToJson(items: List<PlanExerciseItem>): String {
        val arr = JsonArray()
        for (item in items) {
            if (item.name.isBlank()) continue
            val obj = JsonObject()
            obj.addProperty("name", item.name.trim())
            obj.addProperty("sets", item.sets.trim().ifBlank { "3" })
            obj.addProperty("reps", item.reps.trim().ifBlank { "12" })
            obj.addProperty("weight", item.weight.trim().replace(',', '.').ifBlank { "0" })
            obj.addProperty("time", item.time.trim().ifBlank { "0" })
            val compactSettings = item.formattedMachineSettings(" | ")
            obj.addProperty("settings", compactSettings)
            obj.addProperty("machineSettings", item.compactMachineSettingsKeyValue())
            val settingsObj = JsonObject()
            item.machineSettings.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank() && v != "Nicht vorhanden") {
                    settingsObj.addProperty(k.trim(), v.trim())
                }
            }
            if (settingsObj.size() > 0) {
                obj.add("machineSettingsMap", settingsObj)
            }
            obj.addProperty("note", item.note.trim())
            if (item.category.isNotBlank()) {
                obj.addProperty("category", item.category.trim())
            }
            arr.add(obj)
        }
        return gson.toJson(arr)
    }

    private fun parseJsonArray(jsonStr: String): MutableList<PlanExerciseItem>? {
        val elem: JsonElement = JsonParser.parseString(jsonStr)
        if (!elem.isJsonArray) return null
        val arr = elem.asJsonArray
        val out = mutableListOf<PlanExerciseItem>()
        for (itemEl in arr) {
            if (!itemEl.isJsonObject) continue
            val obj = itemEl.asJsonObject
            val name = obj.getStringSafe("name").ifBlank { obj.getStringSafe("originalName") }
            if (name.isBlank()) continue
            val sets = obj.getStringSafe("sets").ifBlank { "3" }
            val reps = obj.getStringSafe("reps").ifBlank { "12" }
            val weight = obj.getStringSafe("weight").replace(',', '.').ifBlank { "0" }
            val time = obj.getStringSafe("time").ifBlank { "60" }
            val note = obj.getStringSafe("note")
            val category = obj.getStringSafe("category")

            val settingsMap = linkedMapOf<String, String>()
            val mapEl = obj.get("machineSettingsMap")
            if (mapEl != null && mapEl.isJsonObject) {
                for ((k, v) in mapEl.asJsonObject.entrySet()) {
                    if (!v.isJsonNull) {
                        val sv = v.asString.trim()
                        if (k.isNotBlank() && sv.isNotBlank()) settingsMap[k.trim()] = sv
                    }
                }
            }
            if (settingsMap.isEmpty()) {
                val rawSettings = obj.getStringSafe("machineSettings").ifBlank { obj.getStringSafe("settings") }
                settingsMap.putAll(parseSettingsStringToMap(rawSettings))
            }

            out.add(
                PlanExerciseItem(
                    name = name,
                    sets = sets,
                    reps = reps,
                    weight = weight,
                    time = time,
                    machineSettings = settingsMap,
                    note = note,
                    category = category
                )
            )
        }
        return out
    }

    private fun JsonObject.getStringSafe(key: String): String {
        val el = get(key) ?: return ""
        if (el.isJsonNull) return ""
        return try {
            if (el.isJsonPrimitive) el.asString.trim() else ""
        } catch (_: Exception) {
            ""
        }
    }
}

data class PlanValidationHint(
    val severity: Int, // 0 = Info, 1 = Vorschlag, 2 = Warnung
    val title: String,
    val message: String
)

/**
 * Gemeinsame trainingswissenschaftliche & biomechanische Planpruefung
 * fuer manuellen Plan-Ersteller, Trainingsplan-Assistenten und CrownBot.
 */
object TrainingPlanValidator {

    fun validate(
        exercises: List<String>,
        location: String = "",
        userLevel: String = ""
    ): List<PlanValidationHint> {
        val hints = mutableListOf<PlanValidationHint>()
        if (exercises.isEmpty()) return hints

        val isBeginner = userLevel.contains("Anfänger", ignoreCase = true) ||
            userLevel.contains("Einsteiger", ignoreCase = true)
        if (exercises.size > 8 && isBeginner) {
            hints.add(
                PlanValidationHint(
                    severity = 1,
                    title = "Trainingsumfang",
                    message = "Mehr als 8 Übungen sind für Einsteiger oft zu viel. Fokus auf 5–6 Grundübungen bringt meist bessere Fortschritte."
                )
            )
        }

        val isHome = location.contains("Home", ignoreCase = true) ||
            location.contains("Zuhause", ignoreCase = true)
        if (isHome) {
            val studioEx = exercises.filter {
                it.contains("Matrix", ignoreCase = true) ||
                    it.contains("Gerät", ignoreCase = true) ||
                    it.contains("maschine", ignoreCase = true) ||
                    MachineSettingsCatalog.findConfigForExercise(it) != null
            }
            if (studioEx.isNotEmpty()) {
                val alternatives = studioEx.mapNotNull { ex ->
                    when {
                        ex.contains("Brustpresse", ignoreCase = true) -> "Liegestütze"
                        ex.contains("Latzug", ignoreCase = true) -> "Klimmzüge oder Kurzhantel-Rudern"
                        ex.contains("Beinpresse", ignoreCase = true) || ex.contains("Beinstrecker", ignoreCase = true) -> "Ausfallschritte oder Kniebeugen"
                        ex.contains("Schulterpresse", ignoreCase = true) -> "Pike Push-ups oder Kurzhantel-Schulterdrücken"
                        else -> null
                    }
                }.distinct()
                val altText = if (alternatives.isNotEmpty()) " Alternativen für zuhause: ${alternatives.joinToString(", ")}." else ""
                hints.add(
                    PlanValidationHint(
                        severity = 2,
                        title = "Ort vs. Geräte",
                        message = "Dein Plan enthält Studio-Geräte (${studioEx.take(2).joinToString(", ")}), ist aber für zuhause geplant.$altText"
                    )
                )
            }
        }

        val hasPushChest = exercises.any {
            it.contains("Bankdrücken", ignoreCase = true) ||
                it.contains("Brustpresse", ignoreCase = true) ||
                it.contains("Butterfly", ignoreCase = true)
        }
        val hasPullBack = exercises.any {
            it.contains("Rücken", ignoreCase = true) ||
                it.contains("Latzug", ignoreCase = true) ||
                it.contains("Rudern", ignoreCase = true) ||
                it.contains("Klimmz", ignoreCase = true)
        }
        if (hasPushChest && !hasPullBack && exercises.size >= 3) {
            hints.add(
                PlanValidationHint(
                    severity = 1,
                    title = "Push/Pull-Balance",
                    message = "Dein Plan enthält Brust-Übungen ohne Rücken-Gegenspieler. Ergänze z. B. Latzug oder Rudern für eine gesunde Schulterhaltung."
                )
            )
        }

        return hints
    }
}

/**
 * Gemeinsamer Plan-Builder-Kern fuer manuellen Ersteller, Assistenten & CrownBot.
 */
object TrainingPlanBuilder {

    fun suggestPlanName(muscles: List<String>, location: String): String {
        val musclePart = if (muscles.isNotEmpty()) muscles.joinToString(" & ") else "Mein Trainingsplan"
        val loc = location.trim()
        return if (loc.isNotEmpty()) "$musclePart ($loc)" else musclePart
    }

    fun buildEntity(
        name: String,
        category: String,
        exercises: List<PlanExerciseItem>,
        muscles: List<String> = emptyList(),
        location: String = "",
        description: String = "",
        creatorUid: String = "",
        creatorName: String = "Mitglied",
        warmupMinutes: Int = 5,
        cooldownMinutes: Int = 5,
        restBasicSeconds: Int = 120,
        restIsoSeconds: Int = 60,
        autoAdvanceEnabled: Boolean = false,
        weekdays: Collection<Int> = emptyList(),
        isCustom: Boolean = true,
        isSubscribed: Boolean = true
    ): TrainingPlanEntity {
        val gson = Gson()
        val publishDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN).format(Date())
        return TrainingPlanEntity(
            name = name.trim().ifBlank { suggestPlanName(muscles, location) },
            category = category.trim().ifBlank { "Benutzerdefiniert" },
            description = description.trim(),
            creatorUid = creatorUid,
            creatorName = creatorName.ifBlank { "Mitglied" },
            publishDate = publishDate,
            location = location.trim(),
            exercisesJson = TrainingPlanCodec.serializeToJson(exercises),
            musclesJson = if (muscles.isNotEmpty()) muscles.joinToString(", ") else "",
            warmupMinutes = warmupMinutes.coerceAtLeast(0),
            cooldownMinutes = cooldownMinutes.coerceAtLeast(0),
            restBasicSeconds = restBasicSeconds.coerceAtLeast(10),
            restIsoSeconds = restIsoSeconds.coerceAtLeast(10),
            restSeconds = restBasicSeconds.coerceAtLeast(10),
            isSubscribed = isSubscribed,
            isCustom = isCustom,
            autoAdvanceEnabled = autoAdvanceEnabled,
            weekdaysJson = gson.toJson(weekdays.distinct().sorted())
        )
    }
}
