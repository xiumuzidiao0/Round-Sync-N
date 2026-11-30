package ca.pkay.rcloneexplorer.BroadcastReceivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ca.pkay.rcloneexplorer.notifications.ReportNotifications

class ClearReportBroadcastReciever : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent) {
        if (context == null) {
            return
        }
        val reportNotifications = ReportNotifications(context)
        when (intent.action) {
            ReportNotifications.REPORT_SUCCESS_DELETE_INTENT -> reportNotifications.clearSuccessReport()
            ReportNotifications.REPORT_FAIL_DELETE_INTENT -> reportNotifications.clearFailureReport()
        }
    }
}
