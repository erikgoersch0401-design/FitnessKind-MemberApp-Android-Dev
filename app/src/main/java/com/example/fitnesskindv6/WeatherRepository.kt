package com.example.fitnesskindv6

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class WeatherRepository {
    // Aktiver API Key für OpenWeatherMap
    private val apiKey = "8e8239e985d1b2d76559aa91ec95401c"
    
    private val api: WeatherApiService by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .build()

        Retrofit.Builder()
            .baseUrl("https://api.openweathermap.org/data/2.5/")
            .addConverterFactory(GsonConverterFactory.create())
            .client(client)
            .build()
            .create(WeatherApiService::class.java)
    }

    suspend fun getWeatherData(lat: Double, lon: Double): WeatherResponse? {
        if (apiKey == "YOUR_API_KEY_HERE" || apiKey.isEmpty()) return null
        return try {
            api.getForecast(lat, lon, apiKey)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
