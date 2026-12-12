package com.example.fitnesskindv6

import android.widget.TextView
import com.google.android.material.progressindicator.CircularProgressIndicator

data class VitalUI(
    val progress: CircularProgressIndicator,
    val valueText: TextView,
    val targetText: TextView?,
    val modeTagText: TextView?,
    val targetValue: Int,
    val unit: String
)