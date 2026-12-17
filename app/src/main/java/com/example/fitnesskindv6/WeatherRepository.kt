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
     * Kompatibel mit StudioWeatherManager: nutzt den zentral in der Cloud hinterlegten
     * API-Key (kein fest einprogrammierter Key mehr im Quellcode).
     */
    suspend fun getWeatherData(lat: Double, lon: Double, apiKeyOverride: String = ""): WeatherResponse? {
        val cloudKey = apiKeyOverride.ifBlank {
            CloudContentSyncManager.dashboardConfig.value.widgetApiConfig.weatherApiKey
        }.trim()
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
     * nutzt OpenWeatherMap bei hinterlegtem Cloud-API-Key, sonst automatischen Open-Meteo-Fallback.
     */
    suspend fun getLiveStudioWeather(
        lat: Double,
        lon: Double,
        apiConfig: WidgetApiConfig = CloudContentSyncManager.dashboardConfig.value.widgetApiConfig
    ): LiveWeatherSummary? = withContext(Dispatchers.IO) {
        val provider = apiConfig.weatherProvider.ifBlank { "auto" }
        val apiKey = apiConfig.weatherApiKey.trim()
        val units = if (apiConfig.weatherUnits == "imperial") "imperial" else "metric"
        val unitLabel = if (units == "imperial") "°F" else "°C"

        if ((provider == "openweathermap" || provider == "auto") && apiKey.isNotEmpty()) {
            try {
                val url = "https://api.openweathermap.org/data/2.5/weather?lat=$lat&lon=$lon&appid=$apiKey&units=$units&lang=de"
                val req = Request.Builder().url(url).build()
                httpClient.newCall(req).execute().use { res ->
                    if (res.isSuccessful) {
                        val raw = res.body?.string().orEmpty()
                        val json = JSONObject(raw)
                        val main = json.optJSONObject("main")
                        val temp = main?.optDouble("temp") ?: Double.NaN
                        if (!temp.isNaN()) {
                            val weatherArr = json.optJSONArray("weather")
                            val cond = weatherArr?.optJSONObject(0)?.optString("description")
                                ?.replaceFirstChar { it.uppercase() }
                                ?: "Wetter aktiv"
                            val weatherId = weatherArr?.optJSONObject(0)?.optInt("id", 800) ?: 800
                            return@withContext LiveWeatherSummary(
                                temperature = temp,
                                tempDisplay = "${temp.roundToInt()} $unitLabel",
                                condition = cond,
                                fitnessHint = buildFitnessHint(temp, units, isRain = weatherId < 700),
                                source = "OpenWeatherMap"
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (provider == "open-meteo" || apiConfig.weatherFallbackToOpenMeteo) {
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
