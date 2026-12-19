package com.example.fitnesskindv6

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.io.Serializable
import java.util.Locale
import kotlin.math.min
import kotlin.random.Random

/**
 * FitnessKind BitMe Native 2D Vector Canvas Renderer & Prompt Parser.
 *
 * Lizenz & Herkunft:
 * 100 % eigene FitnessKind Eigenentwicklung (kein Bitmoji/Snapchat-Nachbau, keine fremden Assets).
 * Rendert komplett ohne natives 3D (SceneView/Filament-frei) im einheitlichen 512x512-Format
 * mit 10 % Safe-Zone fuer Community-Karte, Profil, Freunde und Chat.
 */
data class BitMeProfileData(
    val version: Int = 1,
    val skinTone: String = "#E8B892",
    val hairStyle: String = "short_sport",
    val hairColor: String = "#332118",
    val eyeStyle: String = "sport",
    val eyeColor: String = "#4D2F1A",
    val mouthStyle: String = "smile",
    val beardStyle: String = "none",
    val glassesStyle: String = "none",
    val glassesColor: String = "#111827",
    val glassesTinted: Boolean = false,
    val watchSide: String = "none",
    val watchColor: String = "#111827",
    val hasBackpack: Boolean = false,
    val backpackColor: String = "#1F2937",
    val headwear: String = "none",
    val headwearColor: String = "#CC1818",
    val topStyle: String = "tshirt",
    val topColor: String = "#CC1818",
    val bottomStyle: String = "joggers",
    val bottomColor: String = "#18181B",
    val shoesStyle: String = "trainer",
    val shoesColor: String = "#F1F5F9",
    val bgStyle: String = "dark_studio",
    val promptUsed: String = "",
    val updatedAt: Long = 0L
) : Serializable {

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "version" to version,
        "engineVersion" to "2.0.0",
        "license" to "FitnessKind Eigenentwicklung (lizenzfrei)",
        "skinTone" to skinTone,
        "hairStyle" to hairStyle,
        "hairColor" to hairColor,
        "eyeStyle" to eyeStyle,
        "eyeColor" to eyeColor,
        "mouthStyle" to mouthStyle,
        "beardStyle" to beardStyle,
        "glassesStyle" to glassesStyle,
        "glassesColor" to glassesColor,
        "glassesTinted" to glassesTinted,
        "watchSide" to watchSide,
        "watchColor" to watchColor,
        "hasBackpack" to hasBackpack,
        "backpackColor" to backpackColor,
        "headwear" to headwear,
        "headwearColor" to headwearColor,
        "topStyle" to topStyle,
        "topColor" to topColor,
        "bottomStyle" to bottomStyle,
        "bottomColor" to bottomColor,
        "shoesStyle" to shoesStyle,
        "shoesColor" to shoesColor,
        "bgStyle" to bgStyle,
        "outputFormat" to "png",
        "promptUsed" to promptUsed,
        "updatedAt" to updatedAt
    )

    companion object {
        fun fromMap(map: Map<String, Any>?): BitMeProfileData {
            if (map == null) return BitMeProfileData()
            fun str(k: String, d: String) = (map[k] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: d
            fun bool(k: String, d: Boolean) = (map[k] as? Boolean) ?: d
            val ver = (map["version"] as? Number)?.toInt() ?: 1
            val ts = (map["updatedAt"] as? Number)?.toLong() ?: 0L
            return BitMeProfileData(
                version = ver.coerceAtLeast(1),
                skinTone = str("skinTone", "#E8B892"),
                hairStyle = str("hairStyle", "short_sport"),
                hairColor = str("hairColor", "#332118"),
                eyeStyle = str("eyeStyle", "sport"),
                eyeColor = str("eyeColor", "#4D2F1A"),
                mouthStyle = str("mouthStyle", "smile"),
                beardStyle = str("beardStyle", "none"),
                glassesStyle = str("glassesStyle", "none"),
                glassesColor = str("glassesColor", "#111827"),
                glassesTinted = bool("glassesTinted", false),
                watchSide = str("watchSide", "none"),
                watchColor = str("watchColor", "#111827"),
                hasBackpack = bool("hasBackpack", false),
                backpackColor = str("backpackColor", "#1F2937"),
                headwear = str("headwear", "none"),
                headwearColor = str("headwearColor", "#CC1818"),
                topStyle = str("topStyle", "tshirt"),
                topColor = str("topColor", "#CC1818"),
                bottomStyle = str("bottomStyle", "joggers"),
                bottomColor = str("bottomColor", "#18181B"),
                shoesStyle = str("shoesStyle", "trainer"),
                shoesColor = str("shoesColor", "#F1F5F9"),
                bgStyle = str("bgStyle", "dark_studio"),
                promptUsed = str("promptUsed", ""),
                updatedAt = ts
            )
        }
    }
}

