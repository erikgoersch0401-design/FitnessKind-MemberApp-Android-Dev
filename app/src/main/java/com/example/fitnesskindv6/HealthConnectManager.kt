package com.example.fitnesskindv6

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

class HealthConnectManager(private val context: Context) {

    private val healthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    val permissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class)
    )

    suspend fun getGrantedPermissions(): Set<String> {
        return healthConnectClient.permissionController.getGrantedPermissions()
    }

    suspend fun hasAllPermissions(): Boolean {
        val granted = getGrantedPermissions()
        return granted.containsAll(permissions)
    }

    suspend fun getStepsToday(): Long {
        return try {
            val startOfDay = ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = Instant.now()
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            response[StepsRecord.COUNT_TOTAL] ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    suspend fun getLatestHeartRate(): Int {
        return try {
            // Zeitfenster auf 24h erhöht, um den letzten bekannten Wert zu finden
            val start = Instant.now().minus(24, ChronoUnit.HOURS)
            val end = Instant.now()
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    ascendingOrder = false
                )
            )
            // Nimm den aktuellsten Wert aus den letzten 24 Stunden
            response.records.firstOrNull()?.samples?.lastOrNull()?.beatsPerMinute?.toInt() ?: 0
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getCaloriesToday(): Int {
        return try {
            val startOfDay = ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = Instant.now()
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            response[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toInt() ?: 0
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getSleepDurationToday(): Float {
        return try {
            // Suche nach Schlaf-Sessions, die in den letzten 24 Stunden endeten
            val start = Instant.now().minus(24, ChronoUnit.HOURS)
            val end = Instant.now()
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = SleepSessionRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )
            val totalMillis = response.records.sumOf { 
                java.time.Duration.between(it.startTime, it.endTime).toMillis() 
            }
            totalMillis / (1000f * 60 * 60)
        } catch (e: Exception) {
            0f
        }
    }

    suspend fun getHydrationToday(): Float {
        return try {
            val startOfDay = ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = Instant.now()
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(HydrationRecord.VOLUME_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            response[HydrationRecord.VOLUME_TOTAL]?.inLiters?.toFloat() ?: 0f
        } catch (e: Exception) {
            0f
        }
    }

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
        } catch (e: Exception) {
            0f
        }
    }

    // --- Methoden für spezifische Tage (Historie) ---

    suspend fun getStepsForDay(date: ZonedDateTime): Long {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            
            // 1. Aggregation (Standard)
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            val total = response[StepsRecord.COUNT_TOTAL]
            if (total != null && total > 0) return total

            // 2. Fallback: Manuelles Lesen der Einzel-Records (falls Aggregation 0 liefert aber Daten da sind)
            val readResponse = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            readResponse.records.sumOf { it.count }
        } catch (e: Exception) {
            0L
        }
    }

    suspend fun getHeartRateForDay(date: ZonedDateTime): Int {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            
            // Versuch mit Aggregation (effizienter)
            val response = healthConnectClient.aggregate(
                AggregateRequest(
                    metrics = setOf(HeartRateRecord.BPM_AVG),
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            val avg = response[HeartRateRecord.BPM_AVG]
            if (avg != null) return avg.toInt()

            // Fallback: Manuelles Lesen der Datensätze
            val readResponse = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                )
            )
            val allSamples = readResponse.records.flatMap { it.samples }
            if (allSamples.isEmpty()) return 0
            (allSamples.sumOf { it.beatsPerMinute.toInt() } / allSamples.size)
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getCaloriesForDay(date: ZonedDateTime): Int {
        return try {
            val startOfDay = date.truncatedTo(ChronoUnit.DAYS).toInstant()
            val endOfDay = startOfDay.plus(1, ChronoUnit.DAYS)
            
            // 1. Suche nach Total Calories
            val total = try {
                val responseTotal = healthConnectClient.aggregate(
                    AggregateRequest(
                        metrics = setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseTotal[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories?.toInt() ?: 0
            } catch (e: Exception) { 0 }
            
            if (total > 0) return total

            // 2. Fallback: Basal + Active
            val basal = try {
                val responseBasal = healthConnectClient.aggregate(
                    AggregateRequest(
                        metrics = setOf(BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseBasal[BasalMetabolicRateRecord.BASAL_CALORIES_TOTAL]?.inKilocalories?.toInt() ?: 0
            } catch (e: Exception) { 0 }

            val active = try {
                val responseActive = healthConnectClient.readRecords(
                    ReadRecordsRequest(
                        recordType = ActiveCaloriesBurnedRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(startOfDay, endOfDay)
                    )
                )
                responseActive.records.sumOf { it.energy.inKilocalories }.toInt()
            } catch (e: Exception) { 0 }

            basal + active
        } catch (e: Exception) {
            0
        }
    }

    suspend fun getSleepDurationForDay(date: ZonedDateTime): Float {
        return try {
            // Schlaf-Sessions können über Mitternacht gehen. Wir suchen großzügig.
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
            
            // Wir zählen nur den Anteil der Session, der am gewählten Tag lag
            val totalMillis = response.records.sumOf { record ->
                val overlapStart = if (record.startTime.isBefore(dayStart)) dayStart else record.startTime
                val overlapEnd = if (record.endTime.isAfter(dayEnd)) dayEnd else record.endTime
                
                if (overlapStart.isBefore(overlapEnd)) {
                    java.time.Duration.between(overlapStart, overlapEnd).toMillis()
                } else {
                    0L
                }
            }
            totalMillis / (1000f * 60 * 60)
        } catch (e: Exception) {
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
        } catch (e: Exception) {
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
        } catch (e: Exception) {
            0f
        }
    }

    suspend fun getHealthConnectStartDate(): ZonedDateTime? {
        return try {
            // Wir suchen nach dem ältesten Schritt-Eintrag als Indikator für den Beginn der Datenaufzeichnung
            val response = healthConnectClient.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = TimeRangeFilter.after(Instant.EPOCH),
                    ascendingOrder = true,
                    pageSize = 1
                )
            )
            response.records.firstOrNull()?.startTime?.atZone(java.time.ZoneId.systemDefault())
        } catch (e: Exception) {
            null
        }
    }
}
