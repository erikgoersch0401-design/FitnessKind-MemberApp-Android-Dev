package com.example.fitnesskindv6

import com.google.gson.annotations.SerializedName

data class WeatherResponse(
    @SerializedName("list") val list: List<WeatherForecast>
)

data class WeatherForecast(
    @SerializedName("dt") val dt: Long,
    @SerializedName("main") val main: MainData,
    @SerializedName("weather") val weather: List<WeatherDescription>,
    @SerializedName("dt_txt") val dtTxt: String
)

data class MainData(
    @SerializedName("temp") val temp: Double
)

data class WeatherDescription(
    @SerializedName("main") val main: String,
    @SerializedName("icon") val icon: String
)
