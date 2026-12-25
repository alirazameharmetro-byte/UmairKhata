package com.umairenterprises.khata

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

class DailyAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        // Reschedule for tomorrow morning
        AlertScheduler.scheduleDailyMorningAlert(context)

        val prefs = AppPrefs(context)
        val db = DatabaseHelper.getInstance(context)
        val tomorrowDay = KhataConstants.tomorrowBookingDay()
        val dueParties = db.getDuePartiesForDay(tomorrowDay)

        if (dueParties.isEmpty()) return

        val totalDue = dueParties.sumOf { it.balance }
        val dayName = KhataConstants.dayName(tomorrowDay)

        var autoSentInfo = ""
        if (prefs.autoSendWeeklySms && MessageHelper.hasSmsPermission(context)) {
            val alreadySent = prefs.getRemindedPartyIdsToday()
            var sentCount = 0
            for (summary in dueParties) {
                if (summary.party.id in alreadySent) continue
                if (summary.party.phone.isBlank()) continue
                val msg = MessageHelper.formatWeeklyReminderMessage(prefs, summary.party, summary.balance)
                if (MessageHelper.sendDirectSms(context, summary.party.phone, msg)) {
                    prefs.markReminderSentToday(summary.party.id)
                    sentCount++
                }
            }
            if (sentCount > 0) {
                autoSentInfo = " ($sentCount SMS auto-sent!)"
            }
        }

        showNotification(
            context = context,
            title = "${prefs.businessName}: Kal ($dayName) ${dueParties.size} Payments Due",
            body = "Total Baqaya: ${KhataConstants.formatRs(totalDue)}$autoSentInfo. Tap karke parties ko alerts bhejein."
        )
    }

    companion object {
        const val CHANNEL_ALERTS = "umair_weekly_alerts"
        const val NOTIF_ID = 3001
        const val EXTRA_OPEN_ALERTS = "open_alerts_tab"

        fun showNotification(context: Context, title: String, body: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ALERTS,
                "Weekly Booking Payment Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Morning reminder one day before each party's booking day"
            }
            nm.createNotificationChannel(channel)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_ALERTS, true)
            }
            val pending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_stat_khata)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()

            nm.notify(NOTIF_ID, notif)
        }
    }
}
