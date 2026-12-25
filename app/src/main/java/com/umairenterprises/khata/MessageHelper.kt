package com.umairenterprises.khata

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.net.URLEncoder
import java.util.concurrent.Executors

object MessageHelper {

    private val smsExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun normalizeForWhatsApp(rawPhone: String): String {
        val digits = rawPhone.replace(Regex("[^0-9]"), "")
        return when {
            digits.startsWith("0092") -> digits.drop(2)
            digits.startsWith("92") && digits.length >= 12 -> digits
            digits.startsWith("0") && digits.length >= 10 -> "92" + digits.drop(1)
            digits.length == 10 && digits.startsWith("3") -> "92$digits"
            else -> digits
        }
    }

    fun formatReceivingMessage(
        prefs: AppPrefs,
        party: Party,
        tx: KhataTransaction,
        newBalance: Double
    ): String {
        val methodPart = if (tx.paymentMethod.isNotBlank()) " (${tx.paymentMethod})" else ""
        val detailPart = if (tx.details.isNotBlank()) "\nNote: ${tx.details}" else ""
        return buildString {
            append("*${prefs.businessName}* - Payment Received\n")
            append("Assalam-o-Alaikum ${party.name},\n")
            append("Receipt #: ${tx.invoiceNo.ifBlank { "-" }}\n")
            append("Date: ${KhataConstants.formatDate(tx.txDateMs)}\n")
            append("Wasool Amount: ${KhataConstants.formatRs(tx.amount)}$methodPart")
            append(detailPart)
            append("\nBaqaya Balance: *${KhataConstants.formatRs(newBalance)}*")
            if (prefs.businessPhone.isNotBlank()) {
                append("\nContact: ${prefs.businessPhone}")
            }
            append("\nShukriya!")
        }
    }

    fun formatOrderMessage(
        prefs: AppPrefs,
        party: Party,
        tx: KhataTransaction,
        newBalance: Double
    ): String {
        val detailPart = if (tx.details.isNotBlank()) "\nDetails: ${tx.details}" else ""
        val codePart = if (party.customerCode.isNotBlank()) " (${party.customerCode})" else ""
        return buildString {
            append("*${prefs.businessName}* - New Order\n")
            append("Assalam-o-Alaikum ${party.name}$codePart,\n")
            if (party.area.isNotBlank()) append("Area: ${party.area}\n")
            append("Invoice #: ${tx.invoiceNo.ifBlank { "-" }}\n")
            append("Date: ${KhataConstants.formatDate(tx.txDateMs)}\n")
            append("Order Amount: ${KhataConstants.formatRs(tx.amount)}")
            append(detailPart)
            append("\nTotal Baqaya: *${KhataConstants.formatRs(newBalance)}*")
            if (party.bookingDay in 1..7) {
                append("\nBooking Day: ${KhataConstants.dayName(party.bookingDay)}")
            }
            if (party.supplyDay in 1..7) {
                append("\nSupply Day: ${KhataConstants.dayName(party.supplyDay)}")
            }
            val sDate = tx.supplyDateMs ?: party.supplyDateMs
            if (sDate != null) {
                append("\nSupply Date: ${KhataConstants.formatDate(sDate)}")
            }
            append("\nShukriya!")
        }
    }

    fun formatWeeklyReminderMessage(
        prefs: AppPrefs,
        party: Party,
        balance: Double
    ): String {
        val dayText = if (party.bookingDay in 1..7) KhataConstants.dayName(party.bookingDay) else "kal"
        return prefs.reminderTemplate
            .replace("{PARTY}", party.name)
            .replace("{BUSINESS}", prefs.businessName)
            .replace("{DAY}", dayText)
            .replace("{BALANCE}", KhataConstants.formatRs(balance))
    }

