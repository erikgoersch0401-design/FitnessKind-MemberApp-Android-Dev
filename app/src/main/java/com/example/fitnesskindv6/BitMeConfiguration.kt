package com.example.fitnesskindv6

import java.io.Serializable

data class BitMeConfiguration(
    val bodyResId: Int = R.drawable.bitme_body_zero,
    val headResId: Int = R.drawable.bitme_head_zero,
    val hairResId: Int = 0,
    val eyesResId: Int = 0,
    val eyebrowsResId: Int = 0,
    val noseResId: Int = 0,
    val mouthResId: Int = 0,
    val facialHairResId: Int = 0,
    val armsResId: Int = R.drawable.bitme_arms_zero,
    val legsResId: Int = R.drawable.bitme_legs_zero,
    val feetResId: Int = R.drawable.bitme_feet_zero, // This will be used for shoes now
    val pantsResId: Int = 0,
    val shirtResId: Int = 0,
    val pulloverResId: Int = 0,
    val hemdResId: Int = 0,
    val skinColor: Int = 0xFFBDBDBD.toInt(), // Grey for Zero state
    val hairColor: Int = 0xFF4E342E.toInt()
) : Serializable
