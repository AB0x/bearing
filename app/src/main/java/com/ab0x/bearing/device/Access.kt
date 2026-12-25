package com.ab0x.bearing.device

import android.Manifest.permission.*
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

fun Context.has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

object Access {
    val radio = if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT) else emptyList()
    val place = listOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    val all = radio + place + (if (Build.VERSION.SDK_INT >= 33) listOf(NEARBY_WIFI_DEVICES, POST_NOTIFICATIONS) else emptyList()) + (if (Build.VERSION.SDK_INT >= 31) listOf(UWB_RANGING) else emptyList()) + RECORD_AUDIO
    fun ready(c: Context) = (radio + ACCESS_FINE_LOCATION).all { c.has(it) }

    enum class Fix { PERMISSION, BLUETOOTH, LOCATION, WIFI }
    /** What the person still has to switch on, most important first. */
    fun missing(c: Context): List<Fix> = buildList {
        if (!ready(c)) add(Fix.PERMISSION)
        val b = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter; if (b != null && !b.isEnabled) add(Fix.BLUETOOTH)
        if (!LocationManagerCompat.isLocationEnabled(c.getSystemService(LocationManager::class.java))) add(Fix.LOCATION)
        if (!c.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled) add(Fix.WIFI)
    }
}
