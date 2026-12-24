package app.ledger.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ledger.LedgerApp
import app.ledger.MainActivity
import app.ledger.R
import app.ledger.core.ApiException
import app.ledger.core.SmsMessages
import app.ledger.core.Transaction
import java.util.concurrent.TimeUnit

/**
 * Handles queued bank messages: sends them to Ledger when auto-import is on, otherwise
 * posts a notification asking for a review. Server-side dedupe makes resending safe.
 */
class SmsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = LedgerApp.instance
        val queue = SmsQueue(applicationContext)
        val pending = queue.all()
        if (pending.isEmpty()) return Result.success()
        if (!app.sms.autoImport || app.api.token == null) {
            notify(applicationContext, "${pending.size} bank message${if (pending.size == 1) "" else "s"} to review",
                "Tap to check them before they're added to Ledger.")
            return Result.success()
        }
        return try {
            val imported = send(pending)
            if (imported > 0) notify(applicationContext, "Added $imported transaction${if (imported == 1) "" else "s"} from SMS",
                "Tap to review them in Ledger.", target = "transactions")
            Result.success()
        } catch (e: ApiException) {
            // Offline or the server is waking up: retry later. Auth problems need the user.
            if (e.status == 0 || e.status >= 500) Result.retry()
            else { notify(applicationContext, "Bank messages are waiting", "Open Ledger to import them: ${e.message}"); Result.success() }
        }
    }

    companion object {
        private const val CHANNEL = "sms_import"
        private const val NOTIFICATION_ID = 41

        /** Sends messages in batches of 100 and marks them handled. Returns transactions created. */
        suspend fun send(messages: List<DetectedSms>): Int {
            val api = LedgerApp.instance.api
            val queue = SmsQueue(LedgerApp.instance)
            var created = 0
            messages.chunked(100).forEach { batch ->
                val saved: List<Transaction> = api.post("/imports/sms", SmsMessages(batch.map { it.body }))
                created += saved.size
                queue.handled(batch.map { it.id })
            }
            return created
        }

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<SmsWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("sms_import", ExistingWorkPolicy.REPLACE, request)
        }

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, "SMS import", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bank messages found on this phone"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        fun clearNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

        private fun notify(context: Context, title: String, text: String, target: String = "sms") {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            createChannel(context)
            val open = PendingIntent.getActivity(
                context, target.hashCode(),
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title).setContentText(text)
                .setContentIntent(open).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }
}
