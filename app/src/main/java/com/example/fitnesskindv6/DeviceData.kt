package com.example.fitnesskindv6

data class DeviceData(
    val name: String,
    val sourceApp: String,
    val lastSync: String,
    val status: Status,
    val type: Type
) {
    enum class Status { CONNECTED, STANDBY, ERROR }
    enum class Type { DEVICE, APP }
}