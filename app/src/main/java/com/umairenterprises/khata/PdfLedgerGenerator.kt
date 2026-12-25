package com.umairenterprises.khata

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream

object PdfLedgerGenerator {

    fun generatePartyLedgerPdf(
        context: Context,
        prefs: AppPrefs,
        summary: PartySummary,
        rows: List<LedgerRow>,
        periodLabel: String
    ): File {
        val pdf = PdfDocument()
        val pageWidth = 595 // A4 width in pt
        val pageHeight = 842 // A4 height in pt
        val margin = 32f
        val contentRight = pageWidth - margin

        val headerBg = Paint().apply { color = Color.parseColor("#0F172A") }
        val accentBar = Paint().apply { color = Color.parseColor("#059669") }
        val boxBg = Paint().apply { color = Color.parseColor("#F1F5F9") }
        val rowAltBg = Paint().apply { color = Color.parseColor("#F8FAFC") }
        val tblHeaderBg = Paint().apply { color = Color.parseColor("#E2E8F0") }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 0.8f
        }

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 10f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val redValuePaint = Paint(valuePaint).apply { color = Color.parseColor("#DC2626") }
        val greenValuePaint = Paint(valuePaint).apply { color = Color.parseColor("#059669") }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 8.5f
        }
        val cellRight = Paint(cellPaint).apply { textAlign = Paint.Align.RIGHT }
        val cellBoldRight = Paint(cellRight).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerCell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerCellRight = Paint(headerCell).apply { textAlign = Paint.Align.RIGHT }

        // Column X positions
        val colDate = margin + 4f
        val colRef = margin + 62f
        val colDetails = margin + 120f
        val colDebitR = margin + 356f
        val colCreditR = margin + 436f
        val colBalR = contentRight - 4f

        var pageNo = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create())
        var canvas = page.canvas
        var y = 0f

        fun drawTableHeader() {
            canvas.drawRect(margin, y, contentRight, y + 22f, tblHeaderBg)
            canvas.drawText("DATE", colDate, y + 14f, headerCell)
            canvas.drawText("REF / INV", colRef, y + 14f, headerCell)
            canvas.drawText("DETAILS", colDetails, y + 14f, headerCell)
            canvas.drawText("UDHAR (+)", colDebitR, y + 14f, headerCellRight)
            canvas.drawText("VASOOLI (-)", colCreditR, y + 14f, headerCellRight)
            canvas.drawText("BALANCE", colBalR, y + 14f, headerCellRight)
            y += 22f
            canvas.drawLine(margin, y, contentRight, y, linePaint)
        }

        // First page letterhead
        canvas.drawRect(0f, 0f, pageWidth.toFloat(), 74f, headerBg)
        canvas.drawRect(0f, 74f, pageWidth.toFloat(), 78f, accentBar)
        canvas.drawText(prefs.businessName.uppercase(), margin, 36f, titlePaint)
        val contactLine = buildString {
            append("Party Account Ledger Statement")
            if (prefs.businessPhone.isNotBlank()) append("  •  Ph: ${prefs.businessPhone}")
        }
        canvas.drawText(contactLine, margin, 56f, subHeaderPaint)
        val dateTag = "Generated: ${KhataConstants.formatDateLong(System.currentTimeMillis())}"
        val dateTagRight = Paint(subHeaderPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(dateTag, contentRight, 56f, dateTagRight)

        y = 94f
        // Party info card
        canvas.drawRect(margin, y, contentRight, y + 58f, boxBg)
        canvas.drawText("PARTY / CUSTOMER", margin + 10f, y + 15f, labelPaint)
        val partyTitle = if (summary.party.customerCode.isNotBlank()) {
            "[${summary.party.customerCode}] ${summary.party.name}"
        } else {
            summary.party.name
        }
        canvas.drawText(partyTitle, margin + 10f, y + 31f, valuePaint)
        val meta = buildString {
            if (summary.party.area.isNotBlank()) append("Area: ${summary.party.area}")
            if (summary.party.phone.isNotBlank()) {
                if (isNotEmpty()) append("  •  ")
                append("Ph: ${summary.party.phone}")
            }
            if (summary.party.bookingDay in 1..7) {
                if (isNotEmpty()) append("  •  ")
                append("Booking: ${KhataConstants.dayShort(summary.party.bookingDay)}")
            }
            if (summary.party.supplyDay in 1..7) {
                if (isNotEmpty()) append("  •  ")
                append("Supply: ${KhataConstants.dayShort(summary.party.supplyDay)}")
            }
            if (summary.party.supplyDateMs != null) {
                if (isNotEmpty()) append("  •  ")
                append("Date: ${KhataConstants.formatDate(summary.party.supplyDateMs)}")
            }
        }
        canvas.drawText(meta.ifBlank { "Period: $periodLabel" }, margin + 10f, y + 48f, cellPaint)

        val periodRight = Paint(labelPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("PERIOD", contentRight - 10f, y + 15f, periodRight)
        val periodValRight = Paint(cellPaint).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(periodLabel, contentRight - 10f, y + 31f, periodValRight)

        y += 70f
        // Summary 3 boxes
        val boxW = (contentRight - margin - 16f) / 3f
        val totalDebit = summary.party.openingBalance + summary.totalOrder

        canvas.drawRect(margin, y, margin + boxW, y + 42f, boxBg)
        canvas.drawText("TOTAL UDHAR (+)", margin + 10f, y + 15f, labelPaint)
        canvas.drawText(KhataConstants.formatRs(totalDebit), margin + 10f, y + 33f, valuePaint)

        val b2 = margin + boxW + 8f
        canvas.drawRect(b2, y, b2 + boxW, y + 42f, boxBg)
        canvas.drawText("TOTAL VASOOLI (-)", b2 + 10f, y + 15f, labelPaint)
        canvas.drawText(KhataConstants.formatRs(summary.totalPayment), b2 + 10f, y + 33f, greenValuePaint)

        val b3 = b2 + boxW + 8f
        canvas.drawRect(b3, y, contentRight, y + 42f, boxBg)
        canvas.drawText("NET BAQAYA", b3 + 10f, y + 15f, labelPaint)
        canvas.drawText(
            KhataConstants.formatRs(summary.balance),
            b3 + 10f,
            y + 33f,
            if (summary.balance > 0.01) redValuePaint else greenValuePaint
        )

        y += 56f
        drawTableHeader()

        for ((index, row) in rows.withIndex()) {
            if (y > pageHeight - 54f) {
                canvas.drawText(
                    "Page $pageNo  •  ${prefs.businessName}",
                    margin,
                    pageHeight - 20f,
                    cellPaint
                )
                pdf.finishPage(page)
                pageNo++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create())
                canvas = page.canvas
                y = 36f
                drawTableHeader()
            }

            if (index % 2 == 1) {
                canvas.drawRect(margin, y, contentRight, y + 20f, rowAltBg)
            }
            canvas.drawText(KhataConstants.formatDate(row.dateMs), colDate, y + 13f, cellPaint)
            canvas.drawText(row.refNo.take(10), colRef, y + 13f, cellPaint)
            val truncatedDetails = if (row.details.length > 30) row.details.take(29) + "…" else row.details
            canvas.drawText(truncatedDetails, colDetails, y + 13f, cellPaint)
            if (row.debit > 0) {
                canvas.drawText(KhataConstants.formatNumber(row.debit), colDebitR, y + 13f, cellRight)
            } else {
                canvas.drawText("-", colDebitR, y + 13f, cellRight)
            }
            if (row.credit > 0) {
                canvas.drawText(KhataConstants.formatNumber(row.credit), colCreditR, y + 13f, cellRight)
            } else {
                canvas.drawText("-", colCreditR, y + 13f, cellRight)
            }
            canvas.drawText(KhataConstants.formatNumber(row.runningBalance), colBalR, y + 13f, cellBoldRight)
            y += 20f
            canvas.drawLine(margin, y, contentRight, y, linePaint)
        }

        if (rows.isEmpty()) {
            canvas.drawText("No transactions in this period.", margin + 10f, y + 20f, cellPaint)
            y += 30f
        }

        canvas.drawText(
            "Page $pageNo  •  ${prefs.businessName} (Umair Khata App)",
            margin,
            pageHeight - 20f,
            cellPaint
        )
        pdf.finishPage(page)

        val dir = File(context.cacheDir, "pdfs")
        if (!dir.exists()) dir.mkdirs()
        val safeName = summary.party.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28)
        val outFile = File(dir, "Ledger_${safeName}_${KhataConstants.todayKey()}.pdf")
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }
}
