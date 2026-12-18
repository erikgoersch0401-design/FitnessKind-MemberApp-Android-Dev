package com.example.fitnesskindv6

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.reflect.KClass

data class VitalMetricReading(
    val key: String,
    val label: String,
    val value: Double,
    val formattedValue: String,
    val unit: String,
    val sourceApp: String,
    val measuredAtMillis: Long,
    val isFallbackLatest: Boolean = false,
    val windowStartMillis: Long = 0L,
    val sourceBreakdown: String = ""
)

data class RealHealthSnapshot(
    val dateIso: String,
    val syncedAtMillis: Long,
    val grantedPermissions: Set<String>,
    val metrics: Map<String, VitalMetricReading>,
    val detectedSources: List<String>,
    val errorMessage: String? = null
) {
    val hasAnyRealData: Boolean get() = metrics.isNotEmpty()
}

class HealthConnectManager(private val context: Context) {

    companion object {
        const val KEY_HEART_RATE = "heart_rate"
        const val KEY_RESTING_HEART_RATE = "resting_heart_rate"
        const val KEY_WEIGHT = "weight"
        const val KEY_CALORIES = "calories"
        const val KEY_SLEEP = "sleep"
        const val KEY_STEPS = "steps"
        const val KEY_HYDRATION = "hydration"
        const val KEY_SPO2 = "spo2"
        const val KEY_DISTANCE = "distance"

        private val BERLIN_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
        private val DATE_ISO_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.GERMANY)

