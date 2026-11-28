package com.example.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val progressChannel = NotificationChannel(
                CHANNEL_TRANSFERS,
                "Cloud Transfers",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active upload and download progress"
            }
            val alertsChannel = NotificationChannel(
                CHANNEL_TRANSFER_ALERTS,
                "Transfer Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Completed and failed transfer notifications"
            }
            nm.createNotificationChannel(progressChannel)
            nm.createNotificationChannel(alertsChannel)
        }
    }

    fun buildTransferProgressNotification(
        fileName: String,
        isUpload: Boolean,
        progressPercent: Int
    ): Notification {
        val actionLabel = if (isUpload) "Uploading" else "Downloading"
        return NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$actionLabel $fileName")
            .setContentText("$progressPercent% complete")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent.coerceIn(0, 100), progressPercent <= 0)
            .build()
    }

    fun notifyTransferComplete(id: Int, fileName: String, isUpload: Boolean) {
        if (!canPostNotifications()) return
        val title = if (isUpload) "Upload complete" else "Download complete"
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFER_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(fileName)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    fun notifyTransferFailed(id: Int, fileName: String, error: String?) {
        if (!canPostNotifications()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFER_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Transfer failed: $fileName")
            .setContentText(error ?: "Tap to retry when connected")
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    companion object {
        const val CHANNEL_TRANSFERS = "teledruvw_transfers"
        const val CHANNEL_TRANSFER_ALERTS = "teledruvw_transfer_alerts"
    }
}
