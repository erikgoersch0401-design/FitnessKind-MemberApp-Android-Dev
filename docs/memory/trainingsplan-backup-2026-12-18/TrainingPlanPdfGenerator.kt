package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.*

object TrainingPlanPdfGenerator {

    fun generatePlanPdf(context: Context, plan: TrainingPlanEntity): File? {
        val pdfDocument = PdfDocument()
        // A4 Maße: 595 x 842 Punkte
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas
        val paint = Paint().apply { isAntiAlias = true }

        val marginLeft = 35f
        val marginRight = 560f
        val contentWidth = marginRight - marginLeft
        var y = 45f

        // ----------------------------------------------------
        // 1. HEADER (Titel & Trennlinie)
        // ----------------------------------------------------
        paint.color = Color.parseColor("#B71C1C")
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 15f
        paint.style = Paint.Style.FILL
        canvas.drawText("TRAININGSPLAN & PROTOKOLL", marginLeft, y, paint)

        y += 13f
        paint.color = Color.parseColor("#555555")
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = 8.5f
        canvas.drawText("Individuelle Trainingsübersicht mit Satz-, Wiederholungs- & Dauerdokumentation", marginLeft, y, paint)

        y += 8f
        paint.color = Color.parseColor("#E53935")
        paint.strokeWidth = 2f
        canvas.drawLine(marginLeft, y, marginRight, y, paint)

        // ----------------------------------------------------
        // 2. DYNAMISCHE METADATEN
        // ----------------------------------------------------
        val focusMuscles = plan.musclesJson
            .split(";")
            .mapNotNull { entry -> entry.substringAfter("|", "").takeIf { it.isNotBlank() } }
            .distinct()
            .joinToString(", ")
            .ifBlank { "Ganzkörper / Fitness" }

        val frequencyText = "4x / Wo (Di, Mi, Fr, Sa)"

        // ----------------------------------------------------
        // 3. META-INFOS (5 Kacheln)
        // ----------------------------------------------------
        y += 12f
        val numBoxes = 5
        val gap = 6f
        val boxWidth = (contentWidth - ((numBoxes - 1) * gap)) / numBoxes
        val boxHeight = 44f

        val metaData = listOf(
            Pair("ERSTELLT VON", plan.creatorName.ifBlank { "Unbekannt" }),
            Pair("NAME", plan.name.ifBlank { "Trainingsplan" }),
            Pair("THEMA / FOKUS", focusMuscles),
            Pair("FREQUENZ / TAGE", frequencyText),
            Pair("SCHWIERIGKEIT", "Moderat - Intensiv")
        )

        metaData.forEachIndexed { i, (label, value) ->
            val boxLeft = marginLeft + i * (boxWidth + gap)
            val boxRight = boxLeft + boxWidth

            // Kachel-Hintergrund
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#FBFBFB")
            canvas.drawRect(boxLeft, y, boxRight, y + boxHeight, paint)

            // Kachel-Rahmen
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f
            paint.color = Color.parseColor("#E0E0E0")
            canvas.drawRect(boxLeft, y, boxRight, y + boxHeight, paint)

            // Label
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#757575")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 6.5f
            canvas.drawText(label, boxLeft + 5f, y + 12f, paint)

            // Wert (1-2 Zeilen)
            paint.color = Color.BLACK
            paint.textSize = 7.5f
            if (value.length > 17) {
                val words = value.split(" ")
                val mid = (words.size + 1) / 2
                val line1 = words.take(mid).joinToString(" ")
                val line2 = words.drop(mid).joinToString(" ")
                canvas.drawText(line1, boxLeft + 5f, y + 25f, paint)
                canvas.drawText(line2, boxLeft + 5f, y + 36f, paint)
            } else {
                canvas.drawText(value, boxLeft + 5f, y + 28f, paint)
            }
        }

        // ----------------------------------------------------
        // 4. ABSCHNITTSBALKEN (Rot mit Farbverlauf)
        // ----------------------------------------------------
        y += boxHeight + 15f
        val bannerHeight = 22f

        val gradient = LinearGradient(
            marginLeft, y, marginRight, y,
            intArrayOf(Color.parseColor("#B71C1C"), Color.parseColor("#E53935"), Color.parseColor("#EF5350")),
            floatArrayOf(0.0f, 0.6f, 1.0f),
            Shader.TileMode.CLAMP
        )

        paint.style = Paint.Style.FILL
        paint.shader = gradient
        canvas.drawRect(marginLeft, y, marginRight, y + bannerHeight, paint)
        paint.shader = null

        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8.5f
        canvas.drawText("ÜBUNGSÜBERSICHT & GERÄTEEINSTELLUNGEN", marginLeft + 8f, y + 14.5f, paint)

        // ----------------------------------------------------
        // 5. ÜBUNGS-KÄSTEN (Zweizeilig links + Stats rechts)
        // ----------------------------------------------------
        y += bannerHeight + 10f
        val exerciseRowHeight = 42f
        val rightBoxWidth = 210f
        val leftBoxWidth = contentWidth - rightBoxWidth - 6f // 6f Abstand zwischen den Boxen

        // Übungsliste aus Entity parsen
        val rawExercises = plan.exercisesJson.split(";").filter { it.isNotBlank() }
        val exerciseList = if (rawExercises.isNotEmpty()) {
            rawExercises.map { item ->
                val name = item.substringBefore("|").trim()
                val rest = item.substringAfter("|", "")
                
                val noteMatch = Regex("\\{(.*?)\\}").find(rest)
                val note = noteMatch?.groupValues?.get(1) ?: ""
                val restNoNote = rest.replace("{$note}", "").trim()

                val settingsMatch = Regex("\\[(.*?)\\]").find(restNoNote)
                val settings = settingsMatch?.groupValues?.get(1)
                    ?.replace("|", " | ")
                    ?.replace(":", ": ") ?: "Keine Einstellungen"
                val statsPart = restNoNote.replace("[$settings]", "").trim()

                // Format: "3 x 12 - 50kg"
                val sets = Regex("(\\d+)\\s*x").find(statsPart)?.groupValues?.get(1) ?: "-"
                val reps = Regex("x\\s*(\\d+)").find(statsPart)?.groupValues?.get(1) ?: "-"
                val weight = Regex("-\\s*([\\d.]+)\\s*kg").find(statsPart)?.groupValues?.get(1) ?: "-"
                
                ExercisePdfData(name, settings, sets, reps, weight, note)
            }
        } else {
            listOf(
                ExercisePdfData("1. Brustpresse (Gerät)", "Sitz: 4", "3", "10-12", "45", ""),
                ExercisePdfData("2. Latzug sitzend", "Beinpolster: 2", "4", "8-10", "50", ""),
                ExercisePdfData("3. Beinstrecker (Gerät)", "Rücken: 3 | Rolle: 2", "3", "12-15", "40", ""),
                ExercisePdfData("4. Rudern am Kabelzug", "Bruststütze: 2", "3", "10-12", "35", "")
            )
        }

        exerciseList.forEachIndexed { index, item ->
            val leftBoxLeft = marginLeft
            val leftBoxRight = leftBoxLeft + leftBoxWidth
            val rightBoxLeft = leftBoxRight + 6f
            val rightBoxRight = marginRight

            // --- Linker Kasten (Übungsname + Polstereinstellungen) ---
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#FAFAFA")
            canvas.drawRect(leftBoxLeft, y, leftBoxRight, y + exerciseRowHeight, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f
            paint.color = Color.parseColor("#DCDCDC")
            canvas.drawRect(leftBoxLeft, y, leftBoxRight, y + exerciseRowHeight, paint)

            // Zeile 1: Übungsname
            paint.style = Paint.Style.FILL
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8.5f
            paint.color = Color.BLACK
            val displayName = if (item.name.startsWith("${index + 1}.")) item.name else "${index + 1}. ${item.name}"
            canvas.drawText(displayName, leftBoxLeft + 8f, y + 16f, paint)

            // Zeile 2: Polstereinstellungen / Notiz
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            paint.textSize = 7.5f
            paint.color = Color.parseColor("#555555")
            val subText = if (item.note.isNotBlank()) "Notiz: ${item.note}" else "Einst.: ${item.settings}"
            val displayedSubText = if (subText.length > 55) subText.take(52) + "..." else subText
            canvas.drawText(displayedSubText, leftBoxLeft + 8f, y + 31f, paint)

            // --- Rechter Kasten (Sätze, Wiederholungen, Gewicht) ---
            paint.style = Paint.Style.FILL
            paint.color = Color.parseColor("#F5F7FA")
            canvas.drawRect(rightBoxLeft, y, rightBoxRight, y + exerciseRowHeight, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f
            paint.color = Color.parseColor("#DCDCDC")
            canvas.drawRect(rightBoxLeft, y, rightBoxRight, y + exerciseRowHeight, paint)

            // Rechter Text: Sätze: X  |  Wdh: X  |  Gewicht: X
            paint.style = Paint.Style.FILL
            paint.textSize = 8f

            // Sätze
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.color = Color.parseColor("#333333")
            canvas.drawText("Sätze: ", rightBoxLeft + 8f, y + 24f, paint)
            val saetzeWidth = paint.measureText("Sätze: ")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(item.sets, rightBoxLeft + 8f + saetzeWidth, y + 24f, paint)

            // Wiederholungen
            val repX = rightBoxLeft + 65f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("Wdh: ", repX, y + 24f, paint)
            val wdhWidth = paint.measureText("Wdh: ")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(item.reps, repX + wdhWidth, y + 24f, paint)

            // Gewicht
            val weightX = rightBoxLeft + 135f
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("Gewicht: ", weightX, y + 24f, paint)
            val gewichtWidth = paint.measureText("Gewicht: ")
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("${item.weight} kg", weightX + gewichtWidth, y + 24f, paint)

            y += exerciseRowHeight + 6f
        }

        // ----------------------------------------------------
        // 6. TRAININGSHINWEISE (Platzhalter-Feld)
        // ----------------------------------------------------
        y += 10f
        val notesHeight = 100f
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#FAFAFA")
        canvas.drawRect(marginLeft, y, marginRight, y + notesHeight, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f
        paint.color = Color.parseColor("#E0E0E0")
        canvas.drawRect(marginLeft, y, marginRight, y + notesHeight, paint)

        var noteY = y + 16f
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#B71C1C")
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8.5f
        canvas.drawText("TRAININGSHINWEISE & ANMERKUNGEN", marginLeft + 10f, noteY, paint)

        val placeholderNotes = listOf(
            "• Hinweis 1: [Hier können individuelle Trainingshinweise oder Tipps hinterlegt werden]",
            "• Hinweis 2: [Platzhalter für Hinweise zur Bewegungsausführung oder Pausenzeiten]",
            "• Hinweis 3: [Platzhalter für Regenerations-, Warm-up oder Dehnempfehlungen]"
        )

        noteY += 8f
        paint.color = Color.parseColor("#424242")
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = 7.5f

        placeholderNotes.forEach { line ->
            noteY += 14f
            canvas.drawText(line, marginLeft + 10f, noteY, paint)
        }

        // ----------------------------------------------------
        // 7. FOOTER
        // ----------------------------------------------------
        val footerY = 805f
        paint.strokeWidth = 0.5f
        paint.color = Color.parseColor("#E0E0E0")
        canvas.drawLine(marginLeft, footerY - 10f, marginRight, footerY - 10f, paint)

        paint.color = Color.GRAY
        paint.textSize = 7.5f
        canvas.drawText("Trainingsplan: ${plan.name.ifBlank { "Übersicht" }}", marginLeft, footerY, paint)
        canvas.drawText("Seite 1 von 1", marginRight - 45f, footerY, paint)

        // ----------------------------------------------------
        // 8. PDF SPEICHERN & SCHLIESSEN
        // ----------------------------------------------------
        pdfDocument.finishPage(page)

        val fileName = "Trainingsplan_${plan.name.replace(" ", "_")}_${System.currentTimeMillis()}.pdf"
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val file = File(directory, fileName)

        return try {
            pdfDocument.writeTo(FileOutputStream(file))
            pdfDocument.close()
            file
        } catch (e: Exception) {
            Log.e("PdfGenerator", "Error saving PDF", e)
            pdfDocument.close()
            null
        }
    }

    // Hilfsdatenklasse für die Übungsauflistung
    private data class ExercisePdfData(
        val name: String,
        val settings: String,
        val sets: String,
        val reps: String,
        val weight: String,
        val note: String
    )
}