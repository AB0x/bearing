package com.ab0x.bearing.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.location.*
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import com.ab0x.bearing.core.*
import kotlin.math.*

/** Satellite position, which needs no SIM and no internet, plus the raw satellite distances behind it. */
@SuppressLint("MissingPermission")
class Position(private val c: Context, private val h: Handler, private val onFix: () -> Unit) {
    private val lm = c.getSystemService(LocationManager::class.java)
    var fix: Location? = null; private set
    var declination = 0.0; private set
    /** The last few seconds of raw readings, to match the instant of the partner's. */
    val skies = ArrayDeque<Sky>()
    var inUse = 0; private set
    var note = "Off"; private set
    private val where = HashMap<Int, DoubleArray>(); private var on = false
    val age get() = fix?.let { (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1e9 } ?: 1e9
    fun place() = fix?.takeIf { age < 60 }?.let { Place(it.latitude, it.longitude, it.accuracy.toDouble(), if (it.hasAltitude()) it.altitude else null, age) }

    private val loc = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val o = fix; // A rough network position must not replace a recent good satellite one.
            if (o != null && age < 8 && l.accuracy > o.accuracy * 1.8f) return
            fix = l; declination = GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), l.altitude.toFloat(), System.currentTimeMillis()).declination.toDouble(); note = "Fixed"; onFix() }
        override fun onProviderDisabled(p: String) {}
        override fun onProviderEnabled(p: String) {}
        @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: android.os.Bundle?) {}
    }
    private val status = object : GnssStatus.Callback() { override fun onSatelliteStatusChanged(s: GnssStatus) { inUse = (0 until s.satelliteCount).count { s.usedInFix(it) }; for (i in 0 until s.satelliteCount) id(s.getConstellationType(i), s.getSvid(i))?.let { where[it] = doubleArrayOf(s.getAzimuthDegrees(i).toDouble(), s.getElevationDegrees(i).toDouble()) } } }
    private val raw = object : GnssMeasurementsEvent.Callback() { override fun onGnssMeasurementsReceived(e: GnssMeasurementsEvent) { runCatching { sky(e) }.getOrNull()?.let { skies.addLast(it); while (skies.size > 8) skies.removeFirst() } } }

    fun start(network: Boolean) {
        stop(); if (!c.has(Manifest.permission.ACCESS_FINE_LOCATION)) { note = "Needs the location permission"; return }
        on = true; note = "Searching for satellites"; val want = buildList { add(LocationManager.GPS_PROVIDER); if (network) { add(LocationManager.NETWORK_PROVIDER); if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER) } }
        for (p in want) if (p in lm.allProviders) runCatching { lm.requestLocationUpdates(p, 1000L, 0f, loc, h.looper) }
        runCatching { lm.registerGnssStatusCallback(status, h) }
        runCatching { if (Build.VERSION.SDK_INT >= 31) lm.registerGnssMeasurementsCallback(GnssMeasurementRequest.Builder().setFullTracking(true).build(), { h.post(it) }, raw) else lm.registerGnssMeasurementsCallback(raw, h) }
    }
    fun stop() { if (!on) return; on = false; runCatching { lm.removeUpdates(loc) }; runCatching { lm.unregisterGnssStatusCallback(status) }; runCatching { lm.unregisterGnssMeasurementsCallback(raw) }; fix = null; skies.clear(); where.clear(); inUse = 0; note = "Off" }

    private fun id(family: Int, n: Int): Int? = when (family) { GnssStatus.CONSTELLATION_GPS -> n; GnssStatus.CONSTELLATION_GALILEO -> 64 + n; GnssStatus.CONSTELLATION_BEIDOU -> 128 + n; else -> null }?.takeIf { n in 1..63 }

    /** Raw distance is the signal's travel time by this phone's own clock, times the speed of light. */
    private fun sky(e: GnssMeasurementsEvent): Sky? {
        val k = e.clock; if (!k.hasFullBiasNanos()) return null; val week = 604_800_000_000_000L; val now = Math.floorMod(k.timeNanos - k.fullBiasNanos, week); val bias = if (k.hasBiasNanos()) k.biasNanos else 0.0
        val ms = (now - bias).let { Math.round(it / 1e6) }; val slip = ms / 1e3 - (now - bias) / 1e9; val out = LinkedHashMap<Int, Sat>()
        for (m in e.measurements) {
            val i = id(m.constellationType, m.svid) ?: continue; val st = m.state; if (st and GnssMeasurement.STATE_CODE_LOCK == 0 && st and GnssMeasurement.STATE_GAL_E1BC_CODE_LOCK == 0) continue
            if (st and (GnssMeasurement.STATE_TOW_DECODED or GnssMeasurement.STATE_TOW_KNOWN) == 0 || m.receivedSvTimeUncertaintyNanos > 70) continue
            if (m.hasCarrierFrequencyHz() && m.carrierFrequencyHz < 1.55e9f || out.containsKey(i)) continue
            var t = now - (if (m.constellationType == GnssStatus.CONSTELLATION_BEIDOU) 14_000_000_000L else 0L) - m.receivedSvTimeNanos; t = Math.floorMod(t, week); if (t > week / 2) t -= week
            val d = (t + m.timeOffsetNanos - bias) * .299792458; if (abs(d) > 3e8) continue
            val w = where[i]; out[i] = Sat(i, d + m.pseudorangeRateMetersPerSecond * slip, m.pseudorangeRateMetersPerSecond, w?.get(0) ?: Double.NaN, w?.get(1) ?: Double.NaN, m.cn0DbHz)
        }
        return if (out.size < 4) null else Sky(Math.floorMod(ms, 604_800_000L), out.values.toList())
    }
}
