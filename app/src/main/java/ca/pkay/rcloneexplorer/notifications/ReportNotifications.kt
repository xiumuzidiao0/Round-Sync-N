package ca.pkay.rcloneexplorer.notifications

import android.app.PendingIntent
import android.app.PendingIntent.FLAG_IMMUTABLE
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ca.pkay.rcloneexplorer.BroadcastReceivers.ClearReportBroadcastReciever
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.util.NotificationUtils

class ReportNotifications(var mContext: Context) {

    private val prefs = mContext.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val CHANNEL_REPORT_ID = "ca.pkay.rcexplorer.sync_report"

        private const val PREFS_NAME = "notifications_report"

        private const val NOTIFICATION_ID_SUCESS_REPORT = 90
        private const val NOTIFICATION_ID_FAIL_REPORT = 91

        const val REPORT_SUCCESS_DELETE_INTENT = "REPORT_SUCCESS_DELETE_INTENT"
        const val REPORT_FAIL_DELETE_INTENT = "REPORT_FAIL_DELETE_INTENT"

        private const val KEY_CACHE_SUCCESS = "NOTIFICATION_CACHE_SUCCESS"
        private const val KEY_CACHE_FAIL = "NOTIFICATION_CACHE_FAIL"
        private const val KEY_LAST_SUCCESS_ID = "NOTIFICATION_LAST_SUCCESS_ID"
        private const val KEY_LAST_FAIL_ID = "NOTIFICATION_LAST_FAIL_ID"
    }

    fun lastSuccededNotification(id: Int) {
        prefs.edit().putInt(KEY_LAST_SUCCESS_ID, id).apply()
    }

    fun cancelLastSuccededNotification() {
        val lastId = prefs.getInt(KEY_LAST_SUCCESS_ID, 0)
        NotificationManagerCompat.from(mContext).cancel(lastId)
    }

    fun addToSuccessReport(title: String, line: String) {
        prependReportEntry(KEY_CACHE_SUCCESS, title, line)
    }

    fun showSuccessReport(title: String, line: String) {
        val notificationContent = prependReportEntry(KEY_CACHE_SUCCESS, title, line)

        val builder = NotificationCompat.Builder(mContext, CHANNEL_REPORT_ID)
            .setSmallIcon(R.drawable.ic_twotone_cloud_done_24)
            .setContentTitle(mContext.getString(R.string.operation_report_success_title))
            .setContentText(
                mContext.getString(
                    R.string.operation_report_success_short_content,
                    countEntries(notificationContent)
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    notificationContent
                )
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setDeleteIntent(createDeleteIntent(REPORT_SUCCESS_DELETE_INTENT))

        val notificationManager = NotificationManagerCompat.from(mContext)
        notificationManager.cancel(NOTIFICATION_ID_SUCESS_REPORT)
        NotificationUtils.createNotification(mContext, NOTIFICATION_ID_SUCESS_REPORT, builder.build())
    }

    fun lastFailedNotification(id: Int) {
        prefs.edit().putInt(KEY_LAST_FAIL_ID, id).apply()
    }

    fun cancelLastFailedNotification() {
        val lastId = prefs.getInt(KEY_LAST_FAIL_ID, 0)
        NotificationManagerCompat.from(mContext).cancel(lastId)
    }

    fun addToFailureReport(title: String, line: String) {
        prependReportEntry(KEY_CACHE_FAIL, title, line)
    }

    fun showFailReport(title: String, line: String) {
        val notificationContent = prependReportEntry(KEY_CACHE_FAIL, title, line)

        val builder = NotificationCompat.Builder(mContext, CHANNEL_REPORT_ID)
            .setSmallIcon(R.drawable.ic_twotone_cloud_error_24)
            .setContentTitle(mContext.getString(R.string.operation_report_fail_title))
            .setContentText(
                mContext.getString(
                    R.string.operation_report_fail_short_content,
                    countEntries(notificationContent)
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    notificationContent
                )
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setDeleteIntent(createDeleteIntent(REPORT_FAIL_DELETE_INTENT))

        val notificationManager = NotificationManagerCompat.from(mContext)
        notificationManager.cancel(NOTIFICATION_ID_FAIL_REPORT)
        NotificationUtils.createNotification(mContext, NOTIFICATION_ID_FAIL_REPORT, builder.build())
    }

    fun clearSuccessReport() {
        synchronized(Companion) {
            prefs.edit().remove(KEY_CACHE_SUCCESS).apply()
        }
    }

    fun clearFailureReport() {
        synchronized(Companion) {
            prefs.edit().remove(KEY_CACHE_FAIL).apply()
        }
    }

    private fun createDeleteIntent(action: String): PendingIntent? {
        val intent = Intent(mContext, ClearReportBroadcastReciever::class.java)
        intent.action = action
        val requestCode = if (action == REPORT_SUCCESS_DELETE_INTENT) {
            NOTIFICATION_ID_SUCESS_REPORT
        } else {
            NOTIFICATION_ID_FAIL_REPORT
        }
        return PendingIntent.getBroadcast(
            mContext,
            requestCode,
            intent,
            PendingIntent.FLAG_ONE_SHOT or FLAG_IMMUTABLE
        )
    }

    fun getFailures(): Int {
        val notificationContent = prefs.getString(KEY_CACHE_FAIL, "") ?: ""
        return countEntries(notificationContent)
    }

    fun getSucesses(): Int {
        val notificationContent = prefs.getString(KEY_CACHE_SUCCESS, "") ?: ""
        return countEntries(notificationContent)
    }

    private fun prependReportEntry(key: String, title: String, line: String): String {
        val content = "$title: $line\n"
        synchronized(Companion) {
            val current = prefs.getString(key, "") ?: ""
            val updated = if (current.isEmpty()) content else content + current
            prefs.edit().putString(key, updated).apply()
            return updated
        }
    }

    private fun countEntries(content: String): Int {
        return if (content.isEmpty()) 0 else content.trimEnd('\n').lines().size
    }
}