data class BitMeOption(val id: String, val label: String)
data class BitMeColorOption(val label: String, val hex: String)
data class BitMeOutfitPreset(val id: String, val label: String, val apply: (BitMeProfileData) -> BitMeProfileData)

object BitMeRenderer {

    val SKIN_TONES = listOf(
        BitMeColorOption("Sehr hell", "#FDE2CC"),
        BitMeColorOption("Hell", "#F6CFB2"),
        BitMeColorOption("Hell-Mittel", "#E8B892"),
        BitMeColorOption("Mittel", "#D49B6A"),
        BitMeColorOption("Gebräunt", "#B57A4C"),
        BitMeColorOption("Warm-Braun", "#8D5732"),
        BitMeColorOption("Dunkelbraun", "#6B3E22"),
        BitMeColorOption("Tiefbraun", "#4A2915")
    )

    val HAIR_STYLES = listOf(
        BitMeOption("short_sport", "Kurz Sport"),
        BitMeOption("undercut", "Undercut"),
        BitMeOption("side_part", "Seitenscheitel"),
        BitMeOption("curly", "Locken"),
        BitMeOption("middle_part", "Mittelscheitel"),
        BitMeOption("long_straight", "Lang Glatt"),
        BitMeOption("high_bun", "Zopf / Bun"),
        BitMeOption("bald", "Glatze")
    )

    val HAIR_COLORS = listOf(
        BitMeColorOption("Schwarz", "#14161B"),
        BitMeColorOption("Dunkelbraun", "#332118"),
        BitMeColorOption("Braun", "#63412B"),
        BitMeColorOption("Blond", "#E4BE57"),
        BitMeColorOption("Platinblond", "#F1E3B4"),
        BitMeColorOption("Rot", "#B73720"),
        BitMeColorOption("Kupfer", "#C9682A"),
        BitMeColorOption("Grau", "#9CA3AF"),
        BitMeColorOption("Silberweiß", "#E5E7EB"),
        BitMeColorOption("Blau-Akzent", "#2563EB")
    )

    val EYE_STYLES = listOf(
        BitMeOption("sport", "Sportlich"),
        BitMeOption("round", "Rund"),
        BitMeOption("almond", "Mandelform"),
        BitMeOption("focused", "Fokussiert")
    )

    val EYE_COLORS = listOf(
        BitMeColorOption("Braun", "#4D2F1A"),
        BitMeColorOption("Blau", "#2563EB"),
        BitMeColorOption("Grün", "#15803D"),
        BitMeColorOption("Grau", "#64748B"),
        BitMeColorOption("Bernstein", "#B45309"),
        BitMeColorOption("Haselnuss", "#7C5832")
    )

    val MOUTH_STYLES = listOf(
        BitMeOption("smile", "Freundlich"),
        BitMeOption("broad_smile", "Breites Lächeln"),
        BitMeOption("determined", "Entschlossen"),
        BitMeOption("neutral", "Neutral"),
        BitMeOption("smirk", "Sport-Grinsen")
    )

    val BEARD_STYLES = listOf(
        BitMeOption("none", "Kein Bart"),
        BitMeOption("stubble", "Dreitagebart"),
        BitMeOption("full_beard", "Vollbart"),
        BitMeOption("mustache", "Schnurrbart"),
        BitMeOption("goatee", "Kinnbart")
    )

    val GLASSES_STYLES = listOf(
        BitMeOption("none", "Keine Brille"),
        BitMeOption("sport", "Sportbrille"),
        BitMeOption("round", "Rund"),
        BitMeOption("square", "Eckig")
    )

    val GLASSES_COLORS = listOf(
        BitMeColorOption("Schwarz", "#111827"),
        BitMeColorOption("Gelb", "#EAB308"),
        BitMeColorOption("Rot", "#DC2626"),
        BitMeColorOption("Silber", "#94A3B8"),
        BitMeColorOption("Blau", "#2563EB"),
        BitMeColorOption("Gold", "#CA8A04")
    )

    val WATCH_SIDES = listOf(
        BitMeOption("none", "Keine Uhr"),
        BitMeOption("left", "Uhr links"),
        BitMeOption("right", "Uhr rechts"),
        BitMeOption("both", "Beide Seiten")
    )

    val WATCH_COLORS = listOf(
        BitMeColorOption("Schwarz", "#111827"),
        BitMeColorOption("FitnessKind Rot", "#DC2626"),
        BitMeColorOption("Silber", "#CBD5E1"),
        BitMeColorOption("Gold", "#D97706"),
        BitMeColorOption("Blau", "#2563EB")
    )

    val BACKPACK_COLORS = listOf(
        BitMeColorOption("Anthrazit", "#1F2937"),
        BitMeColorOption("FitnessKind Rot", "#DC2626"),
        BitMeColorOption("Navy", "#1E3A8A"),
        BitMeColorOption("Oliv", "#3F6212"),
        BitMeColorOption("Grau", "#475569")
    )