        fun resolveOriginDisplayName(packageName: String?): String {
            if (packageName.isNullOrBlank()) return "Health Connect"
            return when {
                packageName.contains("shealth", ignoreCase = true) -> "Samsung Health"
                packageName.contains("apps.fitness", ignoreCase = true) -> "Google Fit"
                packageName.contains("fitbit", ignoreCase = true) -> "Fitbit"
                packageName.contains("garmin", ignoreCase = true) -> "Garmin Connect"
                packageName.contains("strava", ignoreCase = true) -> "Strava"
                packageName.contains("polar", ignoreCase = true) -> "Polar Flow"
                packageName.contains("huawei", ignoreCase = true) -> "Huawei Health"
                packageName.contains("xiaomi", ignoreCase = true) || packageName.contains("zepp", ignoreCase = true) -> "Zepp / Mi Fitness"
                packageName.contains("withings", ignoreCase = true) -> "Withings"
                packageName.contains("whoop", ignoreCase = true) -> "WHOOP"
                packageName.contains("oura", ignoreCase = true) -> "Oura"
                packageName.contains("healthdata", ignoreCase = true) || packageName.contains("healthconnect", ignoreCase = true) -> "Health Connect"
                else -> packageName.substringAfterLast('.').replaceFirstChar {
                    if (it.isLowerCase()) it.titlecase(Locale.GERMAN) else it.toString()
                }.ifBlank { "Health Connect" }
            }
        }
    }

    private val healthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    val permissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class)
    )

    suspend fun getGrantedPermissions(): Set<String> {
        return try {
            healthConnectClient.permissionController.getGrantedPermissions()
        } catch (_: Exception) {
            emptySet()
        }
    }

    suspend fun hasAllPermissions(): Boolean {
        val granted = getGrantedPermissions()
        return granted.containsAll(permissions)
    }

    suspend fun hasAnyPermission(): Boolean {
        return getGrantedPermissions().isNotEmpty()
    }

    private suspend fun <T : Record> readAllRecordsPaged(
        recordType: KClass<T>,
        timeRangeFilter: TimeRangeFilter,
        maxPages: Int = 20
    ): List<T> {
        val all = mutableListOf<T>()
        var pageToken: String? = null
        var pages = 0
        do {
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = timeRangeFilter,
                    pageToken = pageToken
                )
            )
            all.addAll(response.records)
            pageToken = response.pageToken
            pages++
        } while (!pageToken.isNullOrBlank() && pages < maxPages)
        return all
    }

    /**
     * Liest ausschließlich echte, vorhandene Messwerte aus Health Connect für den gewählten Tag.
     * Fehlende oder 0-Werte werden NICHT erzeugt oder simuliert und fehlen vollständig in [RealHealthSnapshot.metrics].
     */
    suspend fun readRealSnapshotForDay(date: ZonedDateTime): RealHealthSnapshot {
        val syncedAt = System.currentTimeMillis()
        val targetDate = date.withZoneSameInstant(BERLIN_ZONE).truncatedTo(ChronoUnit.DAYS)
        val dateIso = targetDate.format(DATE_ISO_FMT)
        val startLocal: LocalDateTime = targetDate.toLocalDate().atStartOfDay()
        val endLocal: LocalDateTime = startLocal.plusDays(1)
        val startOfDay = targetDate.toInstant()
        val endOfDay = targetDate.plusDays(1).toInstant()
        val localDayFilter = TimeRangeFilter.between(startLocal, endLocal)
        val instantDayFilter = TimeRangeFilter.between(startOfDay, endOfDay)
        val isToday = targetDate.isEqual(ZonedDateTime.now(BERLIN_ZONE).truncatedTo(ChronoUnit.DAYS))

        val granted = try {
            healthConnectClient.permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            return RealHealthSnapshot(
                dateIso = dateIso,
                syncedAtMillis = syncedAt,
                grantedPermissions = emptySet(),
                metrics = emptyMap(),
                detectedSources = emptyList(),
                errorMessage = "Health Connect Berechtigungen konnten nicht gelesen werden: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }

        if (granted.isEmpty()) {
            return RealHealthSnapshot(
                dateIso = dateIso,
                syncedAtMillis = syncedAt,
                grantedPermissions = emptySet(),
                metrics = emptyMap(),
                detectedSources = emptyList(),
                errorMessage = "Keine aktiven Leseberechtigungen in Health Connect erteilt."
            )
        }

        val metrics = linkedMapOf<String, VitalMetricReading>()
        val sources = linkedSetOf<String>()
        val errors = mutableListOf<String>()

        fun hasPerm(cls: KClass<out Record>): Boolean =
            granted.contains(HealthPermission.getReadPermission(cls))

        // 1. Herzschlag (echte Samples, vollstaendig paginiert)
        if (hasPerm(HeartRateRecord::class)) {
            try {
                val hrRecords = readAllRecordsPaged(HeartRateRecord::class, instantDayFilter)
                val samples = hrRecords.flatMap { rec ->
                    val origin = resolveOriginDisplayName(rec.metadata.dataOrigin.packageName)
                    rec.samples.map { Triple(it.beatsPerMinute, it.time.toEpochMilli(), origin) }
                }.filter { it.first > 0L }

                if (samples.isNotEmpty()) {
                    val avgBpm = (samples.sumOf { it.first } / samples.size.toDouble())
                    val earliest = samples.minByOrNull { it.second }!!
                    val latest = samples.maxByOrNull { it.second }!!
                    val uniqueSources = samples.map { it.third }.distinct()
                    uniqueSources.forEach { sources.add(it) }
                    metrics[KEY_HEART_RATE] = VitalMetricReading(
                        key = KEY_HEART_RATE,
                        label = "Herzschlag",
                        value = avgBpm,
                        formattedValue = "${avgBpm.toInt()} BPM",
                        unit = "BPM",
                        sourceApp = latest.third,
                        measuredAtMillis = latest.second,
                        windowStartMillis = earliest.second,
                        sourceBreakdown = "${samples.size} Messpunkte (${uniqueSources.joinToString(", ")})"
                    )
                }
            } catch (e: Exception) {
                errors.add("Herzschlag: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 2. Ruhepuls (echte Records)
        if (hasPerm(RestingHeartRateRecord::class)) {
            try {
                val readResp = healthConnectClient.readRecords(
                    ReadRecordsRequest(
                        recordType = RestingHeartRateRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                val latestRec = readResp.records.filter { it.beatsPerMinute > 0L }.maxByOrNull { it.time }
                if (latestRec != null) {
                    val origin = resolveOriginDisplayName(latestRec.metadata.dataOrigin.packageName)
                    sources.add(origin)
                    metrics[KEY_RESTING_HEART_RATE] = VitalMetricReading(
                        key = KEY_RESTING_HEART_RATE,
                        label = "Ruhepuls",
                        value = latestRec.beatsPerMinute.toDouble(),
                        formattedValue = "${latestRec.beatsPerMinute} BPM",
                        unit = "BPM",
                        sourceApp = origin,
                        measuredAtMillis = latestRec.time.toEpochMilli()
                    )
                }
            } catch (_: Exception) {
                // Optionale Metrik: bei Nichtverfügbarkeit nicht anzeigen
            }
        }

        // 3. Gewicht (echter Tageswert oder nur für Heute letzter realer Wert <= 30 Tage – KEINE Simulation)
        if (hasPerm(WeightRecord::class)) {
            try {
                val dayResp = healthConnectClient.readRecords(
                    ReadRecordsRequest(
                        recordType = WeightRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                val dayRec = dayResp.records.filter { it.weight.inKilograms > 0.0 }.maxByOrNull { it.time }
                val effectiveRec: Pair<WeightRecord, Boolean>? = when {
                    dayRec != null -> dayRec to false
                    isToday -> {
                        val recentResp = healthConnectClient.readRecords(
                            ReadRecordsRequest(
                                recordType = WeightRecord::class,
                                timeRangeFilter = TimeRangeFilter.between(
                                    Instant.now().minus(30, ChronoUnit.DAYS),
                                    Instant.now()
                                )
                            )
                        )
                        recentResp.records.filter { it.weight.inKilograms > 0.0 }.maxByOrNull { it.time }?.let { it to true }
                    }
                    else -> null
                }
                if (effectiveRec != null) {
                    val (rec, isFallback) = effectiveRec
                    val kg = rec.weight.inKilograms
                    val origin = resolveOriginDisplayName(rec.metadata.dataOrigin.packageName)
                    sources.add(origin)
                    metrics[KEY_WEIGHT] = VitalMetricReading(
                        key = KEY_WEIGHT,
                        label = "Gewicht",
                        value = kg,
                        formattedValue = String.format(Locale.GERMAN, "%.1f kg", kg),
                        unit = "kg",
                        sourceApp = origin,
                        measuredAtMillis = rec.time.toEpochMilli(),
                        isFallbackLatest = isFallback
                    )
                }
            } catch (e: Exception) {
                errors.add("Gewicht: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 4. Kalorien (Total ODER Active + Basal – vollstaendig paginiert, nur echter Wert > 0)
        val hasTotalCalPerm = hasPerm(TotalCaloriesBurnedRecord::class)
        val hasActiveCalPerm = hasPerm(ActiveCaloriesBurnedRecord::class)
        val hasBasalCalPerm = hasPerm(BasalMetabolicRateRecord::class)
        if (hasTotalCalPerm || hasActiveCalPerm || hasBasalCalPerm) {
            try {
                var kcalTotal = 0.0
                var calSource = "Health Connect"
                var calStart = 0L
                var calTime = syncedAt

                if (hasTotalCalPerm) {
                    val aggTotal = runCatching {
                        healthConnectClient.aggregate(
                            AggregateRequest(
                                metrics = setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL),
                                timeRangeFilter = localDayFilter
                            )
                        )[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories ?: 0.0
                    }.getOrDefault(0.0)

                    val recs = runCatching {
                        readAllRecordsPaged(TotalCaloriesBurnedRecord::class, localDayFilter)
                    }.getOrDefault(emptyList())

                    val recSum = recs.sumOf { it.energy.inKilocalories }
                    kcalTotal = if (aggTotal > 0.0) aggTotal else recSum
                    recs.minByOrNull { it.startTime }?.let { calStart = it.startTime.toEpochMilli() }
                    recs.maxByOrNull { it.endTime }?.let {
                        calSource = resolveOriginDisplayName(it.metadata.dataOrigin.packageName)
                        calTime = it.endTime.toEpochMilli()
                    }
                }

                if (kcalTotal <= 0.0) {
                    var activeSum = 0.0
                    var basalSum = 0.0
                    if (hasActiveCalPerm) {
                        val activeRecs = runCatching {
                            readAllRecordsPaged(ActiveCaloriesBurnedRecord::class, localDayFilter)
                        }.getOrDefault(emptyList())
                        activeSum = activeRecs.sumOf { it.energy.inKilocalories }
                        activeRecs.minByOrNull { it.startTime }?.let { calStart = it.startTime.toEpochMilli() }
                        activeRecs.maxByOrNull { it.endTime }?.let {
                            calSource = resolveOriginDisplayName(it.metadata.dataOrigin.packageName)
                            calTime = it.endTime.toEpochMilli()
                        }
                    }
                    if (hasBasalCalPerm) {
                        basalSum = runCatching {
                            healthConnectClient.aggregate(
                                AggregateRequest(
                                    metrics = setOf(BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL),
                                    timeRangeFilter = localDayFilter
                                )
                            )[BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL]?.inKilocalories ?: 0.0
                        }.getOrDefault(0.0)
                    }
                    kcalTotal = activeSum + basalSum
                }

                if (kcalTotal >= 1.0) {
                    sources.add(calSource)
                    metrics[KEY_CALORIES] = VitalMetricReading(
                        key = KEY_CALORIES,
                        label = "Kalorien",
                        value = kcalTotal,
                        formattedValue = "${kcalTotal.toInt()} kcal",
                        unit = "kcal",
                        sourceApp = calSource,
                        measuredAtMillis = calTime,
                        windowStartMillis = calStart
                    )
                }
            } catch (e: Exception) {
                errors.add("Kalorien: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 5. Schlaf (echte SleepSessionRecords)
        if (hasPerm(SleepSessionRecord::class)) {
            try {
                val searchStart = startOfDay.minus(1, ChronoUnit.DAYS)
                val sleepRecords = readAllRecordsPaged(
                    SleepSessionRecord::class,
                    TimeRangeFilter.between(searchStart, endOfDay)
                )
                var totalMillis = 0L
                var earliestStart = Long.MAX_VALUE
                var latestEnd = 0L
                var sleepOrigin = "Health Connect"

                for (record in sleepRecords) {
                    val overlapStart = if (record.startTime.isBefore(startOfDay)) startOfDay else record.startTime
                    val overlapEnd = if (record.endTime.isAfter(endOfDay)) endOfDay else record.endTime
                    if (overlapStart.isBefore(overlapEnd)) {
                        totalMillis += Duration.between(overlapStart, overlapEnd).toMillis()
                        val stMs = record.startTime.toEpochMilli()
                        if (stMs < earliestStart) earliestStart = stMs
                        if (record.endTime.toEpochMilli() >= latestEnd) {
                            latestEnd = record.endTime.toEpochMilli()
                            sleepOrigin = resolveOriginDisplayName(record.metadata.dataOrigin.packageName)
                        }
                    }
                }
                val hours = totalMillis / (1000.0 * 60.0 * 60.0)
                if (hours >= 0.05) {
                    sources.add(sleepOrigin)
                    metrics[KEY_SLEEP] = VitalMetricReading(
                        key = KEY_SLEEP,
                        label = "Schlaf",
                        value = hours,
                        formattedValue = String.format(Locale.GERMAN, "%.1f h", hours),
                        unit = "h",
                        sourceApp = sleepOrigin,
                        measuredAtMillis = if (latestEnd > 0L) latestEnd else syncedAt,
                        windowStartMillis = if (earliestStart < Long.MAX_VALUE) earliestStart else 0L
                    )
                }
            } catch (e: Exception) {
                errors.add("Schlaf: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 6. Schritte (LocalDateTime-Tagesgrenzen + vollstaendige Paginierung + Quellen-Aufschluesselung)
        if (hasPerm(StepsRecord::class)) {
            try {
                val aggSteps = runCatching {
                    healthConnectClient.aggregate(
                        AggregateRequest(
                            metrics = setOf(StepsRecord.COUNT_TOTAL),
                            timeRangeFilter = localDayFilter
                        )
                    )[StepsRecord.COUNT_TOTAL] ?: 0L
                }.getOrDefault(0L)

                val stepRecs = runCatching {
                    readAllRecordsPaged(StepsRecord::class, localDayFilter)
                }.getOrDefault(emptyList())

                val bySource = linkedMapOf<String, Long>()
                for (rec in stepRecs) {
                    val src = resolveOriginDisplayName(rec.metadata.dataOrigin.packageName)
                    bySource[src] = (bySource[src] ?: 0L) + rec.count
                }
                val maxSingleSourceSum = bySource.values.maxOrNull() ?: 0L
                val totalSteps = when {
                    aggSteps > 0L -> aggSteps
                    maxSingleSourceSum > 0L -> maxSingleSourceSum
                    else -> stepRecs.sumOf { it.count }
                }

                if (totalSteps > 0L) {
                    val earliestRec = stepRecs.minByOrNull { it.startTime }
                    val latestRec = stepRecs.maxByOrNull { it.endTime }
                    val origin = resolveOriginDisplayName(latestRec?.metadata?.dataOrigin?.packageName)
                    val measuredAt = latestRec?.endTime?.toEpochMilli() ?: syncedAt
                    val windowStart = earliestRec?.startTime?.toEpochMilli() ?: 0L
                    bySource.keys.forEach { sources.add(it) }
                    if (bySource.isEmpty()) sources.add(origin)

                    val breakdownStr = if (bySource.isNotEmpty()) {
                        bySource.entries.joinToString(" · ") { (k, v) ->
                            "$k: ${String.format(Locale.GERMAN, "%,d", v)}"
                        }
                    } else ""

                    metrics[KEY_STEPS] = VitalMetricReading(
                        key = KEY_STEPS,
                        label = "Schritte",
                        value = totalSteps.toDouble(),
                        formattedValue = String.format(Locale.GERMAN, "%,d", totalSteps),
                        unit = "Schritte",
                        sourceApp = origin,
                        measuredAtMillis = measuredAt,
                        windowStartMillis = windowStart,
                        sourceBreakdown = breakdownStr
                    )
                }
            } catch (e: Exception) {
                errors.add("Schritte: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 7. Trinken / Hydration (vollstaendig paginiert, echte Liter > 0)
        if (hasPerm(HydrationRecord::class)) {
            try {
                val aggHydration = runCatching {
                    healthConnectClient.aggregate(
                        AggregateRequest(
                            metrics = setOf(HydrationRecord.VOLUME_TOTAL),
                            timeRangeFilter = localDayFilter
                        )
                    )[HydrationRecord.VOLUME_TOTAL]?.inLiters ?: 0.0
                }.getOrDefault(0.0)

                val hydRecs = runCatching {
                    readAllRecordsPaged(HydrationRecord::class, localDayFilter)
                }.getOrDefault(emptyList())

                val liters = if (aggHydration > 0.0) aggHydration else hydRecs.sumOf { it.volume.inLiters }
                if (liters >= 0.05) {
                    val earliestRec = hydRecs.minByOrNull { it.startTime }
                    val latestRec = hydRecs.maxByOrNull { it.endTime }
                    val origin = resolveOriginDisplayName(latestRec?.metadata?.dataOrigin?.packageName)
                    val measuredAt = latestRec?.endTime?.toEpochMilli() ?: syncedAt
                    sources.add(origin)
                    metrics[KEY_HYDRATION] = VitalMetricReading(
                        key = KEY_HYDRATION,
                        label = "Trinken",
                        value = liters,
                        formattedValue = String.format(Locale.GERMAN, "%.2f L", liters),
                        unit = "L",
                        sourceApp = origin,
                        measuredAtMillis = measuredAt,
                        windowStartMillis = earliestRec?.startTime?.toEpochMilli() ?: 0L
                    )
                }
            } catch (e: Exception) {
                errors.add("Trinken: ${e.localizedMessage ?: "Lesefehler"}")
            }
        }

        // 8. Blutsauerstoff SpO2 (nur falls echte Messwerte vorliegen)
        if (hasPerm(OxygenSaturationRecord::class)) {
            try {
                val spo2Records = readAllRecordsPaged(OxygenSaturationRecord::class, instantDayFilter)
                val latestRec = spo2Records.filter { it.percentage.value > 0.0 }.maxByOrNull { it.time }
                if (latestRec != null) {
                    val pct = latestRec.percentage.value
                    val origin = resolveOriginDisplayName(latestRec.metadata.dataOrigin.packageName)
                    sources.add(origin)
                    metrics[KEY_SPO2] = VitalMetricReading(
                        key = KEY_SPO2,
                        label = "Blutsauerstoff",
                        value = pct,
                        formattedValue = String.format(Locale.GERMAN, "%.1f %%", pct),
                        unit = "%",
                        sourceApp = origin,
                        measuredAtMillis = latestRec.time.toEpochMilli()
                    )
                }
            } catch (_: Exception) {
                // Optional
            }
        }

        // 9. Distanz (vollstaendig paginiert, nur falls echte Distanz >= 50m vorliegt)
        if (hasPerm(DistanceRecord::class)) {
            try {
                val aggMeters = runCatching {
                    healthConnectClient.aggregate(
                        AggregateRequest(
                            metrics = setOf(DistanceRecord.DISTANCE_TOTAL),
                            timeRangeFilter = localDayFilter
                        )
                    )[DistanceRecord.DISTANCE_TOTAL]?.inMeters ?: 0.0
                }.getOrDefault(0.0)

                val distRecs = runCatching {
                    readAllRecordsPaged(DistanceRecord::class, localDayFilter)
                }.getOrDefault(emptyList())

                val meters = if (aggMeters > 0.0) aggMeters else distRecs.sumOf { it.distance.inMeters }
                if (meters >= 50.0) {
                    val km = meters / 1000.0
                    val earliestRec = distRecs.minByOrNull { it.startTime }
                    val latestRec = distRecs.maxByOrNull { it.endTime }
                    val origin = resolveOriginDisplayName(latestRec?.metadata?.dataOrigin?.packageName)
                    sources.add(origin)
                    metrics[KEY_DISTANCE] = VitalMetricReading(
                        key = KEY_DISTANCE,
                        label = "Distanz",
                        value = km,
                        formattedValue = String.format(Locale.GERMAN, "%.2f km", km),
                        unit = "km",
                        sourceApp = origin,
                        measuredAtMillis = latestRec?.endTime?.toEpochMilli() ?: syncedAt,
                        windowStartMillis = earliestRec?.startTime?.toEpochMilli() ?: 0L
                    )
                }
            } catch (_: Exception) {
                // Optional
            }
        }

        return RealHealthSnapshot(
            dateIso = dateIso,
            syncedAtMillis = syncedAt,
            grantedPermissions = granted,
            metrics = metrics,
            detectedSources = sources.toList(),
            errorMessage = if (errors.isNotEmpty()) errors.joinToString(" · ") else null
        )
    }

    // --- Bestehende Hilfsmethoden (Rückwärtskompatibilität für TrainingCalendarActivity etc.) ---

    suspend fun getStepsToday(): Long = getStepsForDay(ZonedDateTime.now(BERLIN_ZONE))

    suspend fun getLatestHeartRate(): Int {
        return try {
            val start = Instant.now().minus(24, ChronoUnit.HOURS)
            val end = Instant.now()
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    ascendingOrder = false
                )
            )
            response.records.firstOrNull()?.samples?.lastOrNull()?.beatsPerMinute?.toInt() ?: 0
        } catch (_: Exception) {
            0
        }
    }

    suspend fun getCaloriesToday(): Int = getCaloriesForDay(ZonedDateTime.now(BERLIN_ZONE))

    suspend fun getSleepDurationToday(): Float = getSleepDurationForDay(ZonedDateTime.now(BERLIN_ZONE))

    suspend fun getHydrationToday(): Float = getHydrationForDay(ZonedDateTime.now(BERLIN_ZONE))

    suspend fun getLatestWeight(): Float {
        return try {
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(
                        Instant.now().minus(30, ChronoUnit.DAYS),
                        Instant.now()
                    )
                )
            )
            response.records.lastOrNull()?.weight?.inKilograms?.toFloat() ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    suspend fun getStepsForDay(date: ZonedDateTime): Long {
        return try {
            val startLocal = date.withZoneSameInstant(BERLIN_ZONE).toLocalDate().atStartOfDay()
            val endLocal = startLocal.plusDays(1)
            val filter = TimeRangeFilter.between(startLocal, endLocal)
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = filter
                )
            )
            val total = response[StepsRecord.COUNT_TOTAL]
            if (total != null && total > 0) return total

            val records = readAllRecordsPaged(StepsRecord::class, filter)
            records.sumOf { it.count }
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun getHeartRateForDay(date: ZonedDateTime): Int {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(HeartRateRecord.BPM_AVG),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            val avg = response[HeartRateRecord.BPM_AVG]
            if (avg != null) return avg.toInt()

            val readResponse = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            val allSamples = readResponse.records.flatMap { it.samples }
            if (allSamples.isEmpty()) return 0
            (allSamples.sumOf { it.beatsPerMinute.toInt() } / allSamples.size)
        } catch (_: Exception) {
            0
        }
    }

    suspend fun getCaloriesForDay(date: ZonedDateTime): Int {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            val total = try {
                val responseTotal = healthConnectClient.aggregate(
                    AggregateRequest(
                        metrics = setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseTotal[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toInt() ?: 0
            } catch (_: Exception) { 0 }

            if (total > 0) return total

            val basal = try {
                val responseBasal = healthConnectClient.aggregate(
                    AggregateRequest(
                        metrics = setOf(BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseBasal[BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL]?.inKilocalories?.toInt() ?: 0
            } catch (_: Exception) { 0 }

            val active = try {
                val responseActive = healthConnectClient.readRecords(
                    ReadRecordsRequest(
                        recordType = ActiveCaloriesBurnedRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseActive.records.sumOf { it.energy.inKilocalories }.toInt()
            } catch (_: Exception) { 0 }

            basal + active
        } catch (_: Exception) {
            0
        }
    }

    suspend fun getSleepDurationForDay(date: ZonedDateTime): Float {
        return try {
            val start = date.truncatedTo(ChronoUnit.DAYS).minus(1, ChronoUnit.DAYS).toInstant()
            val end = date.truncatedTo(ChronoUnit.DAYS).plus(1, ChronoUnit.DAYS).toInstant()
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )
            val dayStart = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val dayEnd = dayStart.plus(1, ChronoUnit.DAYS)
            val totalMillis = response.records.sumOf { record ->
                val overlapStart = if (record.startTime.isBefore(dayStart)) dayStart else record.startTime
                val overlapEnd = if (record.endTime.isAfter(dayEnd)) dayEnd else record.endTime
                if (overlapStart.isBefore(overlapEnd)) Duration.between(overlapStart, overlapEnd).toMillis() else 0L
            }
            totalMillis / (1000f * 60 * 60)
        } catch (_: Exception) {
            0f
        }
    }

    suspend fun getHydrationForDay(date: ZonedDateTime): Float {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(HydrationRecord.VOLUME_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            response[HydrationRecord.VOLUME_TOTAL]?.inLiters?.toFloat() ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    suspend fun getWeightForDay(date: ZonedDateTime): Float {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = WeightRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            response.records.lastOrNull()?.weight?.inKilograms?.toFloat() ?: 0f
        } catch (_: Exception) {
            0f
        }
    }

    suspend fun getHealthConnectStartDate(): ZonedDateTime? {
        return try {
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.after(Instant.EPOCH),
                    ascendingOrder = true,
                    pageSize = 1
                )
            )
            response.records.firstOrNull()?.startTime?.atZone(BERLIN_ZONE)
        } catch (_: Exception) {
            null
        }
    }
}
