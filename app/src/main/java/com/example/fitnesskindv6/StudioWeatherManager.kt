package com.example.fitnesskindv6

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random

class StudioWeatherManager(private val context: Context) {

    private val repository = WeatherRepository()

    data class WeatherSegment(
        val id: String,
        val temperature: Int,
        val iconResId: Int,
        val time: String,
        val hasLightning: Boolean = false,
        val lightningPos: Pair<Float, Float>? = null
    )

    fun createWeatherView(parent: ViewGroup, studio: StudioEntity, scope: CoroutineScope): View {
        val view = LayoutInflater.from(context).inflate(R.layout.layout_weather_koblenz, parent, false)
        
        val titleLayout = view.findViewById<LinearLayout>(R.id.llTitleOverlay)
        val titleTextView = titleLayout?.getChildAt(1) as? TextView
        titleTextView?.text = "WETTERBERICHT ${studio.name.uppercase()}"

        // Initial mit Mock-Daten füllen
        updateWeatherUI(view, studio, null)

        // API Abfrage starten
        scope.launch {
            val response = repository.getWeatherData(studio.latitude, studio.longitude)
            withContext(Dispatchers.Main) {
                updateWeatherUI(view, studio, response)
            }
        }
        
        return view
    }

    private fun updateWeatherUI(view: View, studio: StudioEntity, response: WeatherResponse?) {
        val ivBackground = view.findViewById<ImageView>(R.id.ivWeatherBackground)
        val imageName = when (studio.name.lowercase().replace(" ", "").replace("-", "")) {
            "lohmar" -> "wetter_dashboard_thema_lohmar"
            "koblenz" -> "wetter_dashboard_thema_koblenz"
            "bendorf" -> "wetter_dashbord_thema_bendorf"
            "bergheim" -> "wetter_dashboard_thema_bergheim"
            "großgerau", "grosgerau" -> "wetter_dashboard_thema_grosgerau"
            "euskirchen", "euskirschen" -> "wetter_dashboard_thema_euskirschen"
            "mühlheimkärlich", "muehlheimkaerlich" -> "wetter_dashboard_thema_muehlheimkaerlich"
            else -> "wetter_dashboard_thema_koblenz"
        }
        
        val resId = context.resources.getIdentifier(imageName, "drawable", context.packageName)
        if (resId != 0) {
            ivBackground?.setImageResource(resId)
        }

        val segments = if (response != null && response.list.isNotEmpty()) {
            mapResponseToSegments(response)
        } else {
            generateMockSegments(studio.id)
        }

        segments.forEach { segment ->
            val tempViewId = context.resources.getIdentifier("temp_${segment.id}", "id", context.packageName)
            if (tempViewId != 0) {
                view.findViewById<TextView>(tempViewId)?.text = "${segment.temperature}°C"
            }

            val iconViewId = context.resources.getIdentifier("icon_${segment.id}", "id", context.packageName)
            if (iconViewId != 0) {
                view.findViewById<ImageView>(iconViewId)?.setImageResource(segment.iconResId)
            }
            
            val timeViewId = context.resources.getIdentifier("time_${segment.id}", "id", context.packageName)
            if (timeViewId != 0) {
                view.findViewById<TextView>(timeViewId)?.text = segment.time
            }

            if (segment.hasLightning) {
                val overlay = view.findViewById<FrameLayout>(R.id.flSevereWeatherOverlay)
                if (overlay != null) {
                    startLightningEffect(overlay, segment.lightningPos)
                }
            }
        }
    }

    private fun mapResponseToSegments(response: WeatherResponse): List<WeatherSegment> {
        val ids = listOf("sunny", "clouds", "storm", "night")
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        
        return response.list.take(4).mapIndexed { index, forecast ->
            val mainWeather = forecast.weather.firstOrNull()?.main ?: "Clear"
            val iconRes = when (mainWeather) {
                "Clear" -> R.drawable.ic_weather_sunny
                "Clouds" -> R.drawable.ic_weather_cloud
                "Rain", "Drizzle" -> R.drawable.ic_weather_rain
                "Thunderstorm" -> R.drawable.ic_weather_storm
                else -> R.drawable.ic_weather_sunny
            }
            
            // Wenn es Nacht ist (Index 3 oder Zeit-Logik), Icon anpassen
            val hour = SimpleDateFormat("H", Locale.getDefault()).format(Date(forecast.dt * 1000)).toInt()
            val finalIcon = if (hour < 6 || hour > 20) R.drawable.ic_weather_night else iconRes
            
            val timeStr = sdf.format(Date(forecast.dt * 1000))
            
            WeatherSegment(
                id = ids.getOrElse(index) { "sunny" },
                temperature = forecast.main.temp.toInt(),
                iconResId = finalIcon,
                time = timeStr,
                hasLightning = mainWeather == "Thunderstorm",
                lightningPos = if (mainWeather == "Thunderstorm") Pair(0.7f, 0.3f) else null
            )
        }
    }

    private fun generateMockSegments(studioId: Int): List<WeatherSegment> {
        val random = Random(studioId.toLong())
        val baseTemp = 15 + random.nextInt(10)
        return listOf(
            WeatherSegment("sunny", baseTemp + 2, R.drawable.ic_weather_sunny, "08:00"),
            WeatherSegment("clouds", baseTemp, R.drawable.ic_weather_cloud, "12:00"),
            WeatherSegment("storm", baseTemp - 5, R.drawable.ic_weather_storm, "16:00", true, Pair(0.7f, 0.3f)),
            WeatherSegment("night", baseTemp - 2, R.drawable.ic_weather_night, "20:00")
        )
    }

    private fun startLightningEffect(overlay: FrameLayout, pos: Pair<Float, Float>?) {
        val lightning = ImageView(context).apply {
            setImageResource(R.drawable.ic_crownbot)
            layoutParams = FrameLayout.LayoutParams(100, 100)
            alpha = 0f
        }
        
        overlay.addView(lightning)
        
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val runnable = object : Runnable {
            override fun run() {
                if (overlay.isAttachedToWindow) {
                    val anim = AnimationUtils.loadAnimation(context, R.anim.lightning_flash)
                    val x = (pos?.first ?: Random().nextFloat()) * overlay.width
                    val y = (pos?.second ?: Random().nextFloat()) * (overlay.height / 3)
                    
                    lightning.x = x - 50
                    lightning.y = y
                    lightning.startAnimation(anim)
                    handler.postDelayed(this, 2000L + Random().nextInt(4000))
                }
            }
        }
        handler.post(runnable)
    }
}
