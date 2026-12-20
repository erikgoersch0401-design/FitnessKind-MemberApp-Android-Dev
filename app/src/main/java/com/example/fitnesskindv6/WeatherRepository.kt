package com.example.fitnesskindv6

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class LiveWeatherSummary(
    val temperature: Double,
    val tempDisplay: String,
    val condition: String,
    val fitnessHint: String,
    val source: String
)

class WeatherRepository {

    private val httpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
    }

    private val api: WeatherApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.openweathermap.org/data/2.5/")
            .addConverterFactory(GsonConverterFactory.create())
            .client(httpClient)
            .build()
            .create(WeatherApiService::class.java)
    }

    /**
     * Kompatibel mit StudioWeatherManager: API-Keys liegen nicht mehr in für Standard-Nutzer
     * lesbaren Firestore-Dokumenten. Nutzt nur einen optional explizit übergebenen Key oder null.
     */
    suspend fun getWeatherData(lat: Double, lon: Double, apiKeyOverride: String = ""): WeatherResponse? {
        val cloudKey = apiKeyOverride.trim()
        if (cloudKey.isEmpty()) return null
        return try {
            api.getForecast(lat, lon, cloudKey)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Einheitliche Live-Wetterabfrage für das Standard-Banner-Widget (Home & WebApp):
     * nutzt bei serverseitig hinterlegtem OpenWeatherMap-Key den authentifizierten Worker-Proxy
     * (kein API-Key im Client), sonst automatischen Open-Meteo-Fallback ohne Schlüssel.
     */
    suspend fun getLiveStudioWeather(
        lat: Double,
        lon: Double,
        apiConfig: WidgetApiConfig = CloudContentSyncManager.dashboardConfig.value.widgetApiConfig
    ): LiveWeatherSummary? = withContext(Dispatchers.IO) {
        val provider = apiConfig.weatherProvider.ifBlank { "auto" }
        val units = if (apiConfig.weatherUnits == "imperial") "imperial" else "metric"
        val unitLabel = if (units == "imperial") "°F" else "°C"
        val proxyBase = apiConfig.weatherProxyBaseUrl.trim().trimEnd('/')

        if ((provider == "openweathermap" || provider == "auto") && apiConfig.hasWeatherApiKey && proxyBase.startsWith("https://")) {
            try {
                val idToken = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    ?.getIdToken(false)
                    ?.let { task -> com.google.android.gms.tasks.Tasks.await(task).token }
                    .orEmpty()
                if (idToken.isNotBlank()) {
                    val url = "$proxyBase/api/widget/weather?lat=$lat&lon=$lon&units=$units"
                    val req = Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $idToken")
                        .build()
                    httpClient.newCall(req).execute().use { res ->
                        if (res.isSuccessful) {
                            val raw = res.body?.string().orEmpty()
                            val json = JSONObject(raw)
                            if (json.optBoolean("ok", false)) {
                                val temp = json.optDouble("temp", Double.NaN)
                                if (!temp.isNaN()) {
                                    val weatherId = json.optInt("weatherId", 800)
                                    val weatherCode = json.optInt("weatherCode", -1)
                                    val cond = json.optString("condition").ifBlank {
                                        if (weatherCode >= 0) describeOpenMeteoCode(weatherCode) else "Wetter aktiv"
                                    }
                                    val isRain = if (weatherCode >= 0) weatherCode >= 51 else weatherId < 700
                                    return@withContext LiveWeatherSummary(
                                        temperature = temp,
                                        tempDisplay = json.optString("tempLabel").ifBlank { "${temp.roundToInt()} $unitLabel" },
                                        condition = cond,
                                        fitnessHint = buildFitnessHint(temp, units, isRain = isRain),
                                        source = json.optString("provider").ifBlank { "Server-Proxy" }
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (provider == "open-meteo" || provider == "open_meteo" || apiConfig.weatherFallbackToOpenMeteo) {
            try {
                val tempUnitParam = if (units == "imperial") "&temperature_unit=fahrenheit" else ""
                val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code$tempUnitParam"
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val raw = res.body?.string().orEmpty()
                        val json = JSONObject(raw)
                        val current = json.optJSONObject("current")
                        val temp = current?.optDouble("temperature_2m") ?: Double.NaN
                        if (!temp.isNaN()) {
                            val code = current?.optInt("weather_code", 0) ?: 0
                            val cond = describeOpenMeteoCode(code)
                            return@withContext LiveWeatherSummary(
                                temperature = temp,
                                tempDisplay = "${temp.roundToInt()} $unitLabel",
                                condition = cond,
                                fitnessHint = buildFitnessHint(temp, units, isRain = code >= 51),
                                source = "Open-Meteo"
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        null
    }

    private fun describeOpenMeteoCode(code: Int): String = when {
        code == 0 -> "Klar"
        code <= 3 -> "Leicht bewölkt"
        code <= 48 -> "Nebel"
        code <= 67 -> "Regnerisch"
        code <= 77 -> "Schnee"
        code <= 82 -> "Schauer"
        else -> "Gewitter"
    }

    private fun buildFitnessHint(temp: Double, units: String, isRain: Boolean): String {
        val tempC = if (units == "imperial") (temp - 32.0) * 5.0 / 9.0 else temp
        return when {
            isRain -> "Perfektes Indoor-Wetter für Dein Studio-Training!"
            tempC >= 24.0 -> "Warmes Wetter: Genug trinken & klimatisierte Cardio-Zone nutzen."
            tempC in 12.0..23.9 -> "Top-Wetter für Warm-up draußen & vollen Fokus im Studio!"
            else -> "Frisch draußen – ideal für intensives Krafttraining im Studio."
        }
    }
}
