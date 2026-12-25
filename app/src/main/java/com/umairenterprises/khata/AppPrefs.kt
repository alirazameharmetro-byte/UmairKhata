package com.umairenterprises.khata

import android.content.Context

class AppPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var businessName: String
        get() = prefs.getString(KEY_BUSINESS_NAME, "Umair Enterprises")?.ifBlank { "Umair Enterprises" }
            ?: "Umair Enterprises"
        set(value) = prefs.edit().putString(KEY_BUSINESS_NAME, value.trim().ifBlank { "Umair Enterprises" }).apply()

    var businessPhone: String
        get() = prefs.getString(KEY_BUSINESS_PHONE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BUSINESS_PHONE, value.trim()).apply()

    var alertHour: Int
        get() = prefs.getInt(KEY_ALERT_HOUR, 8).coerceIn(0, 23)
        set(value) = prefs.edit().putInt(KEY_ALERT_HOUR, value.coerceIn(0, 23)).apply()

    var alertMinute: Int
        get() = prefs.getInt(KEY_ALERT_MINUTE, 30).coerceIn(0, 59)
        set(value) = prefs.edit().putInt(KEY_ALERT_MINUTE, value.coerceIn(0, 59)).apply()

    var autoSendWeeklySms: Boolean
        get() = prefs.getBoolean(KEY_AUTO_WEEKLY_SMS, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_WEEKLY_SMS, value).apply()

    var autoSmsOnReceiving: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SMS_RCV, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SMS_RCV, value).apply()

    var autoSmsOnOrder: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SMS_ORDER, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SMS_ORDER, value).apply()

    var reminderTemplate: String
        get() = prefs.getString(KEY_REMINDER_TEMPLATE, DEFAULT_REMINDER_TEMPLATE)
            ?.ifBlank { DEFAULT_REMINDER_TEMPLATE } ?: DEFAULT_REMINDER_TEMPLATE
        set(value) = prefs.edit().putString(KEY_REMINDER_TEMPLATE, value.trim()).apply()

    var nextInvoiceSeq: Int
        get() = prefs.getInt(KEY_NEXT_INV, 1).coerceAtLeast(1)
        set(value) = prefs.edit().putInt(KEY_NEXT_INV, value.coerceAtLeast(1)).apply()

    var nextReceiptSeq: Int
        get() = prefs.getInt(KEY_NEXT_RCV, 1).coerceAtLeast(1)
        set(value) = prefs.edit().putInt(KEY_NEXT_RCV, value.coerceAtLeast(1)).apply()

    var nextCustomerSeq: Int
        get() = prefs.getInt(KEY_NEXT_CUST, 1).coerceAtLeast(1)
        set(value) = prefs.edit().putInt(KEY_NEXT_CUST, value.coerceAtLeast(1)).apply()

    fun previewNextInvoiceNo(): String = "INV-%04d".format(nextInvoiceSeq)
    fun consumeInvoiceNo(usedNo: String) {
        if (usedNo == previewNextInvoiceNo()) {
            nextInvoiceSeq += 1
        }
    }

    fun previewNextReceiptNo(): String = "RCV-%04d".format(nextReceiptSeq)
    fun consumeReceiptNo(usedNo: String) {
        if (usedNo == previewNextReceiptNo()) {
            nextReceiptSeq += 1
        }
    }

    fun previewNextCustomerCode(): String = "C-%03d".format(nextCustomerSeq)
    fun consumeCustomerCode(usedCode: String) {
        if (usedCode == previewNextCustomerCode()) {
            nextCustomerSeq += 1
        }
    }

    fun formatAlertTime(): String {
        val h12 = when {
            alertHour == 0 -> 12
            alertHour > 12 -> alertHour - 12
            else -> alertHour
        }
        val amPm = if (alertHour < 12) "AM" else "PM"
        return "%d:%02d %s".format(h12, alertMinute, amPm)
    }

    fun markReminderSentToday(partyId: Long) {
        val key = "rem_sent_${KhataConstants.todayKey()}"
        val set = (prefs.getStringSet(key, emptySet()) ?: emptySet()).toMutableSet()
        set.add(partyId.toString())
        prefs.edit().putStringSet(key, set).apply()
    }

    fun getRemindedPartyIdsToday(): Set<Long> {
        val key = "rem_sent_${KhataConstants.todayKey()}"
        return (prefs.getStringSet(key, emptySet()) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }
            .toSet()
    }

    companion object {
        private const val PREFS_NAME = "umair_khata_prefs"
        private const val KEY_BUSINESS_NAME = "business_name"
        private const val KEY_BUSINESS_PHONE = "business_phone"
        private const val KEY_ALERT_HOUR = "alert_hour"
        private const val KEY_ALERT_MINUTE = "alert_minute"
        private const val KEY_AUTO_WEEKLY_SMS = "auto_weekly_sms"
        private const val KEY_AUTO_SMS_RCV = "auto_sms_rcv"
        private const val KEY_AUTO_SMS_ORDER = "auto_sms_order"
        private const val KEY_REMINDER_TEMPLATE = "reminder_template"
        private const val KEY_NEXT_INV = "next_inv_seq"
        private const val KEY_NEXT_RCV = "next_rcv_seq"
        private const val KEY_NEXT_CUST = "next_cust_seq"

        const val DEFAULT_REMINDER_TEMPLATE =
            "Assalam-o-Alaikum {PARTY}, {BUSINESS} ki taraf se yaad dehani hai ke kal ({DAY}) hamari booking hai. Aapka baqaya payment {BALANCE} hai. Meharbani karke subah payment ready rakhein. Shukriya!"
    }
}
