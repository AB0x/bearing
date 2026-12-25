package com.ab0x.bearing.device

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ab0x.bearing.BearingApp
import com.ab0x.bearing.MainActivity
import com.ab0x.bearing.R

/** Keeps the search alive with the screen off, and always shows that it is running. */
class ShareService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "stop") { (application as BearingApp).engine.shut(); stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("share", getString(R.string.channel), NotificationManager.IMPORTANCE_LOW))
        val name = i?.getStringExtra("name")?.ifBlank { null } ?: "them"
        val n = NotificationCompat.Builder(this, "share").setSmallIcon(R.drawable.ic_mark).setContentTitle("Finding $name").setContentText("Your phone can be found by them until you stop.").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Stop", PendingIntent.getService(this, 1, Intent(this, ShareService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)).build()
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE; if (has(Manifest.permission.ACCESS_FINE_LOCATION)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        runCatching { ServiceCompat.startForeground(this, 1, n, type) }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }
}
