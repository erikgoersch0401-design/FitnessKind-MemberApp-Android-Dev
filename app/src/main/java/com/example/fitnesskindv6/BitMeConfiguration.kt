package com.example.fitnesskindv6

import java.io.Serializable

data class BitMeConfiguration(
    val bodyResId: Int = R.drawable.bitme_body_1,
    val lowerBodyResId: Int = 1,
    val headResId: Int = R.drawable.bitme_head_1,
    val hairResId: Int = R.drawable.bitme_hair_1,
    val eyesResId: Int = R.drawable.bitme_eyes_1,
    val eyebrowsResId: Int = R.drawable.bitme_eyebrows_1,
    val noseResId: Int = R.drawable.bitme_nose_1,
    val mouthResId: Int = R.drawable.bitme_mouth_1,
    val facialHairResId: Int = 0,
    val armsResId: Int = R.drawable.bitme_arms_1,
    val legsResId: Int = R.drawable.bitme_legs_1,
    val feetResId: Int = R.drawable.bitme_shoes_white,
    val pantsResId: Int = 1,
    val shirtResId: Int = 1,
    val pulloverResId: Int = 0,
    val hemdResId: Int = 0,
    val accessoryResId: Int = 0,
    val skinColor: Int = 0xFFFFDBAC.toInt(), // Default skin tone
    val hairColor: Int = 0xFF4E342E.toInt(), // Default brown hair
    val selectedStandardModel: String = "m1", // m1-m5, f1-f5
    val isPersonalized: Boolean = false
) : Serializable
