package com.omnidesk.app.core.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omnidesk.app.MainActivity
import com.omnidesk.app.R
import com.omnidesk.app.core.money.formatMoney
import com.omnidesk.app.feature.khata.domain.KhataRepository
import com.omnidesk.app.feature.khata.domain.LedgerType
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A once-a-day check, around 9 in the morning, for entries due today or overdue. */
object Reminders {
    private const val CHANNEL = "due"
    private const val PREFS = "settings"

    fun isOn(context: Context) = context.getSharedPreferences(PREFS, 0).getBoolean("reminders", false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean("reminders", on).apply()
        if (on) schedule(context) else alarms(context).cancel(pending(context))
    }

    fun schedule(context: Context) {
        if (!isOn(context)) return
        var next = LocalDate.now().atTime(9, 0)
        if (next.isBefore(LocalDateTime.now())) next = next.plusDays(1)
        alarms(context).setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            AlarmManager.INTERVAL_DAY,
            pending(context),
        )
    }

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    fun show(context: Context, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Due payments", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            1,
            android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_khata)
                .setContentTitle("Payments due")
                .setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text))
                // Amounts and names stay hidden on the lock screen.
                .setVisibility(android.app.Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun khata(): KhataRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        // After a restart alarms are gone, so set them again.
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.schedule(context)
            return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = EntryPointAccessors
                    .fromApplication(context.applicationContext, Dependencies::class.java).khata()
                val today = LocalDate.now()
                val due = repository.observeEntries().first()
                    .filter { !it.isSettled && it.dueDate != null && !it.dueDate.isAfter(today) }
                if (due.isNotEmpty()) {
                    val text = due.take(5).joinToString("\n") {
                        val verb = if (it.type == LedgerType.LENT) "Collect from" else "Pay"
                        "$verb ${it.person}: ${formatMoney(it.outstandingMinor)}"
                    }
                    Reminders.show(context, text)
                }
            } finally {
                result.finish()
            }
        }
    }
}
