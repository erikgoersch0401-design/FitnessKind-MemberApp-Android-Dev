package com.example.fitnesskindv6.ai

import com.example.fitnesskindv6.HealthConnectManager
import com.example.fitnesskindv6.RealHealthSnapshot
import com.example.fitnesskindv6.VitalMetricReading
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class VitalTargets(
    val heartRateBpm: Int = 75,
    val steps: Int = 10000,
    val caloriesKcal: Int = 2500,
    val sleepHours: Float = 8.0f,
    val hydrationLiters: Float = 2.5f,
    val weightKg: Float? = null,
    val weightMode: String = "Halten"
)

data class VitalLifestyleInsight(
    val metricKey: String,
    val metricLabel: String,
    val measuredDisplay: String,
    val sourceAndTime: String,
    val statusLabel: String,
    val statusColorHex: String,
    val lifestyleMeaning: String,
    val concreteTip: String,
    val syncLagMinutes: Long = 0L,
    val syncLagHint: String = ""
)

data class VitalCoachingReport(
    val headline: String,
    val summary: String,
    val insights: List<VitalLifestyleInsight>,
    val sourceLabel: String
)

object CrownBotVitalAdvisor {

    private val BERLIN_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    private val DATE_ISO_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.GERMANY)
    private const val SYNC_LAG_WARN_MINUTES = 45L

    fun formatLagDuration(minutes: Long): String {
        if (minutes < 60L) return "$minutes Min."
        val hrs = minutes / 60L
        val remMin = minutes % 60L
        return if (remMin > 0L) "$hrs Std. $remMin Min." else "$hrs Std."
    }

    fun computeSyncLagMinutes(reading: VitalMetricReading, snapshotDateIso: String, nowBerlin: ZonedDateTime): Long {
        val todayIso = nowBerlin.format(DATE_ISO_FMT)
        if (snapshotDateIso != todayIso) return 0L
        if (reading.measuredAtMillis <= 0L || reading.isFallbackLatest) return 0L
        val diffMillis = nowBerlin.toInstant().toEpochMilli() - reading.measuredAtMillis
        return (diffMillis / 60_000L).coerceAtLeast(0L)
    }

    fun formatMeasurementWindow(reading: VitalMetricReading): String {
        val endStr = CrownBotConnectionStore.formatBerlinTimeOnly(reading.measuredAtMillis)
        if (reading.isFallbackLatest) {
            return "Letzte Messung: ${CrownBotConnectionStore.formatBerlinTimestamp(reading.measuredAtMillis)}"
        }
        return if (reading.windowStartMillis > 0L && reading.measuredAtMillis > reading.windowStartMillis + 60_000L) {
            val startStr = CrownBotConnectionStore.formatBerlinTimeOnly(reading.windowStartMillis)
            "Zeitraum: $startStr bis $endStr"
        } else {
            "Letzte Messung: $endStr"
        }
    }

    /**
     * Erzeugt ausschließlich für tatsächlich vorliegende, echte Health-Connect-Werte
     * verständliche Lebensstil-Erklärungen und konkrete Tipps inklusive Tageszeit- & Sync-Einordnung.
     * Fehlende Werte werden nie erfunden.
     */
    fun buildReport(snapshot: RealHealthSnapshot, targets: VitalTargets = VitalTargets()): VitalCoachingReport {
        val nowBerlin = ZonedDateTime.now(BERLIN_ZONE)
        val orderedKeys = listOf(
            HealthConnectManager.KEY_HEART_RATE,
            HealthConnectManager.KEY_RESTING_HEART_RATE,
            HealthConnectManager.KEY_STEPS,
            HealthConnectManager.KEY_SLEEP,
            HealthConnectManager.KEY_HYDRATION,
            HealthConnectManager.KEY_CALORIES,
            HealthConnectManager.KEY_WEIGHT,
            HealthConnectManager.KEY_SPO2,
            HealthConnectManager.KEY_DISTANCE
        )

        val insights = mutableListOf<VitalLifestyleInsight>()
        for (key in orderedKeys) {
            val reading = snapshot.metrics[key] ?: continue
            insights.add(evaluateMetric(reading, targets, snapshot.dateIso, nowBerlin))
        }

        val syncTimeStr = CrownBotConnectionStore.formatBerlinTimestamp(snapshot.syncedAtMillis)
        val sourceApps = if (snapshot.detectedSources.isNotEmpty()) {
            snapshot.detectedSources.joinToString(", ")
        } else {
            "Health Connect"
        }

        if (insights.isEmpty()) {
            return VitalCoachingReport(
                headline = "Noch keine echten Messwerte fuer diesen Tag",
                summary = "CrownBot bewertet ausschliesslich echte Werte aus Health Connect. Sobald deine Uhr oder Fitness-App Messdaten uebertraegt, erhaeltst du hier fuer jeden vorhandenen Wert eine Lebensstil-Einordnung und persoenliche Tipps.",
                insights = emptyList(),
                sourceLabel = "Quelle: $sourceApps · Stand: $syncTimeStr"
            )
        }

        val optimalCount = insights.count { it.statusLabel == "Optimal" || it.statusLabel == "Gut" }
        val attentionItems = insights.filter { it.statusLabel == "Hinweis" || it.statusLabel == "Ausbaufaehig" }
        val staleItems = insights.filter { it.syncLagMinutes >= SYNC_LAG_WARN_MINUTES }

        val headline = "CrownBot Analyse fuer ${insights.size} echte Messwerte"
        val summary = buildString {
            append("$optimalCount von ${insights.size} vorhandenen Werten liegen im gruenen Bereich. ")
            if (attentionItems.isNotEmpty()) {
                val names = attentionItems.joinToString(", ") { it.metricLabel }
                append("Groesstes Potenzial heute bei: $names.")
            } else {
                append("Deine aktuellen Messwerte zeigen eine sehr stimmige Balance aus Bewegung, Erholung und Belastung.")
            }
            if (staleItems.isNotEmpty()) {
                val lagMetric = staleItems.maxByOrNull { it.syncLagMinutes }!!
                append(" Zeit-Hinweis: ${lagMetric.metricLabel} zuletzt von ${CrownBotConnectionStore.formatBerlinTimeOnly(snapshot.metrics[lagMetric.metricKey]?.measuredAtMillis ?: 0L)} (vor ${formatLagDuration(lagMetric.syncLagMinutes)}) uebertragen – falls deine Uhr mehr anzeigt, fehlt dort meist noch der Sync zu Health Connect.")
            }
        }

        return VitalCoachingReport(
            headline = headline,
            summary = summary,
            insights = insights,
            sourceLabel = "Quelle: $sourceApps · Abruf: $syncTimeStr · ${insights.size} echte Werte"
        )
    }

    fun buildChatPrompt(snapshot: RealHealthSnapshot, targets: VitalTargets = VitalTargets()): String {
        if (!snapshot.hasAnyRealData) {
            return "Ich habe aktuell noch keine echten Messwerte fuer heute in Health Connect. Erklaere mir kurz, welche Vitalwerte fuer einen gesunden Lebensstil am wichtigsten sind und wie ich sie sinnvoll nutze."
        }
        val nowBerlin = ZonedDateTime.now(BERLIN_ZONE)
        val nowStr = CrownBotConnectionStore.formatBerlinTimestamp(nowBerlin.toInstant().toEpochMilli())
        val report = buildReport(snapshot, targets)
        val lines = report.insights.joinToString("\n") {
            val lagNote = if (it.syncLagHint.isNotBlank()) " | ${it.syncLagHint}" else ""
            "- ${it.metricLabel}: ${it.measuredDisplay} (${it.sourceAndTime}, Einschaetzung: ${it.statusLabel}$lagNote)"
        }
        return buildString {
            append("Analysiere bitte meine echten Health-Connect-Vitalwerte fuer ${snapshot.dateIso} (aktuelle Uhrzeit Europe/Berlin: $nowStr; keine Werte dazuerfinden, beruecksichtige Tageszeit und letzte Messzeitpunkte):\n")
            append(lines)
            append("\n\nErklaere mir zu jedem vorhandenen Wert kurz, was er fuer meinen gesunden Lebensstil bedeutet, ordne ihn zeitlich ein (inkl. Hinweis falls ein Tracker-Sync aelter als 45 Min. ist) und gib mir konkrete, alltagstaugliche Tipps.")
        }
    }

    /**
     * Lokale, deterministische CrownBot-Antwort ohne Cloud (für LOCAL_DEVICE oder Fallback).
     */
    fun answerLocally(userPrompt: String, snapshot: RealHealthSnapshot?, localMemory: String): String {
        val low = userPrompt.lowercase(Locale.GERMAN)
        val asksAboutVitals = low.contains("vital") || low.contains("health") ||
            low.contains("puls") || low.contains("herz") || low.contains("schlaf") ||
            low.contains("schritt") || low.contains("trink") || low.contains("wasser") ||
            low.contains("kalor") || low.contains("gewicht") || low.contains("sauerstoff") ||
            low.contains("lebensstil") || low.contains("werte") || low.contains("sync") ||
            low.contains("differenz")

        if (asksAboutVitals && snapshot != null && snapshot.hasAnyRealData) {
            val report = buildReport(snapshot)
            return buildString {
                append("CrownBot (Lokal auf diesem Geraet) – ${report.headline}\n")
                append("${report.sourceLabel}\n\n")
                append("${report.summary}\n")
                for (item in report.insights) {
                    append("\n• ${item.metricLabel}: ${item.measuredDisplay} [${item.statusLabel}] (${item.sourceAndTime})\n")
                    append("  Bedeutung: ${item.lifestyleMeaning}\n")
                    append("  Tipp: ${item.concreteTip}\n")
                }
            }.trim()
        }

        if (asksAboutVitals && (snapshot == null || !snapshot.hasAnyRealData)) {
            return "CrownBot (Lokal): Fuer heute liegen aktuell noch keine echten Messwerte aus Health Connect vor. Verbinde Health Connect im Bereich Vitalwerte und synchronisiere deine Fitness-App, dann gebe ich dir direkt Tipps zu jedem echten Messwert."
        }

        if (low.contains("trainingsplan") || low.contains("training") || low.contains("muskel")) {
            return "CrownBot (Lokal): Fuer nachhaltige Fitness empfehle ich 2-3 Ganzkoerper- oder Split-Einheiten pro Woche mit progressiver Steigerung plus 1-2 Tage aktive Erholung. Nenne mir gerne deinen Trainingsort (Studio, Zuhause, Outdoor) und deine Wunsch-Muskelgruppen."
        }

        if (low.contains("ernaehr") || low.contains("essen") || low.contains("protein")) {
            return "CrownBot (Lokal): Ein gesunder Lebensstil kombiniert ausreichend Protein (ca. 1,4-2,0 g pro kg Koerpergewicht je nach Trainingsziel), viel Gemuese/Ballaststoffe und regelmaessiges Trinken ueber den Tag verteilt."
        }

        val memHint = if (localMemory.isNotBlank()) "\n\nLokales Gedaechtnis auf diesem Geraet aktiv." else ""
        return "CrownBot (Lokal auf diesem Geraet): Ich bin offline bereit fuer deine Fragen zu deinen echten Vitalwerten, einem gesunden Lebensstil, Regeneration, Ernaehrung und Trainingsplanung.$memHint"
    }

    private fun evaluateMetric(
        reading: VitalMetricReading,
        targets: VitalTargets,
        snapshotDateIso: String,
        nowBerlin: ZonedDateTime
    ): VitalLifestyleInsight {
        val windowText = formatMeasurementWindow(reading)
        val lagMin = computeSyncLagMinutes(reading, snapshotDateIso, nowBerlin)
        val syncLagHint = if (lagMin >= SYNC_LAG_WARN_MINUTES && reading.key in setOf(
                HealthConnectManager.KEY_STEPS,
                HealthConnectManager.KEY_CALORIES,
                HealthConnectManager.KEY_HEART_RATE,
                HealthConnectManager.KEY_DISTANCE
            )
        ) {
            "Tracker-Sync vor ${formatLagDuration(lagMin)} (Stand ${CrownBotConnectionStore.formatBerlinTimeOnly(reading.measuredAtMillis)})"
        } else ""

        val sourceAndTime = buildString {
            append("Quelle: ${reading.sourceApp}")
            if (reading.sourceBreakdown.isNotBlank()) {
                append(" (${reading.sourceBreakdown})")
            }
            append(" · $windowText")
            if (syncLagHint.isNotBlank()) {
                append(" · $syncLagHint")
            }
        }

        return when (reading.key) {
            HealthConnectManager.KEY_HEART_RATE -> {
                val bpm = reading.value.toInt()
                val (status, color, tip) = when {
                    bpm in 55..85 -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Dein Tagespuls liegt im sehr ausgeglichenen Bereich. Halte deine Mischung aus Alltagsbewegung und 2-3 Ausdauer- oder Kraftreizen pro Woche bei."
                    )
                    bpm < 55 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Ein niedriger Puls zeigt oft gute Ausdauerfitness. Falls du dich jedoch ungewohnt muede oder schwindelig fuehlst, goenne dir Ruhe und klaere es aerztlich ab."
                    )
                    bpm in 86..100 -> Triple(
                        "Aktiv",
                        "#F59E0B",
                        "Leicht erhoehter Tagesdurchschnitt – oft durch Training, Stress, Koffein oder wenig Schlaf. Plane heute 5-10 Minuten ruhige Nasenatmung und ausreichend Wasser ein."
                    )
                    else -> Triple(
                        "Hinweis",
                        "#EF4444",
                        "Deutlich erhoehter Puls (${bpm} BPM). Reduziere heute intensive Spitzenbelastung, trinke ausreichend und beobachte, ob der Wert in Ruhe wieder sinkt."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Der Herzschlag zeigt, wie stark dein Herz-Kreislauf-System im Alltag und Training arbeitet. Ein ruhiger, stabiler Puls steht langfristig fuer bessere Regeneration, Belastbarkeit und Herzgesundheit.",
                    concreteTip = tip,
                    syncLagMinutes = lagMin,
                    syncLagHint = syncLagHint
                )
            }

            HealthConnectManager.KEY_RESTING_HEART_RATE -> {
                val rhr = reading.value.toInt()
                val (status, color, tip) = when {
                    rhr in 48..68 -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Starker Ruhepuls! Dein Herz arbeitet effizient und dein Koerper wirkt gut erholt – gute Grundlage fuer produktives Training."
                    )
                    rhr in 69..80 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Solider Normalbereich. Mit 2-3 lockeren Zone-2-Ausdauereinheiten pro Woche (z. B. zuegiges Gehen, Radfahren) laesst sich der Ruhepuls langfristig weiter senken."
                    )
                    rhr < 48 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Sehr niedriger Ruhepuls, typisch bei trainierten Ausdauersportlern. Achte bei Schwindel oder Erschoepfung auf Erholung."
                    )
                    else -> Triple(
                        "Hinweis",
                        "#F59E0B",
                        "Erhoehter Ruhepuls kann auf Stress, Schlafdefizit, Fluessigkeitsmangel oder beginnende Infekte hindeuten. Heute lieber locker regenerieren statt Maximaltraining."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Der Ruhepuls ist einer der zuverlaessigsten Indikatoren fuer deine Herz-Kreislauf-Fitness und dein Stress- bzw. Regenerationsniveau.",
                    concreteTip = tip
                )
            }

            HealthConnectManager.KEY_STEPS -> {
                val steps = reading.value.toInt()
                val goal = targets.steps.coerceAtLeast(1000)
                val pct = (steps * 100) / goal
                val todayIso = nowBerlin.format(DATE_ISO_FMT)
                val isToday = snapshotDateIso == todayIso
                val hourFloat = nowBerlin.hour + (nowBerlin.minute / 60.0)
                // Erwarteter Tagesfortschritt zwischen 07:00 und 22:00 Uhr
                val expectedFraction = if (!isToday) 1.0 else ((hourFloat - 7.0) / 15.0).coerceIn(0.10, 1.0)
                val expectedByNow = (goal * expectedFraction).toInt()
                val timeNote = if (isToday && hourFloat < 21.5) {
                    " (Uhrzeit-Soll aktuell ca. ${String.format(Locale.GERMAN, "%,d", expectedByNow)} Schritte)"
                } else ""
                val lagExplanation = if (lagMin >= SYNC_LAG_WARN_MINUTES) {
                    " Hinweis zur moeglichen Schritt-Differenz: Letzte uebertragene Messung in Health Connect war um ${CrownBotConnectionStore.formatBerlinTimeOnly(reading.measuredAtMillis)} (vor ${formatLagDuration(lagMin)}). Oeffne kurz ${reading.sourceApp}, damit aktuelle Uhr-Schritte nachsynchronisiert werden."
                } else ""

                val (status, color, baseTip) = when {
                    steps >= goal -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Stark – dein Tagesziel von ${String.format(Locale.GERMAN, "%,d", goal)} Schritten ist erreicht ($pct %). Lockere Dehnung fuer Waden und Huefte rundet den aktiven Tag perfekt ab."
                    )
                    isToday && steps >= (expectedByNow * 0.85).toInt() -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Zeitlich voll im Plan: $pct % vom Tagesziel$timeNote. Bleibe bei kleinen Bewegungspausen, dann erreichst du dein Ziel entspannt."
                    )
                    steps >= (goal * 0.7).toInt() -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Du bist bei $pct % deines Ziels$timeNote. Ein zuegiger 15-Minuten-Spaziergang bringt noch ca. 1.500-2.000 Schritte und foerdert die Verdauung."
                    )
                    steps >= 4000 -> Triple(
                        "Ausbaufaehig",
                        "#F59E0B",
                        "Guter Grundstock ($pct % vom Ziel$timeNote), aber noch Luft nach oben: Nutze Treppen, stehe jede Stunde 3 Minuten auf oder plane eine kurze Runde ein."
                    )
                    else -> Triple(
                        "Ausbaufaehig",
                        "#F59E0B",
                        "Bisher wenig Alltagsbewegung (${String.format(Locale.GERMAN, "%,d", steps)} Schritte$timeNote). Schon zwei kurze 10-Minuten-Spaziergaenge senken den Blutzuckerspiegel nach Mahlzeiten deutlich."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Taegliche Schritte repraesentieren deine Alltagsbewegung (NEAT). Regelmaessiges Gehen staerkt Stoffwechsel, Gelenke, Kreislauf und mentale Ausgeglichenheit – auch an trainingsfreien Tagen.",
                    concreteTip = baseTip + lagExplanation,
                    syncLagMinutes = lagMin,
                    syncLagHint = syncLagHint
                )
            }

            HealthConnectManager.KEY_SLEEP -> {
                val hours = reading.value
                val (status, color, tip) = when {
                    hours in 7.0..9.2 -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Ideale Schlafdauer fuer Hormonbalance, Muskelreparatur und Konzentration. Halte moeglichst feste Aufstehzeiten bei, um diesen Rhythmus zu stabilisieren."
                    )
                    hours in 6.0..6.99 -> Triple(
                        "Ausbaufaehig",
                        "#F59E0B",
                        "Knapp unter der optimalen 7-9 Stunden Zone. Plane heute Abend 30 Minuten frueher Bildschirm-Pause ein, damit dein Nervensystem voll regenerieren kann."
                    )
                    hours < 6.0 -> Triple(
                        "Hinweis",
                        "#EF4444",
                        "Deutliches Schlafdefizit (${String.format(Locale.GERMAN, "%.1f", hours)} h). Reduziere heute Maximalgewichte, vermeide Koffein nach 14 Uhr und priorisiere heute Nacht Erholung."
                    )
                    else -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Sehr lange Schlafdauer – das spricht oft fuer hohen Erholungsbedarf nach intensiver Woche. Starte mit Tageslicht und Bewegung aktiv in den Tag."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Im Schlaf finden Muskelregeneration, Immunsystem-Staerkueng, Gedaechtniskonsolidierung und die Steuerung von Hunger- und Stresshormonen statt.",
                    concreteTip = tip
                )
            }

            HealthConnectManager.KEY_HYDRATION -> {
                val liters = reading.value
                val goal = targets.hydrationLiters.toDouble().coerceAtLeast(1.5)
                val (status, color, tip) = when {
                    liters >= goal -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Super Fluessigkeitsversorgung (${String.format(Locale.GERMAN, "%.2f", liters)} L). Bei schweisstreibendem Training ergaenze bei Bedarf eine Prise Elektrolyte."
                    )
                    liters >= goal * 0.65 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Guter Zwischenstand – trinke zu den verbleibenden Mahlzeiten jeweils ein grosses Glas Wasser (0,3-0,4 L), um dein Ziel entspannt zu erreichen."
                    )
                    else -> Triple(
                        "Ausbaufaehig",
                        "#F59E0B",
                        "Bisher wenig dokumentierte Fluessigkeit. Schon leichtes Defizit senkt Kraft, Ausdauer und Fokus – stelle dir jetzt direkt 0,5 L Wasser griffbereit hin."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Ausreichende Hydration haelt Blutvolumen, Waermeregulation, Gelenkschmierung, Naehrstofftransport und kognitive Leistung stabil.",
                    concreteTip = tip
                )
            }

            HealthConnectManager.KEY_CALORIES -> {
                val kcal = reading.value.toInt()
                val goal = targets.caloriesKcal.coerceAtLeast(1200)
                val pct = (kcal * 100) / goal
                val (status, color, tip) = when {
                    pct >= 80 -> Triple(
                        "Aktiv",
                        "#22C55E",
                        "Hoher Energieumsatz ($kcal kcal, $pct % vom Tagesziel). Achte nach dem Training auf ausreichend Protein und komplexe Kohlenhydrate fuer optimale Regeneration."
                    )
                    pct >= 45 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Solider Umsatzverlauf fuer den Tag. Stimme deine Mahlzeiten auf dein Ziel ab – bei Muskelaufbau leicht proteinbetont, bei Fettabbau auf Saettigung durch Gemuese und Eiweiss achten."
                    )
                    else -> Triple(
                        "Aktiv",
                        "#38BDF8",
                        "Aktuell ${kcal} kcal erfasst. Falls du heute ein Workout planst, liefert ein kleiner Snack 60-90 Minuten vorher saubere Energie."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Der Kalorienverbrauch zeigt deinen Energieumsatz aus Grundumsatz und Aktivitaet. Im Verhaeltnis zur Energiezufuhr steuert er Koerperzusammensetzung und Trainingsenergie.",
                    concreteTip = tip,
                    syncLagMinutes = lagMin,
                    syncLagHint = syncLagHint
                )
            }

            HealthConnectManager.KEY_WEIGHT -> {
                val kg = reading.value
                val tip = when (targets.weightMode) {
                    "Abnehmen" -> "Bewerte dein Gewicht (${String.format(Locale.GERMAN, "%.1f", kg)} kg) immer im 7-Tage-Trend statt ueber Einzelschwankungen durch Wasser oder Salz. Proteinreich essen + moderate Schritte sichern Muskelerhalt."
                    "Aufbau" -> "Fuer sauberen Muskelaufbau zaehlt ein langsamer, stetiger Aufwaertstrend kombiniert mit progressivem Krafttraining und 1,6-2,0 g Protein/kg."
                    else -> "Regelmaessiges Wiegen unter aehnlichen Bedingungen (morgens nach dem Aufstehen) hilft dir, deinen stabilen Wohlfuehlbereich langfristig im Blick zu behalten."
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = "Gut",
                    statusColorHex = "#38BDF8",
                    lifestyleMeaning = "Das Koerpergewicht ist ein langfristiger Trendwert fuer deine Energiebilanz. Kurzfristige Schwankungen von 0,5-1,5 kg sind meist normale Wasser- und Glykogenspeicher.",
                    concreteTip = tip
                )
            }

            HealthConnectManager.KEY_SPO2 -> {
                val pct = reading.value
                val (status, color, tip) = when {
                    pct >= 95.0 -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Deine Sauerstoffsattigung liegt im normalen gesunden Bereich (95-100 %). Frische Luft und regelmaessiges Ausdauertraining unterstuetzen die Lungenfunktion optimal."
                    )
                    pct >= 92.0 -> Triple(
                        "Hinweis",
                        "#F59E0B",
                        "Etwas unter 95 % – pruefe zuerst den festen Sitz deiner Uhr und miss in Ruhe erneut. Bei anhaltend niedrigen Werten oder Atemnot bitte aerztlich abklaeren."
                    )
                    else -> Triple(
                        "Hinweis",
                        "#EF4444",
                        "Niedriger Messwert (${String.format(Locale.GERMAN, "%.1f", pct)} %). Bitte Messung in Ruhe wiederholen und bei Beschwerden oder wiederholt < 92 % aerztlichen Rat einholen."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Die Blutsauerstoffsattigung (SpO2) zeigt, wie effektiv deine roten Blutkoerperchen Sauerstoff aus der Lunge in Muskeln und Organe transportieren.",
                    concreteTip = tip
                )
            }

            HealthConnectManager.KEY_DISTANCE -> {
                val km = reading.value
                val (status, color, tip) = when {
                    km >= 6.0 -> Triple(
                        "Optimal",
                        "#22C55E",
                        "Tolle Tagesdistanz (${String.format(Locale.GERMAN, "%.2f", km)} km)! Achte auf gutes Schuhwerk und kurze Mobilitaet fuer Huefte und Sprunggelenke."
                    )
                    km >= 2.5 -> Triple(
                        "Gut",
                        "#38BDF8",
                        "Solide zurueckgelegte Strecke – regelmaessige Strecken ueber den Tag halten Kreislauf und Beinmuskulatur geschmeidig."
                    )
                    else -> Triple(
                        "Ausbaufaehig",
                        "#F59E0B",
                        "Noch kompakte Tagesstrecke. Schon 1-2 km zuegiges Gehen an der frischen Luft verbessern Stimmung, Durchblutung und Schlafqualitaet."
                    )
                }
                VitalLifestyleInsight(
                    metricKey = reading.key,
                    metricLabel = reading.label,
                    measuredDisplay = reading.formattedValue,
                    sourceAndTime = sourceAndTime,
                    statusLabel = status,
                    statusColorHex = color,
                    lifestyleMeaning = "Die zurueckgelegte Distanz zeigt dein aktives Bewegungsvolumen aus Gehen, Laufen oder Ausdauereinheiten und staerkt nachhaltig deine Grundausdauer.",
                    concreteTip = tip,
                    syncLagMinutes = lagMin,
                    syncLagHint = syncLagHint
                )
            }

            else -> VitalLifestyleInsight(
                metricKey = reading.key,
                metricLabel = reading.label,
                measuredDisplay = reading.formattedValue,
                sourceAndTime = sourceAndTime,
                statusLabel = "Aktiv",
                statusColorHex = "#38BDF8",
                lifestyleMeaning = "Echter Messwert aus Health Connect zur Beobachtung deines taeglichen Gesundheits- und Aktivitaetsverlaufs.",
                concreteTip = "Beobachte diesen Wert ueber mehrere Tage im Trend, um echte Muster fuer Training und Erholung zu erkennen."
            )
        }
    }
}