    val HEADWEAR_STYLES = listOf(
        BitMeOption("none", "Ohne"),
        BitMeOption("headband", "Stirnband"),
        BitMeOption("cap", "Sport-Cap")
    )

    val TOP_STYLES = listOf(
        BitMeOption("tshirt", "T-Shirt"),
        BitMeOption("tanktop", "Tanktop"),
        BitMeOption("hoodie", "Hoodie"),
        BitMeOption("track_jacket", "Trainingsjacke"),
        BitMeOption("compression", "Compression")
    )

    val BOTTOM_STYLES = listOf(
        BitMeOption("shorts", "Shorts"),
        BitMeOption("joggers", "Jogginghose"),
        BitMeOption("leggings", "Leggings"),
        BitMeOption("track_pants", "Trainingshose")
    )

    val SHOE_STYLES = listOf(
        BitMeOption("sneaker", "Sneaker"),
        BitMeOption("runner", "Laufschuhe"),
        BitMeOption("trainer", "Trainingsschuhe")
    )

    val CLOTHING_COLORS = listOf(
        BitMeColorOption("FitnessKind Rot", "#CC1818"),
        BitMeColorOption("Schwarz", "#18181B"),
        BitMeColorOption("Anthrazit", "#334155"),
        BitMeColorOption("Weiß", "#F1F5F9"),
        BitMeColorOption("Navy", "#1E3A8A"),
        BitMeColorOption("Sportblau", "#2563EB"),
        BitMeColorOption("Smaragd", "#047857"),
        BitMeColorOption("Oliv", "#4D7C0F"),
        BitMeColorOption("Gelb / Gold", "#D97706"),
        BitMeColorOption("Violett", "#6D28D9")
    )

    val BG_STYLES = listOf(
        Triple("transparent", "Transparent", "#00000000" to "#00000000"),
        Triple("dark_studio", "Studio Dunkel", "#18181F" to "#09090D"),
        Triple("light_minimal", "Hell Minimal", "#F8FAFC" to "#E2E8F0"),
        Triple("fk_red", "FitnessKind Rot", "#991B1B" to "#18181B"),
        Triple("sport_blue", "Sport Blau", "#1D4ED8" to "#0F172A"),
        Triple("emerald", "Energie Grün", "#047857" to "#064E3B"),
        Triple("warm_gold", "Warm Gold", "#B45309" to "#292524"),
        Triple("neutral_gray", "Neutral Grau", "#475569" to "#1E293B")
    )

    val STUDIO_OUTFITS = listOf(
        BitMeOutfitPreset("fk_pro", "FitnessKind Pro") {
            it.copy(topStyle = "compression", topColor = "#CC1818", bottomStyle = "joggers", bottomColor = "#18181B", shoesStyle = "trainer", shoesColor = "#F1F5F9", headwear = "none")
        },
        BitMeOutfitPreset("cardio", "Cardio Runner") {
            it.copy(topStyle = "tanktop", topColor = "#2563EB", bottomStyle = "shorts", bottomColor = "#1E293B", shoesStyle = "runner", shoesColor = "#D97706", headwear = "headband", headwearColor = "#CC1818")
        },
        BitMeOutfitPreset("power", "Powerlifting Dark") {
            it.copy(topStyle = "hoodie", topColor = "#18181B", bottomStyle = "track_pants", bottomColor = "#334155", shoesStyle = "trainer", shoesColor = "#CC1818", headwear = "cap", headwearColor = "#18181B")
        },
        BitMeOutfitPreset("yoga", "Yoga Balance") {
            it.copy(topStyle = "tshirt", topColor = "#047857", bottomStyle = "leggings", bottomColor = "#18181B", shoesStyle = "sneaker", shoesColor = "#F1F5F9", headwear = "none")
        },
        BitMeOutfitPreset("street", "Street Athleisure") {
            it.copy(topStyle = "track_jacket", topColor = "#1E3A8A", bottomStyle = "joggers", bottomColor = "#334155", shoesStyle = "sneaker", shoesColor = "#CC1818", headwear = "cap", headwearColor = "#CC1818")
        }
    )

    private fun parseColorSafe(hex: String, fallback: Int): Int {
        return try { Color.parseColor(hex) } catch (_: Exception) { fallback }
    }

