package com.umairenterprises.khata

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class Party(
    val id: Long = 0,
    val customerCode: String = "",
    val name: String,
    val phone: String,
    val area: String,
    val bookingDay: Int, // 0 = None, 1 = Mon, 2 = Tue, 3 = Wed, 4 = Thu, 5 = Fri, 6 = Sat, 7 = Sun
    val supplyDay: Int = 0, // 0 = None, 1 = Mon .. 7 = Sun
    val supplyDateMs: Long? = null, // Optional next / scheduled supply date
    val openingBalance: Double = 0.0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class PartySummary(
    val party: Party,
    val totalOrder: Double,
    val totalPayment: Double,
    val balance: Double,
    val lastTxDateMs: Long?,
    val txCount: Int
)

data class KhataTransaction(
    val id: Long = 0,
    val partyId: Long,
    val partyName: String = "",
    val partyPhone: String = "",
    val type: String, // TX_ORDER or TX_PAYMENT
    val invoiceNo: String,
    val txDateMs: Long,
    val supplyDateMs: Long? = null,
    val amount: Double,
    val details: String,
    val paymentMethod: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

data class LedgerRow(
    val transaction: KhataTransaction?, // null for Opening Balance row
    val dateMs: Long,
    val refNo: String,
    val typeLabel: String,
    val details: String,
    val debit: Double,  // Order / Udhar (+)
    val credit: Double, // Receiving / Vasooli (-)
    val runningBalance: Double
)

data class DashboardStats(
    val totalParties: Int,
    val duePartiesCount: Int,
    val totalReceivable: Double,
    val todayOrdersTotal: Double,
    val todayPaymentsTotal: Double,
    val tomorrowBookingDueCount: Int,
    val tomorrowBookingDueTotal: Double,
    val tomorrowDayOfWeek: Int
)

object KhataConstants {
    const val TX_ORDER = "ORDER"
    const val TX_PAYMENT = "PAYMENT"

    val DAY_LABELS = arrayOf(
        "No Day",
        "Monday",
        "Tuesday",
        "Wednesday",
        "Thursday",
        "Friday",
        "Saturday",
        "Sunday"
    )

    val DAY_SHORT = arrayOf(
        "None", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"
    )

    fun dayName(day: Int): String = DAY_LABELS.getOrElse(day) { "No Day" }
    fun dayShort(day: Int): String = DAY_SHORT.getOrElse(day) { "None" }

    /** Convert java.util.Calendar.DAY_OF_WEEK to our 1=Mon..7=Sun */
    fun fromCalendarDay(calDay: Int): Int {
        return when (calDay) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 0
        }
    }

    fun todayBookingDay(): Int = fromCalendarDay(Calendar.getInstance().get(Calendar.DAY_OF_WEEK))

    fun tomorrowBookingDay(): Int {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, 1)
        return fromCalendarDay(cal.get(Calendar.DAY_OF_WEEK))
    }

    fun startOfTodayMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun endOfTodayMs(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        cal.set(Calendar.SECOND, 59)
        cal.set(Calendar.MILLISECOND, 999)
        return cal.timeInMillis
    }

    fun formatRs(amount: Double): String {
        val rounded = Math.round(amount)
        val nf = NumberFormat.getNumberInstance(Locale.US)
        return if (rounded < 0) {
            "-Rs. ${nf.format(-rounded)}"
        } else {
            "Rs. ${nf.format(rounded)}"
        }
    }

    fun formatNumber(amount: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.US)
        return nf.format(Math.round(amount))
    }

    private val dateFmt = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
    private val dateLongFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val dateKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    fun formatDate(ms: Long): String = dateFmt.format(Date(ms))
    fun formatDateLong(ms: Long): String = dateLongFmt.format(Date(ms))
    fun todayKey(): String = dateKeyFmt.format(Date())
}
