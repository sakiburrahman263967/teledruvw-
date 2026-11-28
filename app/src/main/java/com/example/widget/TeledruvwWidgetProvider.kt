package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.db.TeledruvwDatabase
import com.example.util.Formatters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TeledruvwWidgetProvider : AppWidgetProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun database(): TeledruvwDatabase
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    WidgetEntryPoint::class.java
                )
                val db = entryPoint.database()
                val currentAccount = db.accountDao().getCurrent()
                val folders = if (currentAccount != null) {
                    db.folderDao().getAllForAccount(currentAccount.id)
                } else {
                    emptyList()
                }
                val totalBytes = folders.sumOf { it.totalBytes }
                val folderCount = folders.count { !it.archived }

                for (appWidgetId in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_teledruvw)
                    views.setTextViewText(R.id.widget_storage_value, "${Formatters.formatBytes(totalBytes)} used")
                    views.setTextViewText(
                        R.id.widget_subtitle,
                        if (currentAccount != null) {
                            "${currentAccount.name} • $folderCount folders"
                        } else {
                            "Sign in to sync Telegram vault"
                        }
                    )

                    val openIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val openPending = PendingIntent.getActivity(
                        context,
                        0,
                        openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_root, openPending)

                    val uploadIntent = Intent(context, MainActivity::class.java).apply {
                        action = ACTION_QUICK_UPLOAD
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val uploadPending = PendingIntent.getActivity(
                        context,
                        1,
                        uploadIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_upload_btn, uploadPending)

                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_QUICK_UPLOAD = "com.example.ACTION_QUICK_UPLOAD"

        fun triggerUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TeledruvwWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                val intent = Intent(context, TeledruvwWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
