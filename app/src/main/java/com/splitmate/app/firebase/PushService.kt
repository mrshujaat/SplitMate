package com.splitmate.app.firebase

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.splitmate.app.MainActivity
import com.splitmate.app.R

/** Shows incoming FCM pushes (sent by the Cloud Function) as notifications. */
class PushService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.data["title"]
            ?: message.notification?.title ?: "SplitMate"
        val body = message.data["body"]
            ?: message.notification?.body ?: ""
        // Don't notify the person who caused the event.
        val sender = message.data["senderEmail"]
        val me = com.splitmate.app.data.Repository.currentUserEmail
        if (sender != null && sender.isNotEmpty() && sender.equals(me, true)) return
        show(title, body)
    }

    override fun onNewToken(token: String) {
        // Topic-based messaging; individual tokens aren't stored anywhere.
    }

    private fun show(title: String, body: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "SplitMate updates", NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    companion object {
        const val CHANNEL_ID = "splitmate_updates"
    }
}
