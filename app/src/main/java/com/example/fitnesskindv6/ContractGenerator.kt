package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

object ContractGenerator {

    fun generateMembershipContract(context: Context, profile: UserProfile): File? {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create() // A4 size in points
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas
        val paint = Paint()

        var y = 50f
        val margin = 50f
        val lineSpacing = 20f

        // Title
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 18f
        canvas.drawText("MITGLIEDSCHAFTSVERTRAG", margin, y, paint)
        y += 40f

        // Contract Partner
        paint.textSize = 14f
        canvas.drawText("FitnessKing GmbH & Co. KG", margin, y, paint)
        y += lineSpacing
        canvas.drawText("Musterstraße 123, 12345 Musterstadt", margin, y, paint)
        y += 40f

        // Member Data
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("MITGLIEDSDATEN:", margin, y, paint)
        y += lineSpacing
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        paint.textSize = 12f
        canvas.drawText("Name: ${profile.firstName} ${profile.lastName}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("Geburtsdatum: ${profile.birthDate}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("Anschrift: ${profile.street} ${profile.houseNumber}, ${profile.zipCode} ${profile.city}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("E-Mail: ${profile.email}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("Telefon: ${profile.phoneMobile}", margin, y, paint)
        y += 40f

        // Guardian if minor
        if (profile.isMinor) {
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("ERZIEHUNGSBERECHTIGTER:", margin, y, paint)
            y += lineSpacing
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Name: ${profile.guardianFirstName} ${profile.guardianLastName}", margin, y, paint)
            y += 40f
        }

        // Membership Details
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("TARIFDETAILS:", margin, y, paint)
        y += lineSpacing
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("Gewählter Tarif: ${profile.membershipTier}", margin, y, paint)
        y += lineSpacing

        if (profile.membershipServices.isNotEmpty()) {
            canvas.drawText("Inklusive Leistungen:", margin, y, paint)
            y += lineSpacing
            paint.textSize = 10f
            profile.membershipServices.split("\n").forEach { service ->
                if (service.trim().isNotEmpty()) {
                    canvas.drawText(service.trim(), margin + 10f, y, paint)
                    y += 15f
                }
            }
            paint.textSize = 12f
            y += 5f
        }

        val duration = profile.contractDurationMonths
        if (duration != null) {
            canvas.drawText("Mindestvertragslaufzeit: $duration Monate", margin, y, paint)
        } else {
            canvas.drawText("Mindestvertragslaufzeit: Keine (monatlich kündbar)", margin, y, paint)
        }
        y += lineSpacing
        
        if (profile.starterPackagePrice > 0) {
            val sPrice = String.format(Locale.GERMANY, "%.2f€", profile.starterPackagePrice)
            canvas.drawText("Starterpaket (einmalig): $sPrice", margin, y, paint)
            y += lineSpacing
        }

        if (profile.discountedMonthsCount > 0) {
            val dPrice = String.format(Locale.GERMANY, "%.2f€", profile.discountedPrice)
            val timing = if (profile.isDiscountAtStart) "die ersten" else "ab dem"
            canvas.drawText("Aktionspreis ($timing ${profile.discountedMonthsCount} Mon.): $dPrice", margin, y, paint)
            y += lineSpacing
            val rPrice = String.format(Locale.GERMANY, "%.2f€", profile.membershipPrice)
            canvas.drawText("Regulärer Preis danach: $rPrice", margin, y, paint)
        } else {
            val price = String.format(Locale.GERMANY, "%.2f€", profile.membershipPrice)
            canvas.drawText("Monatlicher Beitrag: $price", margin, y, paint)
        }
        y += 40f

        // Payment
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("BANKVERBINDUNG (SEPA-Lastschrift):", margin, y, paint)
        y += lineSpacing
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText("Kontoinhaber: ${profile.accountHolder}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("IBAN: ${profile.iban}", margin, y, paint)
        y += lineSpacing
        canvas.drawText("BIC: ${profile.bic}", margin, y, paint)
        y += 60f

        // Agreement Text
        paint.textSize = 10f
        val agreement = "Mit Abschluss dieses Vertrages erkennt das Mitglied die AGB und die Hausordnung an. " +
                "Der Beitrag wird monatlich im Voraus per Lastschrift eingezogen. " +
                "Die Kündigungsfrist richtet sich nach dem gewählten Tarif."
        
        // Simple line wrap for agreement text
        val words = agreement.split(" ")
        var line = ""
        for (word in words) {
            if (paint.measureText("$line $word") < 500f) {
                line += "$word "
            } else {
                canvas.drawText(line, margin, y, paint)
                y += 15f
                line = "$word "
            }
        }
        canvas.drawText(line, margin, y, paint)
        y += 40f

        // Date and Signature
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY)
        val dateStr = sdf.format(Date(profile.contractAcceptedAt))
        paint.textSize = 12f
        canvas.drawText("Akzeptiert am: $dateStr", margin, y, paint)
        y += 40f
        
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText("Dieses Dokument wurde digital erstellt und ist ohne Unterschrift gültig.", margin, y, paint)

        pdfDocument.finishPage(page)

        // Save file
        val fileName = "Vertrag_${profile.save_username}_${System.currentTimeMillis()}.pdf"
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val file = File(directory, fileName)

        try {
            pdfDocument.writeTo(FileOutputStream(file))
            pdfDocument.close()
            Log.d("ContractGenerator", "PDF saved: ${file.absolutePath}")
            return file
        } catch (e: Exception) {
            Log.e("ContractGenerator", "Error saving PDF", e)
            pdfDocument.close()
            return null
        }
    }
}