    private fun darken(color: Int, factor: Float = 0.84f): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(color), r, g, b)
    }

    fun renderBitmap(cfg: BitMeProfileData, size: Int = 512): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = size / 512f
        canvas.save()
        canvas.scale(s, s)

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // 1. Hintergrund
        val bgDef = BG_STYLES.find { it.first == cfg.bgStyle } ?: BG_STYLES[1]
        if (bgDef.first != "transparent") {
            p.shader = LinearGradient(
                0f, 0f, 512f, 512f,
                parseColorSafe(bgDef.third.first, Color.DKGRAY),
                parseColorSafe(bgDef.third.second, Color.BLACK),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, 512f, 512f, p)
            p.shader = null
        }

        val skin = parseColorSafe(cfg.skinTone, Color.parseColor("#E8B892"))
        val skinShadow = darken(skin, 0.88f)
        val hair = parseColorSafe(cfg.hairColor, Color.parseColor("#332118"))
        val hairDark = darken(hair, 0.85f)
        val topCol = parseColorSafe(cfg.topColor, Color.parseColor("#CC1818"))
        val topDark = darken(topCol, 0.82f)
        val botCol = parseColorSafe(cfg.bottomColor, Color.parseColor("#18181B"))
        val botDark = darken(botCol, 0.82f)
        val shoeCol = parseColorSafe(cfg.shoesColor, Color.parseColor("#F1F5F9"))
        val backpackCol = parseColorSafe(cfg.backpackColor, Color.parseColor("#1F2937"))
        val watchCol = parseColorSafe(cfg.watchColor, Color.parseColor("#111827"))

        // Bodenschatten (10% Safe-Zone)
        p.color = Color.argb(56, 0, 0, 0)
        canvas.drawOval(RectF(182f, 450f, 330f, 474f), p)

        // 2. Rucksack hinten
        if (cfg.hasBackpack) {
            p.color = darken(backpackCol, 0.88f)
            canvas.drawRoundRect(RectF(174f, 212f, 338f, 346f), 30f, 30f, p)
            p.color = backpackCol
            canvas.drawRoundRect(RectF(164f, 246f, 186f, 312f), 10f, 10f, p)
            canvas.drawRoundRect(RectF(326f, 246f, 348f, 312f), 10f, 10f, p)
        }

        // 3. Hinterkopf-Haare
        if (cfg.hairStyle == "long_straight") {
            p.color = hairDark
            canvas.drawRoundRect(RectF(178f, 104f, 334f, 264f), 48f, 48f, p)
        } else if (cfg.hairStyle == "high_bun") {
            p.color = hairDark
            canvas.drawCircle(256f, 76f, 28f, p)
        }

        // 4. Beine & Hose
        val isShorts = cfg.bottomStyle == "shorts"
        val legW = if (cfg.bottomStyle == "leggings") 24f else 30f
        if (isShorts) {
            p.color = skin
            canvas.drawRoundRect(RectF(216f, 368f, 238f, 442f), 10f, 10f, p)
            canvas.drawRoundRect(RectF(274f, 368f, 296f, 442f), 10f, 10f, p)
            p.color = botCol
            canvas.drawRoundRect(RectF(206f, 326f, 306f, 354f), 10f, 10f, p)
            canvas.drawRoundRect(RectF(206f, 330f, 252f, 386f), 12f, 12f, p)
            canvas.drawRoundRect(RectF(260f, 330f, 306f, 386f), 12f, 12f, p)
        } else {
            p.color = botCol
            canvas.drawRoundRect(RectF(210f, 324f, 302f, 352f), 10f, 10f, p)
            canvas.drawRoundRect(RectF(212f, 328f, 212f + legW, 442f), 12f, 12f, p)
            canvas.drawRoundRect(RectF(300f - legW, 328f, 300f, 442f), 12f, 12f, p)
            if (cfg.bottomStyle == "track_pants") {
                p.color = Color.argb(170, 255, 255, 255)
                canvas.drawRect(214f, 336f, 218f, 432f, p)
                canvas.drawRect(294f, 336f, 298f, 432f, p)
            }
            if (cfg.bottomStyle == "joggers") {
                p.color = botDark
                canvas.drawRoundRect(RectF(213f, 430f, 211f + legW, 442f), 5f, 5f, p)
                canvas.drawRoundRect(RectF(301f - legW, 430f, 299f, 442f), 5f, 5f, p)
            }
        }

        // 5. Schuhe
        p.color = shoeCol
        canvas.drawRoundRect(RectF(198f, 438f, 246f, 458f), 9f, 9f, p)
        canvas.drawRoundRect(RectF(266f, 438f, 314f, 458f), 9f, 9f, p)
        p.color = if (cfg.shoesStyle == "runner") Color.parseColor("#DC2626") else Color.parseColor("#111827")
        canvas.drawRoundRect(RectF(196f, 452f, 248f, 459f), 4f, 4f, p)
        canvas.drawRoundRect(RectF(264f, 452f, 316f, 459f), 4f, 4f, p)

        // 6. Arme & Aermel
        val isShortSleeve = cfg.topStyle == "tshirt" || cfg.topStyle == "tanktop"
        p.color = skin
        canvas.drawRoundRect(RectF(174f, 224f, 200f, 328f), 13f, 13f, p)
        canvas.drawRoundRect(RectF(312f, 224f, 338f, 328f), 13f, 13f, p)
        p.color = skinShadow
        canvas.drawCircle(187f, 330f, 13f, p)
        canvas.drawCircle(325f, 330f, 13f, p)

        if (!isShortSleeve) {
            p.color = topCol
            canvas.drawRoundRect(RectF(172f, 220f, 202f, 308f), 13f, 13f, p)
            canvas.drawRoundRect(RectF(310f, 220f, 340f, 308f), 13f, 13f, p)
        } else if (cfg.topStyle == "tshirt") {
            p.color = topCol
            canvas.drawRoundRect(RectF(172f, 220f, 204f, 262f), 12f, 12f, p)
            canvas.drawRoundRect(RectF(308f, 220f, 340f, 262f), 12f, 12f, p)
        }

        // 7. Uhr links / rechts / beide
        fun drawWatch(cx: Float) {
            p.color = watchCol
            canvas.drawRoundRect(RectF(cx - 15f, 304f, cx + 15f, 316f), 4f, 4f, p)
            p.color = Color.parseColor("#0F172A")
            canvas.drawRoundRect(RectF(cx - 9f, 302f, cx + 9f, 318f), 4f, 4f, p)
            p.color = Color.parseColor("#38BDF8")
            canvas.drawRect(cx - 5f, 306f, cx + 5f, 314f, p)
        }
        if (cfg.watchSide == "left" || cfg.watchSide == "both") drawWatch(187f)
        if (cfg.watchSide == "right" || cfg.watchSide == "both") drawWatch(325f)

        // 8. Oberteil
        p.color = topCol
        canvas.drawRoundRect(RectF(198f, 214f, 314f, 336f), 26f, 26f, p)
        when (cfg.topStyle) {
            "tanktop" -> {
                p.color = skin
                canvas.drawArc(RectF(228f, 186f, 284f, 242f), 0f, 180f, true, p)
            }
            "hoodie" -> {
                stroke.color = Color.argb(210, 255, 255, 255)
                stroke.strokeWidth = 3f
                canvas.drawLine(244f, 226f, 244f, 264f, stroke)
                canvas.drawLine(268f, 226f, 268f, 264f, stroke)
                p.color = topDark
                canvas.drawRoundRect(RectF(222f, 284f, 290f, 318f), 10f, 10f, p)
            }
            "track_jacket" -> {
                stroke.color = Color.argb(220, 255, 255, 255)
                stroke.strokeWidth = 4f
                canvas.drawLine(256f, 216f, 256f, 334f, stroke)
            }
        }
        // Rucksack-Traeger vorne
        if (cfg.hasBackpack) {
            p.color = backpackCol
            canvas.drawRoundRect(RectF(208f, 214f, 224f, 308f), 7f, 7f, p)
            canvas.drawRoundRect(RectF(288f, 214f, 304f, 308f), 7f, 7f, p)
        }

        // 9. Hals, Ohren, Kopf
        p.color = skinShadow
        canvas.drawRoundRect(RectF(238f, 188f, 274f, 222f), 12f, 12f, p)
        p.color = skin
        canvas.drawOval(RectF(183f, 136f, 205f, 168f), p)
        canvas.drawOval(RectF(307f, 136f, 329f, 168f), p)
        canvas.drawRoundRect(RectF(198f, 86f, 314f, 208f), 54f, 54f, p)

        // 10. Augenbrauen & Augen
        stroke.color = hairDark
        stroke.strokeWidth = 5f
        val browDip = if (cfg.eyeStyle == "focused") 4f else 0f
        canvas.drawLine(219f, 134f, 246f, 132f + browDip, stroke)
        canvas.drawLine(266f, 132f + browDip, 293f, 134f, stroke)

        val eyeCol = parseColorSafe(cfg.eyeColor, Color.parseColor("#4D2F1A"))
        val rx = if (cfg.eyeStyle == "almond") 11f else 10f
        val ry = when (cfg.eyeStyle) {
            "round" -> 10f
            "focused" -> 7f
            else -> 8.5f
        }
        for (cx in listOf(234f, 278f)) {
            p.color = Color.WHITE
            canvas.drawOval(RectF(cx - rx, 149f - ry, cx + rx, 149f + ry), p)
            p.color = eyeCol
            canvas.drawCircle(cx, 149f, min(rx, ry) * 0.68f, p)
            p.color = Color.parseColor("#0F172A")
            canvas.drawCircle(cx, 149f, min(rx, ry) * 0.36f, p)
            p.color = Color.WHITE
            canvas.drawCircle(cx + 2.5f, 146.5f, 2.2f, p)
        }

        // 11. Nase
        stroke.color = skinShadow
        stroke.strokeWidth = 3.5f
        val nosePath = Path().apply {
            moveTo(256f, 150f)
            lineTo(252f, 167f)
            lineTo(260f, 168f)
        }
        canvas.drawPath(nosePath, stroke)

        // 12. Bart
        when (cfg.beardStyle) {
            "stubble" -> {
                p.color = Color.argb(56, 25, 25, 30)
                canvas.drawArc(RectF(212f, 122f, 300f, 210f), 25f, 130f, false, p)
            }
            "full_beard" -> {
                p.color = hairDark
                val bp = Path().apply {
                    moveTo(202f, 160f)
                    quadTo(202f, 214f, 256f, 216f)
                    quadTo(310f, 214f, 310f, 160f)
                    lineTo(294f, 168f)
                    quadTo(256f, 186f, 218f, 168f)
                    close()
                }
                canvas.drawPath(bp, p)
            }
            "mustache" -> {
                p.color = hairDark
                val mp = Path().apply {
                    moveTo(234f, 177f)
                    quadTo(256f, 167f, 278f, 177f)
                    quadTo(256f, 182f, 234f, 177f)
                }
                canvas.drawPath(mp, p)
            }
            "goatee" -> {
                p.color = hairDark
                canvas.drawRoundRect(RectF(238f, 182f, 274f, 208f), 14f, 14f, p)
            }
        }

        // 13. Mund
        stroke.color = Color.parseColor("#7F1D1D")
        stroke.strokeWidth = 4f
        val mouthPath = Path()
        when (cfg.mouthStyle) {
            "broad_smile" -> {
                mouthPath.moveTo(236f, 180f)
                mouthPath.quadTo(256f, 198f, 276f, 180f)
                mouthPath.close()
                p.color = Color.WHITE
                canvas.drawPath(mouthPath, p)
                canvas.drawPath(mouthPath, stroke)
            }
            "determined" -> canvas.drawLine(242f, 185f, 270f, 185f, stroke)
            "smirk" -> {
                mouthPath.moveTo(242f, 185f)
                mouthPath.quadTo(260f, 188f, 273f, 179f)
                canvas.drawPath(mouthPath, stroke)
            }
            "neutral" -> {
                mouthPath.moveTo(244f, 184f)
                mouthPath.quadTo(256f, 187f, 268f, 184f)
                canvas.drawPath(mouthPath, stroke)
            }
            else -> {
                mouthPath.moveTo(239f, 182f)
                mouthPath.quadTo(256f, 194f, 273f, 182f)
                canvas.drawPath(mouthPath, stroke)
            }
        }

        // 14. Brille (Gelb, Schwarz, weitere — MIT und OHNE Toenung)
        if (cfg.glassesStyle != "none") {
            val gCol = parseColorSafe(cfg.glassesColor, Color.parseColor("#111827"))
            val tintCol = if (cfg.glassesTinted) {
                if (cfg.glassesColor.equals("#EAB308", ignoreCase = true)) Color.argb(120, 234, 179, 8)
                else Color.argb(150, 15, 23, 42)
            } else {
                Color.argb(38, 255, 255, 255)
            }
            p.color = tintCol
            stroke.color = gCol
            stroke.strokeWidth = 4.5f
            when (cfg.glassesStyle) {
                "round" -> {
                    canvas.drawCircle(233f, 149f, 18f, p)
                    canvas.drawCircle(233f, 149f, 18f, stroke)
                    canvas.drawCircle(279f, 149f, 18f, p)
                    canvas.drawCircle(279f, 149f, 18f, stroke)
                    canvas.drawLine(251f, 149f, 261f, 149f, stroke)
                }
                "sport" -> {
                    val r = RectF(208f, 134f, 304f, 162f)
                    canvas.drawRoundRect(r, 12f, 12f, p)
                    canvas.drawRoundRect(r, 12f, 12f, stroke)
                }
                else -> {
                    val r1 = RectF(212f, 134f, 251f, 162f)
                    val r2 = RectF(261f, 134f, 300f, 162f)
                    canvas.drawRoundRect(r1, 6f, 6f, p)
                    canvas.drawRoundRect(r1, 6f, 6f, stroke)
                    canvas.drawRoundRect(r2, 6f, 6f, p)
                    canvas.drawRoundRect(r2, 6f, 6f, stroke)
                    canvas.drawLine(251f, 146f, 261f, 146f, stroke)
                }
            }
            canvas.drawLine(212f, 146f, 196f, 148f, stroke)
            canvas.drawLine(300f, 146f, 316f, 148f, stroke)
        }

        // 15. Haare Vorderseite
        if (cfg.hairStyle != "bald") {
            p.color = hair
            when (cfg.hairStyle) {
                "curly" -> {
                    listOf(
                        Triple(206f, 112f, 20f), Triple(224f, 92f, 22f), Triple(250f, 82f, 24f),
                        Triple(278f, 86f, 23f), Triple(300f, 104f, 21f), Triple(236f, 104f, 18f), Triple(268f, 102f, 18f)
                    ).forEach { (cx, cy, cr) -> canvas.drawCircle(cx, cy, cr, p) }
                }
                "undercut" -> {
                    val hp = Path().apply {
                        moveTo(202f, 120f)
                        quadTo(210f, 64f, 266f, 68f)
                        quadTo(312f, 74f, 310f, 122f)
                        quadTo(270f, 96f, 202f, 120f)
                    }
                    canvas.drawPath(hp, p)
                }
                "side_part" -> {
                    val hp = Path().apply {
                        moveTo(196f, 136f)
                        quadTo(196f, 72f, 258f, 72f)
                        quadTo(318f, 76f, 316f, 136f)
                        lineTo(294f, 114f)
                        quadTo(248f, 124f, 222f, 102f)
                        close()
                    }
                    canvas.drawPath(hp, p)
                }
                "middle_part" -> {
                    val hp = Path().apply {
                        moveTo(196f, 144f)
                        quadTo(194f, 74f, 256f, 76f)
                        quadTo(318f, 74f, 316f, 144f)
                        lineTo(294f, 118f)
                        lineTo(256f, 98f)
                        lineTo(218f, 118f)
                        close()
                    }
                    canvas.drawPath(hp, p)
                }
                else -> {
                    val hp = Path().apply {
                        moveTo(196f, 134f)
                        quadTo(196f, 74f, 256f, 74f)
                        quadTo(316f, 74f, 316f, 134f)
                        quadTo(286f, 108f, 256f, 110f)
                        quadTo(224f, 108f, 196f, 134f)
                    }
                    canvas.drawPath(hp, p)
                }
            }
        }

        // 16. Kopf-Accessoire
        if (cfg.headwear == "headband") {
            p.color = parseColorSafe(cfg.headwearColor, Color.parseColor("#CC1818"))
            canvas.drawRoundRect(RectF(195f, 108f, 317f, 124f), 8f, 8f, p)
        } else if (cfg.headwear == "cap") {
            val capCol = parseColorSafe(cfg.headwearColor, Color.parseColor("#18181B"))
            p.color = capCol
            canvas.drawArc(RectF(194f, 54f, 318f, 178f), 180f, 180f, true, p)
            p.color = darken(capCol, 0.84f)
            canvas.drawRoundRect(RectF(188f, 108f, 334f, 123f), 7f, 7f, p)
        }

        canvas.restore()
        return bmp
    }

    fun parsePrompt(promptText: String, base: BitMeProfileData): Pair<BitMeProfileData, List<String>> {
        val raw = promptText.trim()
        val p = raw.lowercase(Locale.GERMAN)
        var next = base
        val hits = mutableListOf<String>()
        if (p.isEmpty()) return next to hits

        when {
            p.contains("glatze") || p.contains("ohne haare") -> { next = next.copy(hairStyle = "bald"); hits.add("Glatze") }
            p.contains("zopf") || p.contains("bun") || p.contains("dutt") -> { next = next.copy(hairStyle = "high_bun"); hits.add("Zopf") }
            p.contains("lang") -> { next = next.copy(hairStyle = "long_straight"); hits.add("Lang Glatt") }
            p.contains("lock") -> { next = next.copy(hairStyle = "curly"); hits.add("Locken") }
            p.contains("undercut") -> { next = next.copy(hairStyle = "undercut"); hits.add("Undercut") }
            p.contains("mittelscheitel") -> { next = next.copy(hairStyle = "middle_part"); hits.add("Mittelscheitel") }
            p.contains("seitenscheitel") -> { next = next.copy(hairStyle = "side_part"); hits.add("Seitenscheitel") }
        }
        when {
            p.contains("platin") -> { next = next.copy(hairColor = "#F1E3B4"); hits.add("Platinblond") }
            p.contains("blond") -> { next = next.copy(hairColor = "#E4BE57"); hits.add("Blond") }
            p.contains("kupfer") -> { next = next.copy(hairColor = "#C9682A"); hits.add("Kupfer") }
            p.contains("rote haare") || p.contains("rothaar") -> { next = next.copy(hairColor = "#B73720"); hits.add("Rote Haare") }
            p.contains("graue haare") || p.contains("silberhaar") -> { next = next.copy(hairColor = "#9CA3AF"); hits.add("Graue Haare") }
            p.contains("schwarze haare") -> { next = next.copy(hairColor = "#14161B"); hits.add("Schwarze Haare") }
            p.contains("braune haare") -> { next = next.copy(hairColor = "#63412B"); hits.add("Braune Haare") }
        }
        when {
            p.contains("ohne brille") || p.contains("keine brille") -> { next = next.copy(glassesStyle = "none", glassesTinted = false); hits.add("Keine Brille") }
            p.contains("brille") || p.contains("sonnenbrille") -> {
                val style = when {
                    p.contains("sportbrille") -> "sport"
                    p.contains("rund") -> "round"
                    else -> "square"
                }
                val col = when {
                    p.contains("gelb") -> "#EAB308"
                    p.contains("rot") -> "#DC2626"
                    p.contains("silber") -> "#94A3B8"
                    p.contains("blau") -> "#2563EB"
                    else -> "#111827"
                }
                val tinted = when {
                    p.contains("ohne tönung") || p.contains("ohne toenung") || p.contains("klar") -> false
                    p.contains("tönung") || p.contains("toenung") || p.contains("getönt") || p.contains("sonnenbrille") -> true
                    else -> next.glassesTinted
                }
                next = next.copy(glassesStyle = style, glassesColor = col, glassesTinted = tinted)
                hits.add("Brille ($style, ${if (tinted) "getönt" else "klar"})")
            }
        }
        when {
            p.contains("ohne uhr") || p.contains("keine uhr") -> { next = next.copy(watchSide = "none"); hits.add("Keine Uhr") }
            p.contains("uhr") && p.contains("beide") -> { next = next.copy(watchSide = "both"); hits.add("Uhr beide") }
            p.contains("uhr") && p.contains("rechts") -> { next = next.copy(watchSide = "right"); hits.add("Uhr rechts") }
            p.contains("uhr") && p.contains("links") -> { next = next.copy(watchSide = "left"); hits.add("Uhr links") }
            p.contains("uhr") || p.contains("tracker") -> { next = next.copy(watchSide = "left"); hits.add("Uhr links") }
        }
        when {
            p.contains("ohne rucksack") || p.contains("kein rucksack") -> { next = next.copy(hasBackpack = false); hits.add("Ohne Rucksack") }
            p.contains("rucksack") -> { next = next.copy(hasBackpack = true); hits.add("Mit Rucksack") }
        }
        when {
            p.contains("vollbart") -> { next = next.copy(beardStyle = "full_beard"); hits.add("Vollbart") }
            p.contains("dreitagebart") -> { next = next.copy(beardStyle = "stubble"); hits.add("Dreitagebart") }
            p.contains("schnurrbart") -> { next = next.copy(beardStyle = "mustache"); hits.add("Schnurrbart") }
            p.contains("kein bart") || p.contains("ohne bart") -> { next = next.copy(beardStyle = "none"); hits.add("Kein Bart") }
        }
        when {
            p.contains("hoodie") -> { next = next.copy(topStyle = "hoodie"); hits.add("Hoodie") }
            p.contains("tanktop") -> { next = next.copy(topStyle = "tanktop"); hits.add("Tanktop") }
            p.contains("jacke") -> { next = next.copy(topStyle = "track_jacket"); hits.add("Trainingsjacke") }
            p.contains("compression") -> { next = next.copy(topStyle = "compression"); hits.add("Compression") }
            p.contains("shirt") -> { next = next.copy(topStyle = "tshirt"); hits.add("T-Shirt") }
        }
        when {
            p.contains("shorts") -> { next = next.copy(bottomStyle = "shorts"); hits.add("Shorts") }
            p.contains("leggings") -> { next = next.copy(bottomStyle = "leggings"); hits.add("Leggings") }
            p.contains("trainingshose") -> { next = next.copy(bottomStyle = "track_pants"); hits.add("Trainingshose") }
            p.contains("jogginghose") -> { next = next.copy(bottomStyle = "joggers"); hits.add("Jogginghose") }
        }
        when {
            p.contains("transparent") -> { next = next.copy(bgStyle = "transparent"); hits.add("Transparent") }
            p.contains("roter hintergrund") -> { next = next.copy(bgStyle = "fk_red"); hits.add("Roter Hintergrund") }
            p.contains("heller hintergrund") -> { next = next.copy(bgStyle = "light_minimal"); hits.add("Heller Hintergrund") }
            p.contains("dunkler hintergrund") -> { next = next.copy(bgStyle = "dark_studio"); hits.add("Dunkler Hintergrund") }
        }

        return next.copy(promptUsed = raw) to hits
    }

    fun randomProfile(): BitMeProfileData {
        return BitMeProfileData(
            skinTone = SKIN_TONES.random().hex,
            hairStyle = HAIR_STYLES.random().id,
            hairColor = HAIR_COLORS.random().hex,
            eyeStyle = EYE_STYLES.random().id,
            eyeColor = EYE_COLORS.random().hex,
            mouthStyle = MOUTH_STYLES.random().id,
            beardStyle = if (Random.nextFloat() > 0.65f) BEARD_STYLES.random().id else "none",
            glassesStyle = if (Random.nextFloat() > 0.55f) GLASSES_STYLES.drop(1).random().id else "none",
            glassesColor = GLASSES_COLORS.random().hex,
            glassesTinted = Random.nextBoolean(),
            watchSide = WATCH_SIDES.random().id,
            watchColor = WATCH_COLORS.random().hex,
            hasBackpack = Random.nextBoolean(),
            backpackColor = BACKPACK_COLORS.random().hex,
            headwear = if (Random.nextFloat() > 0.7f) HEADWEAR_STYLES.drop(1).random().id else "none",
            headwearColor = CLOTHING_COLORS.random().hex,
            topStyle = TOP_STYLES.random().id,
            topColor = CLOTHING_COLORS.random().hex,
            bottomStyle = BOTTOM_STYLES.random().id,
            bottomColor = CLOTHING_COLORS.take(5).random().hex,
            shoesStyle = SHOE_STYLES.random().id,
            shoesColor = CLOTHING_COLORS.random().hex,
            bgStyle = BG_STYLES.random().first
        )
    }
}
