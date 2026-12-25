package io.orrery.android.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.orrery.android.data.OrreryDatabase
import java.time.LocalDate
import java.util.concurrent.TimeUnit

object LocalAlertScheduler {
    const val CHANNEL_ID = "orrery-loan-reminders"
    const val WORK_NAME = "orrery-daily-loan-reminders"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Library reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Offline reminders for overdue and soon-due loans"
            }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    fun sync(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            manager.cancelUniqueWork(WORK_NAME)
            return
        }
        createChannel(context)
        val request = PeriodicWorkRequestBuilder<LocalLoanReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS)
            .build()
        manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}

class LocalLoanReminderWorker(
    appContext: Context,
    parameters: WorkerParameters
) : CoroutineWorker(appContext, parameters) {

    @SuppressLint("MissingPermission")
    override suspend fun doWork(): Result {
        return try {
            val dao = OrreryDatabase.get(applicationContext).dao()
            val today = LocalDate.now()
            val overdue = dao.overdueCount(today.toString())
            val dueSoon = dao.dueSoonCount(today.toString(), today.plusDays(3).toString())
            if (overdue + dueSoon > 0 && notificationsAllowed()) {
                LocalAlertScheduler.createChannel(applicationContext)
                val summary = buildString {
                    if (overdue > 0) append("$overdue overdue")
                    if (overdue > 0 && dueSoon > 0) append(" · ")
                    if (dueSoon > 0) append("$dueSoon due in 3 days")
                }
                val notification = NotificationCompat.Builder(applicationContext, LocalAlertScheduler.CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("ORRERY · Library reminder")
                    .setContentText(summary)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .build()
                NotificationManagerCompat.from(applicationContext).notify(4102, notification)
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun notificationsAllowed(): Boolean {
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }
}
