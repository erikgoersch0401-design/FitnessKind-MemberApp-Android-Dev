package com.example.fitnesskindv6

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.io.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * FitnessKind BitMe v3.0 – Hochwertiger nativer 3D-Look Avatar-Renderer (SceneView/Filament-frei).
 *
 * Lizenz & Herkunft (dokumentiert in docs/memory/BITME_ASSETS_LICENSE_2026-12-19.md):
 * 100 % eigene, lizenzfreie FitnessKind Eigenentwicklung mit 3-Punkt-Licht-/Schatten-Shading,
 * weichen Uebergaengen, Tiefenwirkung, 12 Archetypen (m1-m6 / f1-f6), Fashion/Kleiderschrank/Avatar,
 * Posen, Selfie und Szenerien. 1:1 kompatibel mit WebToolFK / WebApp / Windows Member App.
 */
data class SavedBitMeOutfit(
    val id: String = "",
    val name: String = "",
    val patch: Map<String, Any> = emptyMap()
) : Serializable

data class BitMeProfileData(
    val version: Int = 3,
    val archetype: String = "m1",
    val gender: String = "m",
    val bodyShape: String = "athletic",
    val heightScale: Float = 1.0f,
    val skinTone: String = "#E7B58E",
    val faceShape: String = "oval",
    val earStyle: String = "standard",
    val earAccessory: String = "none",
    val hairStyle: String = "short_sport",
    val hairColor: String = "#332118",
    val hairHighlightColor: String = "",
    val eyeStyle: String = "natural",
    val eyeColor: String = "#4D2F1A",
    val eyebrowStyle: String = "natural",
    val noseStyle: String = "straight",
    val mouthStyle: String = "smile",
    val beardStyle: String = "none",
    val beardColor: String = "#332118",
    val piercingEar: String = "none",
    val piercingNose: String = "none",
    val piercingBrow: String = "none",
    val piercingColor: String = "#E2E8F0",
    val hasFreckles: Boolean = false,
    val hasWrinkles: Boolean = false,
    val topStyle: String = "tshirt",
    val topColor: String = "#F1F5F9",
    val jacketStyle: String = "zip_jacket",
    val jacketColor: String = "#CBB799",
    val bottomStyle: String = "jeans",
    val bottomColor: String = "#294166",
    val shoesStyle: String = "sneakers",
    val shoesColor: String = "#F1F5F9",
    val glassesStyle: String = "none",
    val glassesColor: String = "#16181F",
    val glassesTinted: Boolean = false,
    val headwear: String = "none",
    val headwearColor: String = "#B89F7D",
    val watchSide: String = "left",
    val watchColor: String = "#16181F",
    val hasBackpack: Boolean = false,
    val backpackColor: String = "#262B36",
    val jewelry: String = "none",
    val petStyle: String = "none",
    val petColor: String = "#D49A6A",
    val pose: String = "stand",
    val cameraView: String = "full",
    val bgStyle: String = "aurora",
    val selfiePose: String = "smile_wave",
    val selfieCamera: String = "face",
    val selfieBg: String = "use_scene",
    val savedOutfits: List<SavedBitMeOutfit> = emptyList(),
    val promptUsed: String = "",
    val updatedAt: Long = 0L,
    val cloudModelId: String = "",
    val cloudModelTitle: String = "",
    val cloudSpriteFullUrl: String = "",
    val cloudSpriteHeadUrl: String = "",
    val cloudCatalogVersion: String = "",
    val cloudSyncedAtBerlin: String = ""
) : Serializable {

    // Kompaktes Cloud-Schema (27-28 Top-Level-Keys, Firestore Rules <= 35 Keys, 1:1 kompatibel mit WebApp & Windows)
    fun toFirestoreMap(): Map<String, Any> {
        val base = linkedMapOf<String, Any>(
            "version" to version.coerceAtLeast(3),
            "engineVersion" to "3.2.0",
            "license" to "FitnessKind Eigenentwicklung (lizenzfrei)",
            "archetype" to archetype,
            "gender" to gender,
            "bodyShape" to bodyShape,
            "heightScale" to heightScale.toDouble(),
            "skinTone" to skinTone,
            "hairStyle" to hairStyle,
            "hairColor" to hairColor,
            "eyeColor" to eyeColor,
            "topStyle" to topStyle,
            "topColor" to topColor,
            "bottomStyle" to bottomStyle,
            "bottomColor" to bottomColor,
            "shoesStyle" to shoesStyle,
            "shoesColor" to shoesColor,
            "bgStyle" to bgStyle,
            "pose" to pose,
            "cameraView" to cameraView,
            "outputFormat" to "png",
            "savedOutfits" to savedOutfits.take(20).map { o ->
                mapOf("id" to o.id, "name" to o.name, "patch" to o.patch)
            },
            "updatedAt" to updatedAt,
            "face" to mapOf(
                "faceShape" to faceShape,
                "earStyle" to earStyle,
                "earAccessory" to earAccessory,
                "hairHighlightColor" to hairHighlightColor,
                "eyeStyle" to eyeStyle,
                "eyebrowStyle" to eyebrowStyle,
                "noseStyle" to noseStyle,
                "mouthStyle" to mouthStyle,
                "beardStyle" to beardStyle,
                "beardColor" to beardColor,
                "piercingEar" to piercingEar,
                "piercingNose" to piercingNose,
                "piercingBrow" to piercingBrow,
                "piercingColor" to piercingColor,
                "hasFreckles" to hasFreckles,
                "hasWrinkles" to hasWrinkles
            ),
            "layer" to mapOf(
                "jacketStyle" to jacketStyle,
                "jacketColor" to jacketColor
            ),
            "acc" to mapOf(
                "glassesStyle" to glassesStyle,
                "glassesColor" to glassesColor,
                "glassesTinted" to glassesTinted,
                "headwear" to headwear,
                "headwearColor" to headwearColor,
                "watchSide" to watchSide,
                "watchColor" to watchColor,
                "hasBackpack" to hasBackpack,
                "backpackColor" to backpackColor,
                "jewelry" to jewelry,
                "petStyle" to petStyle,
                "petColor" to petColor
            ),
            "selfie" to mapOf(
                "selfiePose" to selfiePose,
                "selfieCamera" to selfieCamera,
                "selfieBg" to selfieBg
            )
        )
        if (cloudSpriteFullUrl.isNotBlank() || cloudModelId.isNotBlank()) {
            base["cloudModel"] = mapOf(
                "modelId" to cloudModelId,
                "title" to cloudModelTitle,
                "spriteFullUrl" to cloudSpriteFullUrl,
                "spriteHeadUrl" to cloudSpriteHeadUrl,
                "catalogVersion" to cloudCatalogVersion,
                "syncedAtBerlin" to cloudSyncedAtBerlin
            )
        }
        return base
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromMap(map: Map<String, Any>?): BitMeProfileData {
            if (map == null) return BitMeProfileData()
            val merged = HashMap<String, Any>(map)
            (map["face"] as? Map<String, Any>)?.let { merged.putAll(it) }
            (map["layer"] as? Map<String, Any>)?.let { merged.putAll(it) }
            (map["acc"] as? Map<String, Any>)?.let { merged.putAll(it) }
            (map["selfie"] as? Map<String, Any>)?.let { merged.putAll(it) }

            fun str(k: String, d: String) = (merged[k] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: d
            fun strAllowEmpty(k: String, d: String) = (merged[k] as? String)?.trim() ?: d
            fun bool(k: String, d: Boolean) = (merged[k] as? Boolean) ?: d

            val ver = (merged["version"] as? Number)?.toInt() ?: 1
            val ts = (merged["updatedAt"] as? Number)?.toLong() ?: 0L
            val hScale = ((merged["heightScale"] as? Number)?.toFloat() ?: 1.0f).coerceIn(0.92f, 1.08f)

            var topStyle = str("topStyle", "tshirt")
            var topColor = str("topColor", "#F1F5F9")
            var jacketStyle = str("jacketStyle", if (ver < 3) "zip_jacket" else "none")
            var jacketColor = str("jacketColor", "#CBB799")
            if (ver < 3 && topColor.equals("#CC1818", ignoreCase = true) && merged["jacketStyle"] == null) {
                topColor = "#F1F5F9"
                jacketStyle = "zip_jacket"
                jacketColor = "#CBB799"
            }
            if (topStyle == "tank") topStyle = "tank_top"
            if (topStyle == "zip_jacket") {
                topStyle = "tshirt"
                jacketStyle = "zip_jacket"
            }

            var bg = str("bgStyle", "aurora")
            bg = when (bg) {
                "dark_studio" -> "studio"
                "gym_red" -> "gradient_crimson"
                "light_clean" -> "gradient_slate"
                "blue_energy" -> "aurora"
                else -> bg
            }

            var shoes = str("shoesStyle", "sneakers")
            if (shoes == "trainer") shoes = "sneakers"
            var glasses = str("glassesStyle", "none")
            if (glasses == "square") glasses = "wayfarer"

            val rawOutfits = (merged["savedOutfits"] as? List<*>)?.mapNotNull { entry ->
                val m = entry as? Map<String, Any> ?: return@mapNotNull null
                val id = (m["id"] as? String).orEmpty()
                val name = (m["name"] as? String).orEmpty()
                val patch = (m["patch"] as? Map<String, Any>) ?: emptyMap()
                if (name.isBlank()) null else SavedBitMeOutfit(id, name, patch)
            } ?: emptyList()

            val hairCol = str("hairColor", "#332118")
            val cm = map["cloudModel"] as? Map<String, Any>
            fun cmStr(k: String, flatKey: String = ""): String {
                val v = (cm?.get(k) as? String)?.trim().orEmpty()
                if (v.isNotEmpty()) return v
                return if (flatKey.isNotEmpty()) strAllowEmpty(flatKey, "") else ""
            }
            return BitMeProfileData(
                version = ver.coerceAtLeast(3),
                archetype = str("archetype", "m1"),
                gender = str("gender", "m"),
                bodyShape = str("bodyShape", "athletic"),
                heightScale = hScale,
                skinTone = str("skinTone", "#E7B58E"),
                faceShape = str("faceShape", "oval"),
                earStyle = str("earStyle", "standard"),
                earAccessory = str("earAccessory", "none"),
                hairStyle = str("hairStyle", "short_sport"),
                hairColor = hairCol,
                hairHighlightColor = strAllowEmpty("hairHighlightColor", ""),
                eyeStyle = str("eyeStyle", "natural"),
                eyeColor = str("eyeColor", "#4D2F1A"),
                eyebrowStyle = str("eyebrowStyle", "natural"),
                noseStyle = str("noseStyle", "straight"),
                mouthStyle = str("mouthStyle", "smile"),
                beardStyle = str("beardStyle", "none"),
                beardColor = str("beardColor", hairCol),
                piercingEar = str("piercingEar", "none"),
                piercingNose = str("piercingNose", "none"),
                piercingBrow = str("piercingBrow", "none"),
                piercingColor = str("piercingColor", "#E2E8F0"),
                hasFreckles = bool("hasFreckles", false),
                hasWrinkles = bool("hasWrinkles", false),
                topStyle = topStyle,
                topColor = topColor,
                jacketStyle = jacketStyle,
                jacketColor = jacketColor,
                bottomStyle = str("bottomStyle", "jeans"),
                bottomColor = str("bottomColor", "#294166"),
                shoesStyle = shoes,
                shoesColor = str("shoesColor", "#F1F5F9"),
                glassesStyle = glasses,
                glassesColor = str("glassesColor", "#16181F"),
                glassesTinted = bool("glassesTinted", false),
                headwear = str("headwear", "none"),
                headwearColor = str("headwearColor", "#B89F7D"),
                watchSide = str("watchSide", "left"),
                watchColor = str("watchColor", "#16181F"),
                hasBackpack = bool("hasBackpack", false),
                backpackColor = str("backpackColor", "#262B36"),
                jewelry = str("jewelry", "none"),
                petStyle = str("petStyle", "none"),
                petColor = str("petColor", "#D49A6A"),
                pose = str("pose", "stand"),
                cameraView = str("cameraView", "full"),
                bgStyle = bg,
                selfiePose = str("selfiePose", "smile_wave"),
                selfieCamera = str("selfieCamera", "face"),
                selfieBg = str("selfieBg", "use_scene"),
                savedOutfits = rawOutfits,
                promptUsed = strAllowEmpty("promptUsed", ""),
                updatedAt = ts,
                cloudModelId = cmStr("modelId", "cloudModelId"),
                cloudModelTitle = cmStr("title", "cloudModelTitle"),
                cloudSpriteFullUrl = cmStr("spriteFullUrl", "cloudSpriteFullUrl"),
                cloudSpriteHeadUrl = cmStr("spriteHeadUrl", "cloudSpriteHeadUrl"),
                cloudCatalogVersion = cmStr("catalogVersion", "cloudCatalogVersion"),
                cloudSyncedAtBerlin = cmStr("syncedAtBerlin", "cloudSyncedAtBerlin")
            )
        }
    }
}

data class BitMeOption(val id: String, val label: String, val hex: String = "")
data class BitMeArchetype(
    val id: String,
    val label: String,
    val gender: String,
    val bodyShape: String,
    val heightScale: Float,
    val skinTone: String,
    val hairStyle: String,
    val hairColor: String,
    val eyebrowStyle: String,
    val mouthStyle: String,
    val beardStyle: String
)
data class BitMeFashionPreset(
    val id: String,
    val label: String,
    val group: String,
    val apply: (BitMeProfileData) -> BitMeProfileData
)

object BitMeRenderer {

    val skinTones = listOf(
        BitMeOption("s1", "Porzellan", "#FCE2CF"),
        BitMeOption("s2", "Hell", "#F5CCB0"),
        BitMeOption("s3", "Warm-Hell", "#E7B58E"),
        BitMeOption("s4", "Gold-Mittel", "#D59A6A"),
        BitMeOption("s5", "Gebräunt", "#B87B4C"),
        BitMeOption("s6", "Karamell", "#935A34"),
        BitMeOption("s7", "Espresso", "#6D3F22"),
        BitMeOption("s8", "Tiefbraun", "#4A2915")
    )

    val archetypes = listOf(
        BitMeArchetype("m1", "M1 Athlet", "m", "athletic", 1.00f, "#E7B58E", "short_sport", "#332118", "sport", "smile", "stubble"),
        BitMeArchetype("m2", "M2 Coach", "m", "broad", 1.04f, "#D59A6A", "undercut", "#16181F", "thick", "determined", "short_boxed"),
        BitMeArchetype("m3", "M3 Runner", "m", "slim", 1.00f, "#F5CCB0", "quiff", "#DFB956", "natural", "broad_smile", "none"),
        BitMeArchetype("m4", "M4 Urban", "m", "athletic", 1.02f, "#935A34", "curly", "#16181F", "thick", "smirk", "goatee"),
        BitMeArchetype("m5", "M5 Classic", "m", "athletic", 0.98f, "#FCE2CF", "side_part", "#65422A", "natural", "smile", "none"),
        BitMeArchetype("m6", "M6 Power", "m", "broad", 1.06f, "#6D3F22", "bald", "#16181F", "sport", "broad_smile", "full_beard"),
        BitMeArchetype("f1", "F1 Fit", "f", "athletic", 0.98f, "#F5CCB0", "ponytail", "#65422A", "arched", "smile", "none"),
        BitMeArchetype("f2", "F2 Studio", "f", "slim", 0.96f, "#E7B58E", "long_waves", "#DFB956", "soft", "broad_smile", "none"),
        BitMeArchetype("f3", "F3 Yoga", "f", "slim", 0.95f, "#D59A6A", "high_bun", "#16181F", "arched", "smile", "none"),
        BitMeArchetype("f4", "F4 Street", "f", "curvy", 0.98f, "#935A34", "curly", "#16181F", "thick", "laugh", "none"),
        BitMeArchetype("f5", "F5 Energy", "f", "athletic", 1.00f, "#FCE2CF", "long_straight", "#B53620", "natural", "selfie_grin", "none"),
        BitMeArchetype("f6", "F6 Pro", "f", "curvy", 1.02f, "#6D3F22", "braids", "#16181F", "arched", "smile", "none")
    )

    val hairStyles = listOf(
        BitMeOption("short_sport", "Kurz Sport"),
        BitMeOption("undercut", "Undercut"),
        BitMeOption("quiff", "Volumen"),
        BitMeOption("side_part", "Seitenscheitel"),
        BitMeOption("curly", "Locken"),
        BitMeOption("wavy_mid", "Mittel Wellig"),
        BitMeOption("long_straight", "Lang Glatt"),
        BitMeOption("long_waves", "Lang Wellig"),
        BitMeOption("ponytail", "Zopf"),
        BitMeOption("high_bun", "Dutt"),
        BitMeOption("braids", "Flechtzopf"),
        BitMeOption("bald", "Glatze")
    )

    val hairColors = listOf(
        BitMeOption("black", "Schwarz", "#16181F"),
        BitMeOption("dark_brown", "Dunkelbraun", "#332118"),
        BitMeOption("brown", "Braun", "#65422A"),
        BitMeOption("chestnut", "Kastanie", "#7D3B22"),
        BitMeOption("blonde", "Blond", "#DFB956"),
        BitMeOption("honey", "Honigblond", "#C89643"),
        BitMeOption("platinum", "Platin", "#EFE3BE"),
        BitMeOption("red", "Rot", "#B53620"),
        BitMeOption("copper", "Kupfer", "#CC6C2E"),
        BitMeOption("gray", "Grau", "#8E96A3"),
        BitMeOption("silver", "Silber", "#DBE1E8"),
        BitMeOption("blue", "Ozeanblau", "#2563EB"),
        BitMeOption("violet", "Violett", "#7C3AED"),
        BitMeOption("emerald", "Smaragd", "#059669")
    )

    val highlightColors = listOf(
        BitMeOption("none", "Ohne", ""),
        BitMeOption("gold", "Gold", "#F5D77F"),
        BitMeOption("platinum", "Platin", "#F8F1D5"),
        BitMeOption("copper", "Kupfer", "#E07A3B"),
        BitMeOption("crimson", "Rot", "#E11D48"),
        BitMeOption("cyan", "Eisblau", "#38BDF8"),
        BitMeOption("lavender", "Lavendel", "#A78BFA")
    )

    val eyeStyles = listOf(
        BitMeOption("natural", "Natürlich"),
        BitMeOption("sport", "Sportlich"),
        BitMeOption("almond", "Mandelform"),
        BitMeOption("wide", "Offen"),
        BitMeOption("relaxed", "Entspannt"),
        BitMeOption("wink", "Zwinkern")
    )

    val eyeColors = listOf(
        BitMeOption("brown", "Braun", "#4D2F1A"),
        BitMeOption("hazel", "Haselnuss", "#7C5832"),
        BitMeOption("amber", "Bernstein", "#B45309"),
        BitMeOption("blue", "Blau", "#2563EB"),
        BitMeOption("ice", "Eisblau", "#0EA5E9"),
        BitMeOption("green", "Grün", "#15803D"),
        BitMeOption("gray", "Grau", "#64748B"),
        BitMeOption("dark", "Schwarz", "#1E293B")
    )

    val eyebrowStyles = listOf(
        BitMeOption("natural", "Natürlich"),
        BitMeOption("arched", "Geschwungen"),
        BitMeOption("thick", "Markant"),
        BitMeOption("sport", "Dynamisch"),
        BitMeOption("soft", "Sanft")
    )

    val noseStyles = listOf(
        BitMeOption("straight", "Gerade"),
        BitMeOption("button", "Fein"),
        BitMeOption("defined", "Markant"),
        BitMeOption("wide", "Kräftig")
    )

    val mouthStyles = listOf(
        BitMeOption("smile", "Freundlich"),
        BitMeOption("broad_smile", "Breites Lächeln"),
        BitMeOption("laugh", "Lachen"),
        BitMeOption("selfie_grin", "Selfie-Grinsen"),
        BitMeOption("smirk", "Cool"),
        BitMeOption("determined", "Fokussiert"),
        BitMeOption("neutral", "Neutral")
    )

    val beardStyles = listOf(
        BitMeOption("none", "Kein Bart"),
        BitMeOption("stubble", "Dreitagebart"),
        BitMeOption("short_boxed", "Kurz-Bart"),
        BitMeOption("full_beard", "Vollbart"),
        BitMeOption("goatee", "Kinnbart"),
        BitMeOption("mustache", "Schnurrbart")
    )

    val topStyles = listOf(
        BitMeOption("tshirt", "T-Shirt"),
        BitMeOption("athletic_tee", "Sport-Shirt"),
        BitMeOption("hoodie", "Hoodie"),
        BitMeOption("sweater", "Pullover"),
        BitMeOption("polo", "Polo"),
        BitMeOption("tank_top", "Tanktop"),
        BitMeOption("longsleeve", "Longsleeve"),
        BitMeOption("crop_top", "Sport-Crop")
    )

    val jacketStyles = listOf(
        BitMeOption("none", "Keine Jacke"),
        BitMeOption("zip_jacket", "Zip-Jacke"),
        BitMeOption("bomber", "Bomberjacke"),
        BitMeOption("track_jacket", "Trainingsjacke"),
        BitMeOption("denim_jacket", "Jeansjacke"),
        BitMeOption("coach_vest", "Coach-Weste"),
        BitMeOption("leather_jacket", "Bikerjacke")
    )

    val pantsStyles = listOf(
        BitMeOption("jeans", "Jeans"),
        BitMeOption("joggers", "Jogger"),
        BitMeOption("cargo", "Cargo-Hose"),
        BitMeOption("shorts", "Sport-Shorts"),
        BitMeOption("leggings", "Leggings")
    )

    val dressStyles = listOf(
        BitMeOption("pleated_skirt", "Faltenrock"),
        BitMeOption("sport_dress", "Sport-Kleid"),
        BitMeOption("casual_dress", "Freizeit-Kleid"),
        BitMeOption("leggings", "Leggings")
    )

    val shoeStyles = listOf(
        BitMeOption("sneakers", "Sneaker"),
        BitMeOption("running", "Laufschuh"),
        BitMeOption("high_tops", "High-Tops"),
        BitMeOption("boots", "Boots"),
        BitMeOption("loafers", "Casual"),
        BitMeOption("slides", "Studio-Slides")
    )

    val glassesStyles = listOf(
        BitMeOption("none", "Keine Brille"),
        BitMeOption("wayfarer", "Klassik"),
        BitMeOption("sport", "Sportbrille"),
        BitMeOption("round", "Rund"),
        BitMeOption("aviator", "Pilot"),
        BitMeOption("cat_eye", "Modern-Slim")
    )

    val headwearStyles = listOf(
        BitMeOption("none", "Ohne"),
        BitMeOption("cap", "Cap"),
        BitMeOption("beanie", "Beanie"),
        BitMeOption("bucket_hat", "Bucket Hat"),
        BitMeOption("headband", "Stirnband"),
        BitMeOption("visor", "Sport-Visor")
    )

    val watchSides = listOf(
        BitMeOption("none", "Keine Uhr"),
        BitMeOption("left", "Links"),
        BitMeOption("right", "Rechts"),
        BitMeOption("both", "Beide")
    )

    val jewelryStyles = listOf(
        BitMeOption("none", "Kein Schmuck"),
        BitMeOption("chain_silver", "Silberkette"),
        BitMeOption("chain_gold", "Goldkette"),
        BitMeOption("earrings_stud", "Ohrstecker"),
        BitMeOption("earrings_hoop", "Creolen"),
        BitMeOption("necklace_and_studs", "Kette + Stecker")
    )

    val clothingColors = listOf(
        BitMeOption("white", "Weiß", "#F1F5F9"),
        BitMeOption("sand", "Sand-Beige", "#CBB799"),
        BitMeOption("charcoal", "Anthrazit", "#262B36"),
        BitMeOption("black", "Schwarz", "#14161C"),
        BitMeOption("indigo", "Denim", "#294166"),
        BitMeOption("navy", "Navy", "#1E3A5F"),
        BitMeOption("olive", "Oliv", "#4A5D3B"),
        BitMeOption("slate", "Steingrau", "#64748B"),
        BitMeOption("fk_red", "FK Akzent-Rot", "#CC1818"),
        BitMeOption("burgundy", "Bordeaux", "#7F1D1D"),
        BitMeOption("teal", "Petrol", "#0F766E"),
        BitMeOption("cobalt", "Kobalt", "#2563EB"),
        BitMeOption("amber", "Senf-Gold", "#D97706"),
        BitMeOption("sage", "Salbei", "#6B8E78")
    )

    val accColors = listOf(
        BitMeOption("black", "Schwarz", "#16181F"),
        BitMeOption("yellow", "Gelb", "#EAB308"),
        BitMeOption("sand", "Beige", "#B89F7D"),
        BitMeOption("silver", "Silber", "#CBD5E1"),
        BitMeOption("gold", "Gold", "#D97706"),
        BitMeOption("red", "FK Rot", "#CC1818"),
        BitMeOption("navy", "Navy", "#1E3A8A"),
        BitMeOption("olive", "Oliv", "#4D5D3B"),
        BitMeOption("white", "Weiß", "#F1F5F9")
    )

    val bodyShapes = listOf(
        BitMeOption("slim", "Schlank"),
        BitMeOption("lean_fit", "Definiert"),
        BitMeOption("athletic", "Athletisch"),
        BitMeOption("broad", "Kräftig"),
        BitMeOption("curvy", "Kurvig")
    )

    val faceShapes = listOf(
        BitMeOption("oval", "Oval"),
        BitMeOption("round", "Weich Rund"),
        BitMeOption("square", "Markant"),
        BitMeOption("heart", "Herzform"),
        BitMeOption("diamond", "Schmal")
    )

    val earStyles = listOf(
        BitMeOption("standard", "Normal"),
        BitMeOption("small", "Klein"),
        BitMeOption("large", "Groß"),
        BitMeOption("pointed", "Spitz")
    )

    val earAccessories = listOf(
        BitMeOption("none", "Ohne"),
        BitMeOption("hearing_left", "Hörgerät L"),
        BitMeOption("hearing_right", "Hörgerät R"),
        BitMeOption("hearing_both", "Hörgerät L+R")
    )

    val piercingEarStyles = listOf(
        BitMeOption("none", "Kein Ohr-Piercing"),
        BitMeOption("stud", "Ohrstecker"),
        BitMeOption("ring", "Ohr-Ring"),
        BitMeOption("double_ring", "Doppel-Ring"),
        BitMeOption("helix", "Helix-Cuff")
    )

    val piercingNoseStyles = listOf(
        BitMeOption("none", "Kein Nasen-Piercing"),
        BitMeOption("stud", "Nasen-Stecker"),
        BitMeOption("ring", "Nasen-Ring"),
        BitMeOption("septum", "Septum")
    )

    val piercingBrowStyles = listOf(
        BitMeOption("none", "Kein Brauen-Piercing"),
        BitMeOption("barbell", "Brauen-Stecker"),
        BitMeOption("ring", "Brauen-Ring")
    )

    val piercingColors = listOf(
        BitMeOption("silver", "Silber", "#E2E8F0"),
        BitMeOption("gold", "Gold", "#F59E0B"),
        BitMeOption("rosegold", "Roségold", "#F4A3A8"),
        BitMeOption("black", "Schwarz", "#16181F"),
        BitMeOption("fk_red", "FK Akzent", "#CC1818")
    )

    val petStyles = listOf(
        BitMeOption("none", "Kein Haustier"),
        BitMeOption("dog_puppy", "Hund (Welpe)"),
        BitMeOption("cat", "Katze"),
        BitMeOption("shiba", "Sport-Hund"),
        BitMeOption("bunny", "Kaninchen"),
        BitMeOption("parrot", "Papagei")
    )

    val petColors = listOf(
        BitMeOption("caramel", "Karamell", "#D49A6A"),
        BitMeOption("espresso", "Schoko", "#4A3327"),
        BitMeOption("snow", "Schneeweiß", "#F1F5F9"),
        BitMeOption("ginger", "Fuchsrot", "#C86D32"),
        BitMeOption("slate", "Silbergrau", "#64748B"),
        BitMeOption("emerald", "Smaragd", "#10B981")
    )

    data class SelfiePreset(val id: String, val label: String, val pose: String, val mouth: String, val eye: String)
    val selfiePoses = listOf(
        SelfiePreset("smile_wave", "Freundlich", "wave", "broad_smile", "natural"),
        SelfiePreset("peace_wink", "Peace & Zwinkern", "peace", "smile", "wink"),
        SelfiePreset("thumbs_grin", "Daumen hoch", "thumbs_up", "broad_smile", "wide"),
        SelfiePreset("selfie_classic", "Selfie-Hand", "selfie", "selfie_grin", "natural"),
        SelfiePreset("happy_laugh", "Lachen", "cheer", "laugh", "relaxed"),
        SelfiePreset("sport_focus", "Fokus", "arms_crossed", "determined", "sport"),
        SelfiePreset("cool_smirk", "Cool", "stand", "smirk", "relaxed"),
        SelfiePreset("gym_pump", "Training", "training", "broad_smile", "sport")
    )

    val poses = listOf(
        BitMeOption("stand", "Stehen"),
        BitMeOption("sit", "Sitzen"),
        BitMeOption("wave", "Winken"),
        BitMeOption("thumbs_up", "Daumen hoch"),
        BitMeOption("training", "Training"),
        BitMeOption("selfie", "Selfie-Pose"),
        BitMeOption("peace", "Peace"),
        BitMeOption("arms_crossed", "Stark"),
        BitMeOption("cheer", "Jubel")
    )

    val scenesPlaces = listOf(
        BitMeOption("aurora", "Nordlicht"),
        BitMeOption("cozy_room", "Lounge"),
        BitMeOption("studio", "Fitness-Studio"),
        BitMeOption("park", "Stadtpark"),
        BitMeOption("beach", "Strand"),
        BitMeOption("city", "Skyline")
    )

    val scenesGradients = listOf(
        BitMeOption("gradient_sky", "Pastell-Himmel"),
        BitMeOption("gradient_sunset", "Abendrot"),
        BitMeOption("gradient_slate", "Neutral Edel"),
        BitMeOption("gradient_crimson", "FK Akzent"),
        BitMeOption("transparent", "Transparent")
    )

    val scenes = scenesPlaces + scenesGradients

    val fashionPresets = listOf(
        BitMeFashionPreset("urban_layer", "Urban Layer", "street") { c ->
            c.copy(topStyle = "tshirt", topColor = "#F1F5F9", jacketStyle = "zip_jacket", jacketColor = "#CBB799", bottomStyle = "jeans", bottomColor = "#294166", shoesStyle = "sneakers", shoesColor = "#F1F5F9", headwear = "cap", headwearColor = "#B89F7D", glassesStyle = "wayfarer", glassesColor = "#16181F", glassesTinted = true)
        },
        BitMeFashionPreset("fk_pro_athlete", "FK Pro Athlete", "sport") { c ->
            c.copy(topStyle = "athletic_tee", topColor = "#262B36", jacketStyle = "none", bottomStyle = "joggers", bottomColor = "#14161C", shoesStyle = "running", shoesColor = "#F1F5F9", watchSide = "left", watchColor = "#CC1818", headwear = "none", glassesStyle = "none")
        },
        BitMeFashionPreset("fk_studio_coach", "Studio Coach", "sport") { c ->
            c.copy(topStyle = "longsleeve", topColor = "#F1F5F9", jacketStyle = "coach_vest", jacketColor = "#1E293B", bottomStyle = "joggers", bottomColor = "#262B36", shoesStyle = "running", shoesColor = "#262B36", watchSide = "left", watchColor = "#16181F", headwear = "none")
        },
        BitMeFashionPreset("fk_runner", "Outdoor Runner", "sport") { c ->
            c.copy(topStyle = "athletic_tee", topColor = "#F1F5F9", jacketStyle = "track_jacket", jacketColor = "#0F766E", bottomStyle = "shorts", bottomColor = "#14161C", shoesStyle = "running", shoesColor = "#F1F5F9", glassesStyle = "sport", glassesColor = "#EAB308", glassesTinted = true, headwear = "visor", headwearColor = "#16181F")
        },
        BitMeFashionPreset("fk_yoga_flow", "Studio Flow", "sport") { c ->
            c.copy(topStyle = "crop_top", topColor = "#6B8E78", jacketStyle = "none", bottomStyle = "leggings", bottomColor = "#14161C", shoesStyle = "running", shoesColor = "#F1F5F9", headwear = "headband", headwearColor = "#F1F5F9", watchSide = "right", watchColor = "#CBD5E1")
        },
        BitMeFashionPreset("fk_power_lift", "Power Lift", "sport") { c ->
            c.copy(topStyle = "tank_top", topColor = "#14161C", jacketStyle = "none", bottomStyle = "shorts", bottomColor = "#262B36", shoesStyle = "high_tops", shoesColor = "#CC1818", hasBackpack = true, backpackColor = "#16181F", watchSide = "both", watchColor = "#16181F")
        },
        BitMeFashionPreset("street_bomber", "Street Bomber", "street") { c ->
            c.copy(topStyle = "hoodie", topColor = "#262B36", jacketStyle = "bomber", jacketColor = "#4A5D3B", bottomStyle = "cargo", bottomColor = "#14161C", shoesStyle = "high_tops", shoesColor = "#F1F5F9", headwear = "beanie", headwearColor = "#16181F", jewelry = "chain_silver")
        },
        BitMeFashionPreset("denim_casual", "Denim Casual", "casual") { c ->
            c.copy(topStyle = "tshirt", topColor = "#F1F5F9", jacketStyle = "denim_jacket", jacketColor = "#294166", bottomStyle = "jeans", bottomColor = "#14161C", shoesStyle = "sneakers", shoesColor = "#F1F5F9", glassesStyle = "round", glassesColor = "#D97706", glassesTinted = false)
        },
        BitMeFashionPreset("smart_evening", "Smart Night", "casual") { c ->
            c.copy(topStyle = "sweater", topColor = "#64748B", jacketStyle = "leather_jacket", jacketColor = "#14161C", bottomStyle = "jeans", bottomColor = "#1E3A5F", shoesStyle = "boots", shoesColor = "#14161C", jewelry = "chain_gold", watchSide = "left", watchColor = "#D97706")
        },
        BitMeFashionPreset("sport_dress_chic", "Active Dress", "sport") { c ->
            c.copy(topStyle = "tshirt", topColor = "#1E3A5F", jacketStyle = "none", bottomStyle = "sport_dress", bottomColor = "#1E3A5F", shoesStyle = "sneakers", shoesColor = "#F1F5F9", jewelry = "earrings_stud", watchSide = "left", watchColor = "#CBD5E1", headwear = "none")
        }
    )

    private fun parseHex(hex: String, fallback: Int = Color.DKGRAY): Int {
        return try { Color.parseColor(hex) } catch (_: Exception) { fallback }
    }

    private fun shadeColor(color: Int, factor: Float): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return if (factor >= 0f) {
            Color.rgb(
                (r + (255 - r) * factor).roundToInt().coerceIn(0, 255),
                (g + (255 - g) * factor).roundToInt().coerceIn(0, 255),
                (b + (255 - b) * factor).roundToInt().coerceIn(0, 255)
            )
        } else {
            val f = 1f + factor
            Color.rgb(
                (r * f).roundToInt().coerceIn(0, 255),
                (g * f).roundToInt().coerceIn(0, 255),
                (b * f).roundToInt().coerceIn(0, 255)
            )
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun cylinderShader(x1: Float, x2: Float, base: Int, boost: Float = 0.20f, shadow: Float = 0.25f): LinearGradient {
        return LinearGradient(
            x1, 0f, x2, 0f,
            intArrayOf(
                shadeColor(base, -shadow),
                shadeColor(base, boost),
                base,
                shadeColor(base, -(shadow * 1.15f)),
                shadeColor(base, 0.14f)
            ),
            floatArrayOf(0f, 0.32f, 0.62f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    private fun drawCapsule(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, radius: Float, paint: Paint) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        canvas.save()
        canvas.translate(x1, y1)
        canvas.rotate(deg)
        canvas.drawRoundRect(RectF(-radius, -radius, len + radius, radius), radius, radius, paint)
        canvas.restore()
    }

    fun randomize(current: BitMeProfileData): BitMeProfileData {
        val arch = archetypes.random()
        val preset = fashionPresets.random()
        val base = current.copy(
            archetype = arch.id,
            gender = arch.gender,
            bodyShape = arch.bodyShape,
            skinTone = skinTones.random().hex,
            hairStyle = hairStyles.random().id,
            hairColor = hairColors.random().hex,
            hairHighlightColor = if (Random.nextFloat() > 0.7f) highlightColors.random().hex else "",
            eyeStyle = eyeStyles.random().id,
            eyeColor = eyeColors.random().hex,
            mouthStyle = mouthStyles.random().id,
            beardStyle = if (arch.gender == "m") beardStyles.random().id else "none",
            pose = poses.random().id,
            bgStyle = scenes.filter { it.id != "transparent" }.random().id
        )
        return preset.apply(base)
    }

    private fun drawCloudSprite(
        canvas: Canvas,
        sprite: Bitmap,
        size: Float,
        cameraView: String,
        effBg: String
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val sw = sprite.width
        val sh = sprite.height
        if (sw <= 0 || sh <= 0) return

        // Sanfter Bodenschatten bei Ganzkoerper-Ansicht auf sichtbarem Hintergrund
        if (cameraView == "full" && effBg != "transparent") {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    size * 0.50f, size * 0.90f, size * 0.24f,
                    intArrayOf(Color.argb(95, 0, 0, 0), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.save()
            canvas.scale(1f, 0.30f, size * 0.50f, size * 0.90f)
            canvas.drawCircle(size * 0.50f, size * 0.90f, size * 0.24f, shadowPaint)
            canvas.restore()
        }

        val src = when (cameraView) {
            "upper" -> android.graphics.Rect(
                (sw * 0.14f).roundToInt(),
                (sh * 0.02f).roundToInt(),
                (sw * 0.86f).roundToInt(),
                (sh * 0.62f).roundToInt()
            )
            "lower" -> android.graphics.Rect(
                (sw * 0.16f).roundToInt(),
                (sh * 0.44f).roundToInt(),
                (sw * 0.84f).roundToInt(),
                (sh * 0.98f).roundToInt()
            )
            "shoes" -> android.graphics.Rect(
                (sw * 0.22f).roundToInt(),
                (sh * 0.72f).roundToInt(),
                (sw * 0.78f).roundToInt(),
                sh
            )
            else -> android.graphics.Rect(0, 0, sw, sh)
        }

        val dst = when (cameraView) {
            "face", "head", "selfie" -> RectF(size * 0.05f, size * 0.06f, size * 0.95f, size * 0.96f)
            else -> RectF(size * 0.06f, size * 0.06f, size * 0.94f, size * 0.94f)
        }
        canvas.drawBitmap(sprite, src, dst, paint)
    }

    fun render(
        cfg: BitMeProfileData,
        size: Int = 512,
        cameraView: String = cfg.cameraView,
        overrideBg: String? = null,
        forceUniformMap: Boolean = false,
        cloudSpriteBitmap: Bitmap? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val S = size.toFloat()

        val effBg = overrideBg ?: if (cameraView == "selfie" && cfg.selfieBg.isNotBlank() && cfg.selfieBg != "use_scene") cfg.selfieBg else cfg.bgStyle
        drawScene(canvas, effBg, S)

        // Cloud-Sprite Rendering (echte aus Cloud geladene 2D-PNG-Sprites ohne GLB/3D in der App, einheitliche Groesse)
        val resolvedSprite = cloudSpriteBitmap ?: BitMeCloudCatalog.getCachedSprite(
            BitMeCloudCatalog.selectSpriteUrlForView(cfg, cameraView)
        )
        if ((cfg.cloudSpriteFullUrl.isNotBlank() || cfg.cloudSpriteHeadUrl.isNotBlank()) && resolvedSprite != null) {
            drawCloudSprite(canvas, resolvedSprite, S, cameraView, effBg)
            return bmp
        }

        val isFemale = cfg.gender == "f"
        val shoulderMult = when (cfg.bodyShape) {
            "broad" -> 1.14f; "slim" -> 0.89f; "lean_fit" -> 0.96f; "curvy" -> 0.95f; else -> 1.03f
        }
        val waistMult = when (cfg.bodyShape) {
            "broad" -> 1.11f; "slim" -> 0.87f; "lean_fit" -> 0.90f; "curvy" -> 0.85f; else -> 0.96f
        }
        val hipMult = when (cfg.bodyShape) {
            "curvy" -> 1.17f; "broad" -> 1.09f; "slim" -> 0.89f; "lean_fit" -> 0.94f; else -> if (isFemale) 1.05f else 0.97f
        }
        val hScale = if (forceUniformMap) 1.0f else cfg.heightScale.coerceIn(0.92f, 1.08f)

        canvas.save()
        val scaleBase = S / 512f
        canvas.scale(scaleBase, scaleBase)

        when (cameraView) {
            "face" -> {
                canvas.translate(256f, 268f); canvas.scale(2.04f, 2.04f); canvas.translate(-256f, -142f)
            }
            "selfie" -> {
                if (cfg.selfieCamera == "upper") {
                    canvas.translate(256f, 262f); canvas.scale(1.48f, 1.48f); canvas.translate(-256f, -192f)
                } else {
                    canvas.translate(256f, 268f); canvas.scale(1.92f, 1.92f); canvas.translate(-256f, -150f)
                }
            }
            "upper" -> {
                canvas.translate(256f, 264f); canvas.scale(1.38f, 1.38f); canvas.translate(-256f, -200f)
            }
            "lower" -> {
                canvas.translate(256f, 256f); canvas.scale(1.48f, 1.48f); canvas.translate(-256f, -372f)
            }
            "shoes" -> {
                canvas.translate(256f, 256f); canvas.scale(1.95f, 1.95f); canvas.translate(-256f, -424f)
            }
            else -> {
                // Grosszuegiger Kopfraum oben, damit Top-Leiste niemals den Kopf beruehrt
                canvas.translate(256f, 474f); canvas.scale(0.89f, 0.89f * hScale); canvas.translate(-256f, -458f)
            }
        }

        val cx = 256f
        val skin = parseHex(cfg.skinTone, Color.parseColor("#E7B58E"))
        val skinDark = shadeColor(skin, -0.22f)
        val skinDeep = shadeColor(skin, -0.35f)
        val skinLight = shadeColor(skin, 0.18f)
        val hair = parseHex(cfg.hairColor, Color.parseColor("#332118"))
        val highlight = if (cfg.hairHighlightColor.isNotBlank()) parseHex(cfg.hairHighlightColor, 0) else 0
        val topCol = parseHex(cfg.topColor, Color.parseColor("#F1F5F9"))
        val jacketCol = parseHex(cfg.jacketColor, Color.parseColor("#CBB799"))
        val bottomCol = parseHex(cfg.bottomColor, Color.parseColor("#294166"))
        val shoeCol = parseHex(cfg.shoesColor, Color.parseColor("#F1F5F9"))
        val isDress = cfg.bottomStyle == "sport_dress" || cfg.bottomStyle == "casual_dress"
        val isSkirt = cfg.bottomStyle == "pleated_skirt"

        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Sitz-Hocker fuer Sitz-Pose
        if (cfg.pose == "sit" && (cameraView == "full" || cameraView == "lower")) {
            p.shader = LinearGradient(cx - 72f, 336f, cx + 72f, 462f, Color.parseColor("#334155"), Color.parseColor("#0F172A"), Shader.TileMode.CLAMP)
            canvas.drawRoundRect(RectF(cx - 68f, 344f, cx + 68f, 368f), 9f, 9f, p)
            p.shader = null
            p.color = Color.parseColor("#1E293B")
            canvas.drawRect(cx - 56f, 368f, cx - 44f, 460f, p)
            canvas.drawRect(cx + 44f, 368f, cx + 56f, 460f, p)
            p.color = Color.parseColor("#CC1818")
            canvas.drawRect(cx - 42f, 353f, cx + 42f, 357f, p)
        }

        // 1. Boden-Kontaktschatten
        if (cameraView == "full" || cameraView == "lower" || cameraView == "shoes") {
            p.shader = RadialGradient(cx, 464f, 74f, intArrayOf(Color.argb(120, 0, 0, 0), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(cx - 76f, 448f, cx + 76f, 480f), p)
            p.shader = null
        }

        // 2. Rucksack-Rueckseite
        if (cfg.hasBackpack) {
            val bp = parseHex(cfg.backpackColor, Color.parseColor("#262B36"))
            p.shader = cylinderShader(cx - 72f, cx + 72f, bp, 0.16f, 0.28f)
            canvas.drawRoundRect(RectF(cx - 64f, 212f, cx + 64f, 338f), 26f, 26f, p)
            p.shader = null
        }

        // 3. Haare hinten
        drawHairBack(canvas, cx, cfg.hairStyle, hair, highlight)

        // 4. Beine, Hose / Rock / Kleid & Schuhe
        val hipHalf = 37f * hipMult
        val legTopY = 326f
        val legMidY = 392f
        val ankleY = 446f
        val spread = if (cfg.pose == "training" || cfg.pose == "cheer") 8f else 3f
        val lx = cx - 22f - spread * 0.4f
        val rx = cx + 22f + spread * 0.4f

        if (isDress || isSkirt || cfg.bottomStyle == "shorts") {
            p.shader = cylinderShader(lx - 15f, lx + 15f, skin, 0.18f, 0.22f)
            drawCapsule(canvas, lx, legTopY + 12f, lx - 2f, ankleY, 13.5f, p)
            p.shader = cylinderShader(rx - 15f, rx + 15f, skin, 0.18f, 0.22f)
            drawCapsule(canvas, rx, legTopY + 12f, rx + 2f, ankleY, 13.5f, p)
            p.shader = null
        }

        if (cfg.bottomStyle == "shorts") {
            p.shader = cylinderShader(cx - hipHalf, cx + hipHalf, bottomCol, 0.16f, 0.28f)
            val sp = Path().apply {
                moveTo(cx - hipHalf, legTopY - 8f)
                lineTo(cx + hipHalf, legTopY - 8f)
                lineTo(cx + hipHalf + 5f, 386f)
                lineTo(cx + 6f, 386f)
                lineTo(cx, 356f)
                lineTo(cx - 6f, 386f)
                lineTo(cx - hipHalf - 5f, 386f)
                close()
            }
            canvas.drawPath(sp, p)
            p.shader = null
            p.color = Color.argb(185, 229, 9, 20)
            canvas.drawRect(cx - hipHalf - 1f, legTopY, cx - hipHalf + 2f, legTopY + 52f, p)
            canvas.drawRect(cx + hipHalf - 2f, legTopY, cx + hipHalf + 1f, legTopY + 52f, p)
        } else if (isSkirt || isDress) {
            p.shader = cylinderShader(cx - hipHalf - 16f, cx + hipHalf + 16f, bottomCol, 0.20f, 0.26f)
            val sk = Path().apply {
                moveTo(cx - hipHalf * 0.92f, legTopY - 12f)
                lineTo(cx + hipHalf * 0.92f, legTopY - 12f)
                quadTo(cx + hipHalf + 18f, 366f, cx + hipHalf + 14f, 398f)
                quadTo(cx, 406f, cx - hipHalf - 14f, 398f)
                quadTo(cx - hipHalf - 18f, 366f, cx - hipHalf * 0.92f, legTopY - 12f)
                close()
            }
            canvas.drawPath(sk, p)
            p.shader = null
        } else {
            val legRad = when (cfg.bottomStyle) { "leggings" -> 14f; "cargo" -> 18f; else -> 16.5f }
            p.shader = cylinderShader(cx - hipHalf, cx + hipHalf, bottomCol, 0.16f, 0.26f)
            canvas.drawRoundRect(RectF(cx - hipHalf, legTopY - 12f, cx + hipHalf, legTopY + 34f), 16f, 16f, p)
            p.shader = cylinderShader(lx - legRad, lx + legRad, bottomCol, 0.16f, 0.28f)
            drawCapsule(canvas, lx, legTopY + 10f, lx - 2f, ankleY, legRad, p)
            p.shader = cylinderShader(rx - legRad, rx + legRad, bottomCol, 0.16f, 0.28f)
            drawCapsule(canvas, rx, legTopY + 10f, rx + 2f, ankleY, legRad, p)
            p.shader = null
            // Knie-Weichfalte
            val crease = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 1.6f; color = Color.argb(46, 0, 0, 0)
            }
            canvas.drawLine(lx - 8f, legMidY, lx + 8f, legMidY + 2f, crease)
            canvas.drawLine(rx - 8f, legMidY + 2f, rx + 8f, legMidY, crease)
        }

        drawShoe(canvas, lx - 4f, ankleY + 8f, -1f, cfg.shoesStyle, shoeCol)
        drawShoe(canvas, rx + 4f, ankleY + 8f, 1f, cfg.shoesStyle, shoeCol)

        // 5. Arme & Posen
        val shHalf = (if (isFemale) 44f else 52f) * shoulderMult
        val torsoTopY = 212f
        val torsoBotY = 330f
        val armCol = if (cfg.jacketStyle != "none" && cfg.jacketStyle != "coach_vest") jacketCol
        else if (cfg.topStyle in listOf("tank_top", "tshirt", "athletic_tee", "polo", "crop_top")) skin
        else topCol
        val sleeveShort = cfg.jacketStyle == "none" && cfg.topStyle in listOf("tshirt", "athletic_tee", "polo", "crop_top")
        val watchCol = parseHex(cfg.watchColor, Color.parseColor("#16181F"))

        drawArmsForPose(
            canvas, cx, shHalf, torsoTopY, cfg.pose, armCol, skin, topCol, sleeveShort,
            cfg.watchSide == "left" || cfg.watchSide == "both",
            cfg.watchSide == "right" || cfg.watchSide == "both",
            watchCol
        )

        // 6. Torso (Oberteil + Jacken-Layer)
        val waistHalf = (if (isFemale) 34f else 42f) * waistMult
        val torsoColor = if (isDress) bottomCol else topCol
        val cropOffset = if (cfg.topStyle == "crop_top") -20f else 2f
        p.shader = cylinderShader(cx - shHalf, cx + shHalf, torsoColor, 0.20f, 0.24f)
        val tPath = Path().apply {
            moveTo(cx - shHalf, torsoTopY + 14f)
            quadTo(cx - shHalf + 4f, torsoTopY - 2f, cx - 22f, torsoTopY - 4f)
            lineTo(cx + 22f, torsoTopY - 4f)
            quadTo(cx + shHalf - 4f, torsoTopY - 2f, cx + shHalf, torsoTopY + 14f)
            quadTo(cx + waistHalf + 4f, (torsoTopY + torsoBotY) * 0.55f, cx + hipHalf, torsoBotY + cropOffset)
            quadTo(cx, torsoBotY + cropOffset + 8f, cx - hipHalf, torsoBotY + cropOffset)
            quadTo(cx - waistHalf - 4f, (torsoTopY + torsoBotY) * 0.55f, cx - shHalf, torsoTopY + 14f)
            close()
        }
        canvas.drawPath(tPath, p)
        p.shader = null

        if (cfg.topStyle == "crop_top" && !isDress && cfg.jacketStyle == "none") {
            p.shader = cylinderShader(cx - waistHalf, cx + waistHalf, skin, 0.16f, 0.20f)
            canvas.drawRoundRect(RectF(cx - waistHalf * 0.92f, torsoBotY - 22f, cx + waistHalf * 0.92f, torsoBotY + 2f), 6f, 6f, p)
            p.shader = null
        }

        if (cfg.topStyle == "hoodie") {
            p.color = shadeColor(torsoColor, -0.18f)
            canvas.drawOval(RectF(cx - 30f, torsoTopY - 6f, cx + 30f, torsoTopY + 22f), p)
            val cord = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f; color = Color.argb(185, 255, 255, 255) }
            canvas.drawLine(cx - 10f, torsoTopY + 16f, cx - 12f, torsoTopY + 54f, cord)
            canvas.drawLine(cx + 10f, torsoTopY + 16f, cx + 12f, torsoTopY + 54f, cord)
        } else if (cfg.topStyle == "athletic_tee") {
            val acc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.parseColor("#E50914") }
            val vp = Path().apply { moveTo(cx - 28f, torsoTopY + 34f); lineTo(cx, torsoTopY + 46f); lineTo(cx + 28f, torsoTopY + 34f) }
            canvas.drawPath(vp, acc)
        }

        // Meshy-Abgleich: Weiche Stoff-Falten & Brust-Lichtakzent am Oberteil
        val foldP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.0f; strokeCap = Paint.Cap.ROUND; color = Color.argb(40, 0, 0, 0)
        }
        val fL = Path().apply {
            moveTo(cx - waistHalf * 0.52f, torsoTopY + 38f)
            quadTo(cx - waistHalf * 0.44f, torsoTopY + 72f, cx - waistHalf * 0.56f, torsoBotY - 12f)
        }
        val fR = Path().apply {
            moveTo(cx + waistHalf * 0.52f, torsoTopY + 38f)
            quadTo(cx + waistHalf * 0.44f, torsoTopY + 72f, cx + waistHalf * 0.56f, torsoBotY - 12f)
        }
        canvas.drawPath(fL, foldP)
        canvas.drawPath(fR, foldP)
        p.shader = RadialGradient(cx, torsoTopY + 38f, shHalf * 0.72f, intArrayOf(Color.argb(34, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(cx - shHalf, torsoTopY + 8f, cx + shHalf, torsoTopY + 76f, p)
        p.shader = null

        if (cfg.jacketStyle != "none") {
            drawJacket(canvas, cx, shHalf, waistHalf, hipHalf, torsoTopY, torsoBotY, cfg.jacketStyle, jacketCol)
        }

        // Rucksack-Trageriemen
        if (cfg.hasBackpack) {
            val strap = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 10f; strokeCap = Paint.Cap.ROUND
                color = shadeColor(parseHex(cfg.backpackColor), -0.15f)
            }
            val spL = Path().apply { moveTo(cx - shHalf + 14f, torsoTopY + 4f); quadTo(cx - waistHalf + 6f, torsoTopY + 62f, cx - waistHalf + 2f, torsoBotY - 12f) }
            val spR = Path().apply { moveTo(cx + shHalf - 14f, torsoTopY + 4f); quadTo(cx + waistHalf - 6f, torsoTopY + 62f, cx + waistHalf - 2f, torsoBotY - 12f) }
            canvas.drawPath(spL, strap)
            canvas.drawPath(spR, strap)
        }

        // Schmuck (Kette)
        if (cfg.jewelry in listOf("chain_silver", "chain_gold", "necklace_and_studs")) {
            val ch = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 3.2f
                color = if (cfg.jewelry == "chain_gold") Color.parseColor("#F59E0B") else Color.parseColor("#E2E8F0")
            }
            canvas.drawArc(RectF(cx - 24f, torsoTopY - 20f, cx + 24f, torsoTopY + 28f), 45f, 90f, false, ch)
        }

        // 7. Hals, Schluesselbein, Ohren & geformter 3D-Kopf (Meshy-Abgleich)
        p.shader = cylinderShader(cx - 18f, cx + 18f, skin, 0.14f, 0.26f)
        canvas.drawRoundRect(RectF(cx - 17f, 178f, cx + 17f, 220f), 12f, 12f, p)
        p.shader = RadialGradient(cx, 192f, 24f, intArrayOf(withAlpha(skinDeep, 172), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(cx - 22f, 178f, cx + 22f, 208f, p)
        p.shader = null
        val clavP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f; strokeCap = Paint.Cap.ROUND; color = withAlpha(skinDeep, 86)
        }
        canvas.drawPath(Path().apply { moveTo(cx - 22f, 214f); quadTo(cx - 10f, 219f, cx - 3f, 217f) }, clavP)
        canvas.drawPath(Path().apply { moveTo(cx + 22f, 214f); quadTo(cx + 10f, 219f, cx + 3f, 217f) }, clavP)

        // Ohren mit Form/Groesse, Hoergeraet & Ohr-Piercings
        val earRx = when (cfg.earStyle) { "small" -> 8f; "large" -> 13f; else -> 10f }
        val earRy = when (cfg.earStyle) { "small" -> 12f; "large" -> 19f; else -> 15f }
        val pCol = parseHex(cfg.piercingColor, Color.parseColor("#E2E8F0"))
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * (if (cfg.earStyle == "large") 59f else 57f)
            val ey = 136f
            p.shader = cylinderShader(ex - earRx, ex + earRx, skin, 0.12f, 0.25f)
            if (cfg.earStyle == "pointed") {
                val ep = Path().apply {
                    moveTo(ex - dir * 4f, ey - 10f)
                    quadTo(ex + dir * 16f, ey - 20f, ex + dir * 13f, ey - 4f)
                    quadTo(ex + dir * 10f, ey + 15f, ex - dir * 2f, ey + 14f)
                    close()
                }
                canvas.drawPath(ep, p)
            } else {
                canvas.drawOval(RectF(ex - earRx, ey - earRy, ex + earRx, ey + earRy), p)
            }
            p.shader = null

            val hasHear = cfg.earAccessory == "hearing_both" ||
                (cfg.earAccessory == "hearing_left" && dir == -1) ||
                (cfg.earAccessory == "hearing_right" && dir == 1)
            if (hasHear) {
                val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#94A3B8") }
                val hr = earRy * 0.72f
                canvas.drawArc(RectF(ex + dir * 2f - hr, ey - 2f - hr, ex + dir * 2f + hr, ey - 2f + hr), if (dir < 0) 135f else -45f, 115f, false, hp)
                p.color = Color.parseColor("#F59E0B")
                canvas.drawCircle(ex - dir * 2f, ey + 4f, 3.2f, p)
            }

            if (cfg.piercingEar == "stud" || cfg.jewelry == "earrings_stud" || cfg.jewelry == "necklace_and_studs") {
                p.color = if (cfg.piercingEar != "none") pCol else Color.parseColor("#F8FAFC")
                canvas.drawCircle(ex + dir * 1f, ey + earRy * 0.74f, 3.2f, p)
            }
            if (cfg.piercingEar == "ring" || cfg.piercingEar == "double_ring" || cfg.jewelry == "earrings_hoop") {
                val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.6f; color = if (cfg.piercingEar != "none") pCol else Color.parseColor("#F59E0B") }
                canvas.drawCircle(ex + dir * 1f, ey + earRy * 0.96f, 5.8f, hp)
                if (cfg.piercingEar == "double_ring") {
                    hp.strokeWidth = 2.1f
                    canvas.drawCircle(ex + dir * 5f, ey + earRy * 0.56f, 4.2f, hp)
                }
            }
            if (cfg.piercingEar == "helix") {
                val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.8f; color = pCol }
                canvas.drawCircle(ex + dir * (earRx * 0.6f), ey - earRy * 0.42f, 4.2f, hp)
            }
        }

        // 5 Gesichtsformen (oval, round, square, heart, diamond)
        val cheekW = when (cfg.faceShape) { "round" -> 61f; "diamond" -> 54f; "square" -> 59f; else -> 57f }
        val jawW = when (cfg.faceShape) {
            "square" -> 60f; "round" -> 56f; "heart" -> 39f; "diamond" -> 41f
            else -> if (isFemale) 48f else 53f
        }
        val chinY = when (cfg.faceShape) { "round" -> 193f; "diamond" -> 200f; else -> 196f }
        p.shader = RadialGradient(
            cx - 18f, 106f, 82f,
            intArrayOf(skinLight, skin, skinDark, shadeColor(skin, -0.28f)),
            floatArrayOf(0f, 0.55f, 0.90f, 1f),
            Shader.TileMode.CLAMP
        )
        val headPath = Path().apply {
            moveTo(cx, 66f)
            cubicTo(cx + 48f, 66f, cx + cheekW + 3f, 96f, cx + cheekW, 134f)
            cubicTo(cx + cheekW - 2f, 166f, cx + jawW * 0.56f, chinY - 4f, cx, chinY)
            cubicTo(cx - jawW * 0.56f, chinY - 4f, cx - cheekW + 2f, 166f, cx - cheekW, 134f)
            cubicTo(cx - cheekW - 3f, 96f, cx - 48f, 66f, cx, 66f)
            close()
        }
        canvas.drawPath(headPath, p)
        p.shader = null
        // Feine Gesichtskontur + Studio-Rim-Light
        val faceRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.4f; color = withAlpha(skinDeep, 86)
        }
        canvas.drawPath(headPath, faceRim)
        val studioRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.2f; color = Color.argb(60, 255, 255, 255)
        }
        canvas.drawArc(RectF(cx - 50f, 78f, cx + 58f, 186f), -32f, 72f, false, studioRim)

        // Stirn-Highlight (Meshy Sculpted Look)
        p.shader = RadialGradient(cx - 4f, 96f, 22f, intArrayOf(Color.argb(40, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(cx - 26f, 84f, cx + 18f, 108f), p)

        // Wangen-Glow (Subsurface) + Wangenknochen-Highlight
        for (dir in intArrayOf(-1, 1)) {
            p.shader = RadialGradient(cx + dir * 30f, 148f, 19f, intArrayOf(Color.argb(56, 232, 105, 95), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx + dir * 30f, 148f, 19f, p)
            p.shader = RadialGradient(cx + dir * 28f, 140f, 11f, intArrayOf(Color.argb(38, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(cx + dir * 28f - 11f, 134f, cx + dir * 28f + 11f, 146f), p)
        }
        p.shader = null

        if (cfg.hasFreckles) {
            p.color = withAlpha(skinDeep, 140)
            for ((ox, oy) in listOf(-32f to 142f, -25f to 145f, -19f to 142f, 19f to 142f, 25f to 145f, 32f to 142f)) {
                canvas.drawCircle(cx + ox, oy, 1.5f, p)
            }
        }
        if (cfg.hasWrinkles) {
            val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 1.4f; color = withAlpha(skinDeep, 92) }
            canvas.drawLine(cx - 20f, 98f, cx + 20f, 98f, wp)
            canvas.drawLine(cx - 16f, 104f, cx + 16f, 104f, wp)
        }

        // Bart, Augen, Brauen, Nase, Mund
        drawBeard(canvas, cx, cfg.beardStyle, parseHex(cfg.beardColor, hair))
        drawEyes(canvas, cx, cfg.eyeStyle, parseHex(cfg.eyeColor, Color.parseColor("#4D2F1A")))
        drawEyebrows(canvas, cx, cfg.eyebrowStyle, hair)
        drawNose(canvas, cx, cfg.noseStyle, skinLight, skinDark)
        drawMouth(canvas, cx, cfg.mouthStyle, isFemale)

        // Nasen- & Brauen-Piercings
        if (cfg.piercingNose != "none") {
            val np = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pCol; strokeWidth = 2.1f }
            when (cfg.piercingNose) {
                "stud" -> canvas.drawCircle(cx + 9.5f, 145.5f, 2.2f, np)
                "ring" -> {
                    np.style = Paint.Style.STROKE
                    canvas.drawArc(RectF(cx + 6.4f, 142.9f, cx + 13.6f, 150.1f), -20f, 260f, false, np)
                }
                "septum" -> {
                    np.style = Paint.Style.STROKE
                    canvas.drawArc(RectF(cx - 4.4f, 146.1f, cx + 4.4f, 154.9f), 25f, 130f, false, np)
                }
            }
        }
        if (cfg.piercingBrow != "none") {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pCol; strokeWidth = 2.0f }
            when (cfg.piercingBrow) {
                "barbell" -> {
                    canvas.drawLine(cx + 31f, 104f, cx + 33f, 114f, bp)
                    canvas.drawCircle(cx + 31f, 104f, 1.9f, bp)
                    canvas.drawCircle(cx + 33f, 114f, 1.9f, bp)
                }
                "ring" -> {
                    bp.style = Paint.Style.STROKE
                    canvas.drawArc(RectF(cx + 27.8f, 104.8f, cx + 36.2f, 113.2f), -35f, 240f, false, bp)
                }
            }
        }

        // Haare vorn, Brille, Kopfbedeckung
        drawHairFront(canvas, cx, cfg.hairStyle, hair, highlight)
        if (cfg.glassesStyle != "none") {
            drawGlasses(canvas, cx, cfg.glassesStyle, parseHex(cfg.glassesColor, Color.parseColor("#16181F")), cfg.glassesTinted)
        }
        if (cfg.headwear != "none") {
            drawHeadwear(canvas, cx, cfg.headwear, parseHex(cfg.headwearColor, Color.parseColor("#B89F7D")))
        }

        // Optionales Haustier (eigene 3D-Look Assets, einheitliche Position)
        if (cfg.petStyle != "none" && (cameraView == "full" || cameraView == "upper" || cameraView == "selfie")) {
            drawPet(canvas, cx, cfg.petStyle, parseHex(cfg.petColor, Color.parseColor("#D49A6A")), cameraView)
        }

        canvas.restore()
        return bmp
    }

    private fun drawPet(canvas: Canvas, cx: Float, petStyle: String, petCol: Int, cameraView: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = shadeColor(petCol, -0.26f)
        val light = shadeColor(petCol, 0.24f)
        if (petStyle == "parrot") {
            val px = cx - 72f; val py = 198f
            p.shader = cylinderShader(px - 18f, px + 18f, petCol, 0.24f, 0.24f)
            canvas.drawOval(RectF(px - 16f, py - 24f, px + 16f, py + 24f), p)
            p.shader = null
            p.color = shadeColor(petCol, -0.18f)
            canvas.drawOval(RectF(px - 16f, py - 14f, px + 4f, py + 22f), p)
            p.color = light
            canvas.drawCircle(px + 2f, py - 24f, 13f, p)
            p.color = Color.parseColor("#F59E0B")
            val bk = Path().apply { moveTo(px + 13f, py - 26f); quadTo(px + 24f, py - 22f, px + 16f, py - 15f); close() }
            canvas.drawPath(bk, p)
            p.color = Color.parseColor("#0F172A")
            canvas.drawCircle(px + 6f, py - 26f, 2.6f, p)
            p.color = Color.WHITE
            canvas.drawCircle(px + 5.2f, py - 27f, 1.0f, p)
            return
        }
        if (cameraView != "full") return
        val px = cx + 114f; val py = 436f
        p.shader = RadialGradient(px, py + 26f, 40f, intArrayOf(Color.argb(108, 0, 0, 0), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(px - 38f, py + 16f, px + 38f, py + 36f), p)
        p.shader = null

        if (petStyle == "bunny") {
            p.color = light
            canvas.drawCircle(px + 24f, py + 12f, 8f, p)
        } else {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 7f; strokeCap = Paint.Cap.ROUND; color = dark }
            val tPath = Path().apply {
                moveTo(px + 20f, py + 8f)
                if (petStyle == "cat") cubicTo(px + 44f, py - 4f, px + 40f, py - 32f, px + 28f, py - 36f)
                else quadTo(px + 38f, py - 8f, px + 34f, py - 22f)
            }
            canvas.drawPath(tPath, tp)
        }

        p.shader = cylinderShader(px - 26f, px + 26f, petCol, 0.22f, 0.24f)
        canvas.drawOval(RectF(px - 26f, py - 18f, px + 26f, py + 26f), p)
        p.shader = null
        p.color = withAlpha(light, 185)
        canvas.drawOval(RectF(px - 15f, py - 6f, px + 11f, py + 22f), p)
        p.color = dark
        canvas.drawOval(RectF(px - 20f, py + 17f, px - 4f, py + 27f), p)
        canvas.drawOval(RectF(px + 2f, py + 17f, px + 18f, py + 27f), p)

        if (petStyle == "dog_puppy" || petStyle == "shiba" || petStyle == "cat") {
            val cp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 4.2f; color = Color.parseColor("#CC1818") }
            val cPath = Path().apply { moveTo(px - 15f, py - 14f); quadTo(px, py - 8f, px + 15f, py - 14f) }
            canvas.drawPath(cPath, cp)
            p.color = Color.parseColor("#F59E0B")
            canvas.drawCircle(px, py - 9f, 3.2f, p)
        }

        val hx = px - 2f; val hy = py - 30f
        p.color = dark
        when (petStyle) {
            "bunny" -> {
                canvas.drawOval(RectF(hx - 17f, hy - 48f, hx - 3f, hy - 8f), p)
                canvas.drawOval(RectF(hx + 3f, hy - 48f, hx + 17f, hy - 8f), p)
                p.color = Color.parseColor("#FDA4AF")
                canvas.drawOval(RectF(hx - 13.5f, hy - 40f, hx - 6.5f, hy - 14f), p)
                canvas.drawOval(RectF(hx + 6.5f, hy - 40f, hx + 13.5f, hy - 14f), p)
            }
            "cat", "shiba" -> {
                val e1 = Path().apply { moveTo(hx - 20f, hy - 6f); lineTo(hx - 16f, hy - 28f); lineTo(hx - 4f, hy - 14f); close() }
                val e2 = Path().apply { moveTo(hx + 20f, hy - 6f); lineTo(hx + 16f, hy - 28f); lineTo(hx + 4f, hy - 14f); close() }
                canvas.drawPath(e1, p); canvas.drawPath(e2, p)
            }
            else -> {
                canvas.drawOval(RectF(hx - 28f, hy - 13f, hx - 14f, hy + 17f), p)
                canvas.drawOval(RectF(hx + 14f, hy - 13f, hx + 28f, hy + 17f), p)
            }
        }
        p.shader = RadialGradient(hx - 6f, hy - 6f, 26f, intArrayOf(light, petCol, dark), floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(hx - 22f, hy - 19f, hx + 22f, hy + 19f), p)
        p.shader = null
        p.color = Color.argb(185, 255, 255, 255)
        canvas.drawOval(RectF(hx - 9f, hy, hx + 9f, hy + 12f), p)
        p.color = Color.parseColor("#111827")
        canvas.drawCircle(hx - 8f, hy - 2f, 3.3f, p)
        canvas.drawCircle(hx + 8f, hy - 2f, 3.3f, p)
        p.color = Color.WHITE
        canvas.drawCircle(hx - 9f, hy - 3.2f, 1.2f, p)
        canvas.drawCircle(hx + 7f, hy - 3.2f, 1.2f, p)
        p.color = if (petStyle == "bunny" || petStyle == "cat") Color.parseColor("#F472B6") else Color.parseColor("#0F172A")
        canvas.drawOval(RectF(hx - 3.4f, hy + 1.6f, hx + 3.4f, hy + 6.4f), p)
    }

    private fun drawScene(canvas: Canvas, bg: String, S: Float) {
        if (bg == "transparent") return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (bg) {
            "aurora" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#06101C"), Color.parseColor("#0D2938"), Color.parseColor("#091520")), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = RadialGradient(S * 0.30f, S * 0.28f, S * 0.55f, intArrayOf(Color.argb(145, 45, 224, 165), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = RadialGradient(S * 0.72f, S * 0.28f, S * 0.45f, intArrayOf(Color.argb(110, 104, 240, 198), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            "cozy_room" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S * 0.78f, intArrayOf(Color.parseColor("#F5D7B0"), Color.parseColor("#E6B883"), Color.parseColor("#C8925B")), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S * 0.78f, p)
                p.shader = RadialGradient(S * 0.20f, S * 0.25f, S * 0.55f, intArrayOf(Color.argb(155, 255, 251, 235), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S * 0.78f, p)
                p.shader = LinearGradient(0f, S * 0.78f, 0f, S, Color.parseColor("#A47148"), Color.parseColor("#6F472B"), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, S * 0.78f, S, S, p)
                p.shader = null
                p.color = Color.argb(185, 187, 224, 209)
                canvas.drawRoundRect(RectF(S * 0.14f, S * 0.83f, S * 0.86f, S * 0.96f), 12f, 12f, p)
            }
            "studio" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#151924"), Color.parseColor("#1F2533"), Color.parseColor("#0F121A")), floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = RadialGradient(S * 0.5f, S * 0.22f, S * 0.58f, intArrayOf(Color.argb(60, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = null
                p.color = Color.argb(130, 204, 24, 24)
                canvas.drawRect(0f, S * 0.75f, S, S * 0.76f, p)
            }
            "park" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#60A5FA"), Color.parseColor("#BAE6FD"), Color.parseColor("#22C55E"), Color.parseColor("#14532D")), floatArrayOf(0f, 0.56f, 0.76f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            "beach" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#1D4ED8"), Color.parseColor("#F97316"), Color.parseColor("#FDE68A"), Color.parseColor("#D9A566")), floatArrayOf(0f, 0.38f, 0.65f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = null
                p.color = Color.argb(185, 14, 116, 144)
                canvas.drawRect(0f, S * 0.64f, S, S * 0.76f, p)
            }
            "city" -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#312E81"), Color.parseColor("#7C2D12"), Color.parseColor("#111827")), floatArrayOf(0f, 0.52f, 0.78f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            "gradient_sky" -> {
                p.shader = LinearGradient(0f, 0f, S, S, intArrayOf(Color.parseColor("#DBEAFE"), Color.parseColor("#C7D2FE"), Color.parseColor("#E0E7FF")), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            "gradient_sunset" -> {
                p.shader = LinearGradient(0f, 0f, S, S, intArrayOf(Color.parseColor("#3B1D5A"), Color.parseColor("#BE4B6A"), Color.parseColor("#F59E6C")), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            "gradient_crimson" -> {
                p.shader = LinearGradient(0f, 0f, S, S, intArrayOf(Color.parseColor("#14141C"), Color.parseColor("#231218"), Color.parseColor("#0D0E14")), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
                p.shader = RadialGradient(S * 0.5f, S * 0.38f, S * 0.55f, intArrayOf(Color.argb(78, 229, 9, 20), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
            else -> {
                p.shader = LinearGradient(0f, 0f, 0f, S, intArrayOf(Color.parseColor("#242C3C"), Color.parseColor("#1A202D"), Color.parseColor("#10141D")), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, S, S, p)
            }
        }
    }

    private fun drawArmsForPose(
        canvas: Canvas, cx: Float, shHalf: Float, topY: Float, pose: String,
        armCol: Int, skin: Int, topCol: Int, sleeveShort: Boolean,
        watchL: Boolean, watchR: Boolean, watchCol: Int
    ) {
        val lShX = cx - shHalf + 4f; val lShY = topY + 18f
        val rShX = cx + shHalf - 4f; val rShY = topY + 18f

        data class Limb(val sx: Float, val sy: Float, val ex: Float, val ey: Float, val wx: Float, val wy: Float)
        val (left, right) = when (pose) {
            "sit" -> Limb(lShX, lShY, lShX - 16f, lShY + 46f, cx - 34f, topY + 114f) to Limb(rShX, rShY, rShX + 16f, rShY + 46f, cx + 34f, topY + 114f)
            "wave" -> Limb(lShX, lShY, lShX - 14f, lShY + 52f, lShX - 10f, lShY + 102f) to Limb(rShX, rShY, rShX + 36f, rShY - 10f, rShX + 54f, rShY - 62f)
            "thumbs_up" -> Limb(lShX, lShY, lShX - 14f, lShY + 52f, lShX - 8f, lShY + 100f) to Limb(rShX, rShY, rShX + 28f, rShY + 42f, rShX + 24f, rShY + 2f)
            "training" -> Limb(lShX, lShY, lShX - 38f, lShY + 14f, lShX - 42f, lShY - 34f) to Limb(rShX, rShY, rShX + 38f, rShY + 14f, rShX + 42f, rShY - 34f)
            "selfie" -> Limb(lShX, lShY, lShX - 24f, lShY + 48f, lShX - 4f, lShY + 24f) to Limb(rShX, rShY, rShX + 36f, rShY + 18f, rShX + 48f, rShY - 26f)
            "peace" -> Limb(lShX, lShY, lShX - 12f, lShY + 52f, lShX - 8f, lShY + 100f) to Limb(rShX, rShY, rShX + 32f, rShY + 20f, rShX + 28f, rShY - 30f)
            "arms_crossed" -> Limb(lShX, lShY, lShX - 16f, lShY + 48f, cx + 22f, lShY + 46f) to Limb(rShX, rShY, rShX + 16f, rShY + 48f, cx - 22f, rShY + 52f)
            "cheer" -> Limb(lShX, lShY, lShX - 36f, lShY - 14f, lShX - 46f, lShY - 66f) to Limb(rShX, rShY, rShX + 36f, rShY - 14f, rShX + 46f, rShY - 66f)
            else -> Limb(lShX, lShY, lShX - 14f, lShY + 54f, lShX - 8f, lShY + 104f) to Limb(rShX, rShY, rShX + 14f, rShY + 54f, rShX + 8f, rShY + 104f)
        }

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((limb, hasWatch, isRight) in listOf(Triple(left, watchL, false), Triple(right, watchR, true))) {
            val uCol = if (sleeveShort) topCol else armCol
            val lCol = if (sleeveShort) skin else armCol
            p.shader = cylinderShader(min(limb.sx, limb.ex) - 14f, maxOf(limb.sx, limb.ex) + 14f, uCol, 0.18f, 0.24f)
            drawCapsule(canvas, limb.sx, limb.sy, limb.ex, limb.ey, 13.5f, p)
            p.shader = cylinderShader(min(limb.ex, limb.wx) - 12f, maxOf(limb.ex, limb.wx) + 12f, lCol, 0.18f, 0.24f)
            drawCapsule(canvas, limb.ex, limb.ey, limb.wx, limb.wy, 11.5f, p)
            p.shader = null

            if (hasWatch) {
                p.color = watchCol
                canvas.drawRoundRect(RectF(limb.wx - 12f, limb.wy - 6f, limb.wx + 12f, limb.wy + 6f), 5f, 5f, p)
                p.color = Color.parseColor("#0F172A")
                canvas.drawCircle(limb.wx, limb.wy, 5.2f, p)
            }

            // Geformte Hand mit Handflaeche & Daumen (Meshy-Abgleich statt Kugel-Kreis)
            val hy = limb.wy + if (pose == "stand") 6f else 0f
            val thumbDir = if (isRight) -1f else 1f
            p.shader = RadialGradient(limb.wx - 3f, hy - 3f, 14f, intArrayOf(shadeColor(skin, 0.18f), shadeColor(skin, -0.22f)), null, Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(limb.wx - 9.5f, hy - 11.2f, limb.wx + 9.5f, hy + 13.2f), p)
            canvas.drawOval(RectF(limb.wx + thumbDir * 8.5f - 4.2f, hy - 9.2f, limb.wx + thumbDir * 8.5f + 4.2f, hy + 5.2f), p)
            p.shader = null

            if (pose == "training") {
                p.color = Color.parseColor("#334155")
                canvas.drawRect(limb.wx - 16f, limb.wy - 4f, limb.wx + 16f, limb.wy + 4f, p)
                p.color = Color.parseColor("#0F172A")
                canvas.drawRoundRect(RectF(limb.wx - 22f, limb.wy - 13f, limb.wx - 14f, limb.wy + 13f), 3f, 3f, p)
                canvas.drawRoundRect(RectF(limb.wx + 14f, limb.wy - 13f, limb.wx + 22f, limb.wy + 13f), 3f, 3f, p)
            } else if (pose == "thumbs_up" && isRight) {
                p.color = skin
                drawCapsule(canvas, limb.wx, limb.wy - 4f, limb.wx, limb.wy - 19f, 4.2f, p)
            } else if (pose == "peace" && isRight) {
                p.color = skin
                drawCapsule(canvas, limb.wx - 3f, limb.wy - 4f, limb.wx - 9f, limb.wy - 22f, 3.2f, p)
                drawCapsule(canvas, limb.wx + 3f, limb.wy - 4f, limb.wx + 9f, limb.wy - 22f, 3.2f, p)
            }
        }
    }

    private fun drawJacket(canvas: Canvas, cx: Float, shHalf: Float, waistHalf: Float, hipHalf: Float, topY: Float, botY: Float, style: String, hex: Int) {
        val gap = if (style == "zip_jacket" || style == "track_jacket") 9f else 15f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = cylinderShader(cx - shHalf - 4f, cx - 4f, hex, 0.20f, 0.26f)
        val lPath = Path().apply {
            moveTo(cx - shHalf - 2f, topY + 12f)
            quadTo(cx - shHalf + 4f, topY - 4f, cx - 20f, topY - 6f)
            lineTo(cx - gap, topY + 14f)
            lineTo(cx - gap, botY + 4f)
            lineTo(cx - hipHalf - 3f, botY + 2f)
            quadTo(cx - waistHalf - 6f, (topY + botY) * 0.55f, cx - shHalf - 2f, topY + 12f)
            close()
        }
        canvas.drawPath(lPath, p)

        p.shader = cylinderShader(cx + 4f, cx + shHalf + 4f, hex, 0.20f, 0.26f)
        val rPath = Path().apply {
            moveTo(cx + shHalf + 2f, topY + 12f)
            quadTo(cx + shHalf - 4f, topY - 4f, cx + 20f, topY - 6f)
            lineTo(cx + gap, topY + 14f)
            lineTo(cx + gap, botY + 4f)
            lineTo(cx + hipHalf + 3f, botY + 2f)
            quadTo(cx + waistHalf + 6f, (topY + botY) * 0.55f, cx + shHalf + 2f, topY + 12f)
            close()
        }
        canvas.drawPath(rPath, p)
        p.shader = null

        val zip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE; strokeWidth = 2.4f
            color = if (style == "leather_jacket") Color.parseColor("#CBD5E1") else shadeColor(hex, -0.32f)
        }
        canvas.drawLine(cx - gap, topY + 14f, cx - gap, botY + 4f, zip)
        canvas.drawLine(cx + gap, topY + 14f, cx + gap, botY + 4f, zip)

        p.color = shadeColor(hex, -0.14f)
        canvas.drawRoundRect(RectF(cx - 24f, topY - 10f, cx - 10f, topY + 8f), 5f, 5f, p)
        canvas.drawRoundRect(RectF(cx + 10f, topY - 10f, cx + 24f, topY + 8f), 5f, 5f, p)

        if (style in listOf("zip_jacket", "track_jacket", "coach_vest")) {
            p.color = Color.parseColor("#E50914")
            canvas.drawRoundRect(RectF(cx + gap + 12f, topY + 34f, cx + gap + 26f, topY + 38f), 2f, 2f, p)
        }
    }

    private fun drawShoe(canvas: Canvas, x: Float, y: Float, dir: Float, style: String, hex: Int) {
        val w = if (style == "boots") 38f else 41f
        val h = if (style == "high_tops" || style == "boots") 27f else 20f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Bodenschatten direkt unter dem Schuh
        p.color = Color.argb(72, 0, 0, 0)
        canvas.drawOval(RectF(x - w * 0.56f, y + 7f, x + w * 0.56f, y + 16f), p)
        p.shader = cylinderShader(x - w / 2f, x + w / 2f, hex, 0.24f, 0.26f)
        canvas.drawRoundRect(RectF(x - w / 2f, y - h + 8f, x + w / 2f, y + 8f), 10f, 10f, p)
        p.shader = null
        // Fersenkragen
        p.color = shadeColor(hex, -0.22f)
        canvas.drawRoundRect(RectF(x - w / 2f + 5f, y - h + 5f, x + w / 2f - 5f, y - h + 11f), 3f, 3f, p)
        // Zehenkappen-Glanz (Meshy Sneaker-Look)
        p.color = Color.argb(56, 255, 255, 255)
        canvas.drawOval(RectF(x + dir * 5f - 10f, y - 5.2f, x + dir * 5f + 10f, y + 3.2f), p)
        // 3D-Mittelsohle + Profilkante
        p.color = if (style == "boots") Color.parseColor("#1E293B") else Color.parseColor("#F8FAFC")
        canvas.drawRoundRect(RectF(x - w / 2f - 2.5f, y + 3.5f, x + w / 2f + 2.5f, y + 12f), 4.5f, 4.5f, p)
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 1.2f; color = Color.argb(56, 15, 23, 42) }
        canvas.drawLine(x - w / 2f, y + 8.5f, x + w / 2f, y + 8.5f, groove)
        p.color = Color.parseColor("#CC1818")
        val ax = if (dir < 0) x + w / 2f - 10f else x - w / 2f + 2f
        canvas.drawRect(ax, y, ax + 8f, y + 4f, p)
        if (style != "slides" && style != "loafers") {
            val lace = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 1.7f; color = Color.argb(225, 226, 232, 240) }
            for (oy in floatArrayOf(-5f, -1f, 3f)) {
                canvas.drawLine(x - 7f, y + oy - 3f, x + 7f, y + oy - 3f, lace)
            }
        }
    }

    private fun drawEyes(canvas: Canvas, cx: Float, style: String, eyeCol: Int) {
        val ey = 128f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (dir in intArrayOf(-1, 1)) {
            val ex = cx + dir * 21f
            if (style == "wink" && dir == 1) {
                val wk = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 3.2f; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#1E293B") }
                val wp = Path().apply { moveTo(ex - 11f, ey + 2f); quadTo(ex, ey - 6f, ex + 11f, ey + 2f) }
                canvas.drawPath(wp, wk)
                continue
            }
            val rx = when (style) { "wide" -> 12.5f; "almond" -> 13f; else -> 11.5f }
            val ry = when (style) { "wide" -> 11.5f; "relaxed" -> 7.5f; "sport" -> 8.5f; else -> 9.5f }
            p.shader = LinearGradient(0f, ey - ry, 0f, ey + ry, intArrayOf(Color.parseColor("#CBD5E1"), Color.WHITE), null, Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(ex - rx, ey - ry, ex + rx, ey + ry), p)
            val irR = min(rx, ry) * 0.78f
            p.shader = RadialGradient(ex - 2f, ey - 2f, irR, intArrayOf(shadeColor(eyeCol, 0.32f), eyeCol, shadeColor(eyeCol, -0.42f)), floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(ex, ey, irR, p)
            p.shader = null
            p.color = Color.parseColor("#0B0F19")
            canvas.drawCircle(ex, ey, irR * 0.48f, p)
            p.color = Color.WHITE
            canvas.drawCircle(ex - irR * 0.34f, ey - irR * 0.34f, 2.6f, p)
            canvas.drawCircle(ex + irR * 0.28f, ey + irR * 0.24f, 1.1f, p)
            val lash = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.6f; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#111827") }
            canvas.drawArc(RectF(ex - rx, ey - ry, ex + rx, ey + ry), 192f, 156f, false, lash)
        }
    }

    private fun drawEyebrows(canvas: Canvas, cx: Float, style: String, hair: Int) {
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = shadeColor(hair, -0.15f)
            strokeWidth = when (style) { "thick" -> 5.6f; "soft" -> 3.2f; else -> 4.4f }
        }
        val by = 111f
        for (dir in intArrayOf(-1, 1)) {
            val bx = cx + dir * 21f
            val path = Path()
            when (style) {
                "arched" -> { path.moveTo(bx - dir * 13f, by + 2f); path.quadTo(bx + dir * 2f, by - 7f, bx + dir * 14f, by + 1f) }
                "sport" -> { path.moveTo(bx - dir * 13f, by + 3f); path.lineTo(bx + dir * 14f, by - 3f) }
                else -> { path.moveTo(bx - dir * 13f, by + 1f); path.quadTo(bx, by - 4f, bx + dir * 13f, by + 1f) }
            }
            canvas.drawPath(path, bp)
        }
    }

    private fun drawNose(canvas: Canvas, cx: Float, style: String, skinLight: Int, skinDark: Int) {
        val nw = when (style) { "wide" -> 11f; "button" -> 6.5f; else -> 8.5f }
        val hi = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.6f; strokeCap = Paint.Cap.ROUND; color = withAlpha(skinLight, 165) }
        canvas.drawLine(cx - 1f, 128f, cx - 1f, 144f, hi)
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.2f; strokeCap = Paint.Cap.ROUND; color = withAlpha(skinDark, 185) }
        val np = Path().apply { moveTo(cx - nw, 147f); quadTo(cx, 152f, cx + nw, 147f) }
        canvas.drawPath(np, sh)
    }

    private fun drawMouth(canvas: Canvas, cx: Float, style: String, isFemale: Boolean) {
        val my = 166f
        val lipCol = Color.parseColor(if (isFemale) "#C9666B" else "#B86B64")
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (style in listOf("broad_smile", "laugh", "selfie_grin")) {
            val mw = if (style == "laugh") 23f else 20f
            val mh = if (style == "laugh") 15f else 11f
            p.color = Color.parseColor("#5C1D24")
            val mp = Path().apply {
                moveTo(cx - mw, my - 2f); quadTo(cx, my + 2f, cx + mw, my - 2f)
                quadTo(cx, my + mh * 1.7f, cx - mw, my - 2f); close()
            }
            canvas.drawPath(mp, p)
            p.color = Color.parseColor("#F8FAFC")
            canvas.drawRoundRect(RectF(cx - mw + 3f, my - 2f, cx + mw - 3f, my + min(6f, mh * 0.58f)), 3f, 3f, p)
        } else {
            val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 3.4f; strokeCap = Paint.Cap.ROUND; color = lipCol }
            val mp = Path()
            when (style) {
                "determined", "neutral" -> { mp.moveTo(cx - 15f, my + 1f); mp.quadTo(cx, my + if (style == "determined") -1f else 2f, cx + 15f, my + 1f) }
                "smirk" -> { mp.moveTo(cx - 14f, my + 2f); mp.quadTo(cx + 4f, my + 4f, cx + 17f, my - 4f) }
                else -> { mp.moveTo(cx - 17f, my - 1f); mp.quadTo(cx, my + 11f, cx + 17f, my - 1f) }
            }
            canvas.drawPath(mp, lp)
        }
    }

    private fun drawBeard(canvas: Canvas, cx: Float, style: String, col: Int) {
        if (style == "none") return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (style) {
            "stubble" -> {
                p.color = withAlpha(col, 72)
                val bp = Path().apply {
                    moveTo(cx - 50f, 146f); cubicTo(cx - 48f, 178f, cx - 22f, 198f, cx, 198f)
                    cubicTo(cx + 22f, 198f, cx + 48f, 178f, cx + 50f, 146f); quadTo(cx, 166f, cx - 50f, 146f); close()
                }
                canvas.drawPath(bp, p)
            }
            "short_boxed", "full_beard" -> {
                p.shader = cylinderShader(cx - 54f, cx + 54f, col, 0.14f, 0.25f)
                val drop = if (style == "full_beard") 212f else 201f
                val bp = Path().apply {
                    moveTo(cx - 53f, 142f); cubicTo(cx - 54f, 182f, cx - 28f, drop, cx, drop + 3f)
                    cubicTo(cx + 28f, drop, cx + 54f, 182f, cx + 53f, 142f)
                    quadTo(cx + 30f, 162f, cx + 18f, 158f); quadTo(cx, 153f, cx - 18f, 158f); quadTo(cx - 30f, 162f, cx - 53f, 142f); close()
                }
                canvas.drawPath(bp, p)
            }
            "goatee" -> {
                p.shader = cylinderShader(cx - 24f, cx + 24f, col, 0.14f, 0.24f)
                canvas.drawOval(RectF(cx - 22f, 163f, cx + 22f, 201f), p)
            }
            "mustache" -> {
                p.color = col
                val mp = Path().apply {
                    moveTo(cx, 155f); quadTo(cx - 14f, 152f, cx - 22f, 162f); quadTo(cx - 8f, 160f, cx, 159f)
                    quadTo(cx + 8f, 160f, cx + 22f, 162f); quadTo(cx + 14f, 152f, cx, 155f); close()
                }
                canvas.drawPath(mp, p)
            }
        }
    }

    private fun drawHairBack(canvas: Canvas, cx: Float, style: String, col: Int, highlight: Int) {
        if (style == "bald") return
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = cylinderShader(cx - 72f, cx + 72f, col, 0.16f, 0.28f)
        when (style) {
            "long_straight", "long_waves" -> {
                val hp = Path().apply {
                    moveTo(cx - 64f, 96f); quadTo(cx - 78f, 178f, cx - 64f, 266f)
                    quadTo(cx, 276f, cx + 64f, 266f); quadTo(cx + 78f, 178f, cx + 64f, 96f); close()
                }
                canvas.drawPath(hp, p)
            }
            "ponytail" -> canvas.drawOval(RectF(cx + 28f, 78f, cx + 76f, 194f), p)
            "high_bun" -> canvas.drawCircle(cx, 54f, 28f, p)
            "braids" -> {
                for (dir in intArrayOf(-1, 1)) for (k in 0..5) canvas.drawCircle(cx + dir * 56f, 154f + k * 20f, 12f, p)
            }
            "wavy_mid", "curly" -> canvas.drawOval(RectF(cx - 72f, 60f, cx + 72f, 184f), p)
        }
        if (highlight != 0 && (style == "long_straight" || style == "long_waves")) {
            val st = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 4f; color = withAlpha(highlight, 125) }
            canvas.drawLine(cx - 52f, 160f, cx - 56f, 254f, st)
            canvas.drawLine(cx + 52f, 160f, cx + 56f, 254f, st)
        }
    }

    private fun drawHairFront(canvas: Canvas, cx: Float, style: String, col: Int, highlight: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (style == "bald") {
            p.shader = RadialGradient(cx - 18f, 84f, 22f, intArrayOf(Color.argb(72, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx - 18f, 84f, 22f, p)
            return
        }
        p.shader = RadialGradient(cx - 16f, 70f, 78f, intArrayOf(shadeColor(col, 0.28f), col, shadeColor(col, -0.32f)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        if (style == "curly") {
            val puffs = listOf(Triple(-44f, 88f, 22f), Triple(-24f, 68f, 25f), Triple(0f, 62f, 26f), Triple(24f, 68f, 25f), Triple(44f, 88f, 22f), Triple(-54f, 108f, 17f), Triple(54f, 108f, 17f))
            for ((ox, oy, r) in puffs) canvas.drawCircle(cx + ox, oy, r, p)
        } else {
            val topPeak = when (style) { "quiff" -> 42f; "undercut" -> 48f; else -> 54f }
            val sideDrop = when (style) { "undercut" -> 102f; "long_straight", "long_waves", "wavy_mid", "braids" -> 134f; else -> 120f }
            val hp = Path().apply {
                moveTo(cx - 58f, sideDrop)
                cubicTo(cx - 64f, 66f, cx - 24f, topPeak, cx, topPeak)
                cubicTo(cx + 24f, topPeak, cx + 64f, 66f, cx + 58f, sideDrop)
                quadTo(cx + 32f, 90f, cx, 88f)
                quadTo(cx - 32f, 90f, cx - 58f, sideDrop)
                close()
            }
            canvas.drawPath(hp, p)
        }
        val gloss = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; color = Color.argb(62, 255, 255, 255) }
        canvas.drawArc(RectF(cx - 38f, 64f, cx + 38f, 140f), 212f, 96f, false, gloss)
        if (highlight != 0) {
            val hl = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 4.2f; strokeCap = Paint.Cap.ROUND; color = withAlpha(highlight, 200) }
            canvas.drawLine(cx - 26f, 66f, cx - 42f, 104f, hl)
            canvas.drawLine(cx + 16f, 64f, cx + 38f, 102f, hl)
        }
    }

    private fun drawGlasses(canvas: Canvas, cx: Float, style: String, frameCol: Int, tinted: Boolean) {
        val gy = 128f
        val lens = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (tinted) Color.argb(204, 15, 23, 42) else Color.argb(52, 226, 232, 240)
        }
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE; strokeWidth = if (style == "sport") 4.2f else 3.6f; color = frameCol
        }
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.2f; color = Color.argb(105, 255, 255, 255) }
        for (dir in intArrayOf(-1, 1)) {
            val lx = cx + dir * 22f
            if (style == "round") {
                canvas.drawCircle(lx, gy, 15f, lens); canvas.drawCircle(lx, gy, 15f, frame)
            } else {
                val r = RectF(lx - 17f, gy - 11f, lx + 17f, gy + 11f)
                canvas.drawRoundRect(r, 6f, 6f, lens); canvas.drawRoundRect(r, 6f, 6f, frame)
            }
            canvas.drawLine(lx - 9f, gy - 6f, lx - 2f, gy + 5f, sheen)
        }
        canvas.drawLine(cx - 6f, gy - 3f, cx + 6f, gy - 3f, frame)
        canvas.drawLine(cx - 39f, gy - 4f, cx - 56f, gy + 1f, frame)
        canvas.drawLine(cx + 39f, gy - 4f, cx + 56f, gy + 1f, frame)
    }

    private fun drawHeadwear(canvas: Canvas, cx: Float, style: String, col: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = cylinderShader(cx - 64f, cx + 64f, col, 0.22f, 0.26f)
        when (style) {
            "cap" -> {
                canvas.drawArc(RectF(cx - 60f, 34f, cx + 60f, 154f), 180f, 180f, true, p)
                p.shader = null; p.color = shadeColor(col, -0.22f)
                canvas.drawOval(RectF(cx - 68f, 84f, cx + 68f, 108f), p)
            }
            "beanie" -> {
                canvas.drawArc(RectF(cx - 61f, 33f, cx + 61f, 155f), 180f, 180f, true, p)
                p.shader = null; p.color = shadeColor(col, -0.15f)
                canvas.drawRoundRect(RectF(cx - 62f, 82f, cx + 62f, 100f), 9f, 9f, p)
            }
            "bucket_hat" -> {
                canvas.drawRoundRect(RectF(cx - 50f, 48f, cx + 50f, 94f), 16f, 16f, p)
                p.shader = null; p.color = shadeColor(col, -0.16f)
                canvas.drawOval(RectF(cx - 74f, 80f, cx + 74f, 108f), p)
            }
            "headband" -> {
                canvas.drawRoundRect(RectF(cx - 58f, 84f, cx + 58f, 98f), 7f, 7f, p)
                p.shader = null; p.color = Color.parseColor("#E50914")
                canvas.drawRect(cx - 10f, 88f, cx + 10f, 92f, p)
            }
            "visor" -> {
                canvas.drawRoundRect(RectF(cx - 58f, 84f, cx + 58f, 96f), 6f, 6f, p)
                p.shader = null; p.color = shadeColor(col, -0.20f)
                canvas.drawOval(RectF(cx - 66f, 86f, cx + 66f, 106f), p)
            }
        }
    }
}