    fun formatLedgerSummaryMessage(
        prefs: AppPrefs,
        summary: PartySummary,
        recentRows: List<LedgerRow>
    ): String {
        val p = summary.party
        val codePart = if (p.customerCode.isNotBlank()) " [${p.customerCode}]" else ""
        return buildString {
            append("*${prefs.businessName}* - Account Ledger\n")
            append("Party: ${p.name}$codePart\n")
            if (p.area.isNotBlank()) append("Area: ${p.area}\n")
            if (p.bookingDay in 1..7) append("Booking Day: ${KhataConstants.dayName(p.bookingDay)}\n")
            if (p.supplyDay in 1..7) append("Supply Day: ${KhataConstants.dayName(p.supplyDay)}\n")
            if (p.supplyDateMs != null) append("Supply Date: ${KhataConstants.formatDate(p.supplyDateMs)}\n")
            append("Date: ${KhataConstants.formatDateLong(System.currentTimeMillis())}\n")
            append("-----------------\n")
            append("Total Udhar: ${KhataConstants.formatRs(summary.party.openingBalance + summary.totalOrder)}\n")
            append("Total Vasooli: ${KhataConstants.formatRs(summary.totalPayment)}\n")
            append("*Net Baqaya: ${KhataConstants.formatRs(summary.balance)}*\n")
            if (recentRows.isNotEmpty()) {
                append("-----------------\nRecent Entries:\n")
                for (r in recentRows.takeLast(6)) {
                    val amt = if (r.debit > 0) "+${KhataConstants.formatNumber(r.debit)}" else "-${KhataConstants.formatNumber(r.credit)}"
                    append("${KhataConstants.formatDate(r.dateMs)} | ${r.refNo} | $amt | Bal: ${KhataConstants.formatNumber(r.runningBalance)}\n")
                }
            }
            if (prefs.businessPhone.isNotBlank()) append("\nContact: ${prefs.businessPhone}")
        }
    }

    fun hasSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun sendDirectSms(context: Context, phone: String, message: String): Boolean {
        val cleanPhone = phone.trim().replace(" ", "")
        if (cleanPhone.length < 7) return false
        if (!hasSmsPermission(context)) return false
        return try {
            val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            } ?: return false
            val plainMessage = message.replace("*", "")
            val parts = smsManager.divideMessage(plainMessage)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(cleanPhone, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(cleanPhone, null, plainMessage, null, null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendBulkSmsAsync(
        context: Context,
        prefs: AppPrefs,
        targets: List<Pair<PartySummary, String>>,
        onProgress: (sent: Int, failed: Int, total: Int, currentName: String) -> Unit,
        onDone: (sent: Int, failed: Int) -> Unit
    ) {
        val appCtx = context.applicationContext
        smsExecutor.execute {
            var sent = 0
            var failed = 0
            val total = targets.size
            for ((summary, msg) in targets) {
                val ok = sendDirectSms(appCtx, summary.party.phone, msg)
                if (ok) {
                    sent++
                    prefs.markReminderSentToday(summary.party.id)
                } else {
                    failed++
                }
                val s = sent
                val f = failed
                mainHandler.post { onProgress(s, f, total, summary.party.name) }
                try {
                    Thread.sleep(600L) // gentle spacing so SIM carrier delivers smoothly
                } catch (_: InterruptedException) {
                    break
                }
            }
            val finalSent = sent
            val finalFailed = failed
            mainHandler.post { onDone(finalSent, finalFailed) }
        }
    }

    fun openWhatsApp(context: Context, phone: String, message: String) {
        val waPhone = normalizeForWhatsApp(phone)
        val encoded = URLEncoder.encode(message, "UTF-8")
        val uri = if (waPhone.length >= 10) {
            Uri.parse("https://wa.me/$waPhone?text=$encoded")
        } else {
            Uri.parse("https://wa.me/?text=$encoded")
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, uri)
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "WhatsApp open nahi ho saka", Toast.LENGTH_SHORT).show()
        }
    }

    fun openSmsComposer(context: Context, phone: String, message: String) {
        val plain = message.replace("*", "")
        try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:${phone.trim()}")
                putExtra("sms_body", plain)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "SMS app open nahi ho saki", Toast.LENGTH_SHORT).show()
        }
    }

    fun dialPhone(context: Context, phone: String) {
        if (phone.isBlank()) {
            Toast.makeText(context, "Phone number save nahi hai", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.trim()}"))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "Dialer open nahi ho saka", Toast.LENGTH_SHORT).show()
        }
    }
}
