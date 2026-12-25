package com.ab0x.bearing.device

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.core.uwb.*
import com.ab0x.bearing.core.Vault
import kotlinx.coroutines.*

/** Ultra-wideband, on the phones that have it: distance to a hand's width, and direction from the chip itself. */
class Uwb(private val c: Context, private val vault: Vault, private val onHit: (Double, Double?) -> Unit) {
    val able = Build.VERSION.SDK_INT >= 31 && c.packageManager.hasSystemFeature("android.hardware.uwb")
    @Volatile var card: ByteArray? = null; private set
    @Volatile var note = if (able) "Off" else "This phone does not have it"; private set
    private var scope: CoroutineScope? = null; private var client: UwbClientSessionScope? = null; private var job: Job? = null; private var talking: List<Byte>? = null

    fun start() {
        if (!able || scope != null) return; if (!c.has(Manifest.permission.UWB_RANGING)) { note = "Needs permission"; return }
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Default); scope = sc; note = "Starting"; sc.launch { prepare() }
    }
    private suspend fun prepare() { runCatching {
        val m = UwbManager.createInstance(c)
        if (vault.host) { val s = m.controllerSessionScope(); client = s; card = s.localAddress.address.copyOf(2) + byteArrayOf(s.uwbComplexChannel.channel.toByte(), s.uwbComplexChannel.preambleIndex.toByte()) }
        else { val s = m.controleeSessionScope(); client = s; card = s.localAddress.address.copyOf(2) + byteArrayOf(0, 0) }
        note = "Waiting for the other phone" }.onFailure { note = "Could not start" } }

    fun meet(theirs: ByteArray) {
        val sc = scope ?: return; val s = client ?: return; val mine = card ?: return; if (talking == theirs.toList()) return; talking = theirs.toList(); val old = job
        val ch = if (vault.host) mine else theirs
        job = sc.launch { old?.cancelAndJoin(); runCatching {
            s.prepareSession(RangingParameters(uwbConfigType = RangingParameters.CONFIG_UNICAST_DS_TWR, sessionId = vault.radioId, subSessionId = 0, sessionKeyInfo = vault.radioKey, subSessionKeyInfo = null,
                complexChannel = UwbComplexChannel(ch[2].toInt(), ch[3].toInt()), peerDevices = listOf(UwbDevice.createForAddress(theirs.copyOf(2))), updateRateType = RangingParameters.RANGING_UPDATE_RATE_AUTOMATIC))
                .collect { r -> if (r is RangingResult.RangingResultPosition) { val d = r.position.distance?.value; if (d != null) { note = "Measuring"; onHit(d.toDouble(), r.position.azimuth?.value?.toDouble()) } } else if (r is RangingResult.RangingResultPeerDisconnected) note = "Out of reach" }
        }.onFailure { if (it !is CancellationException) { note = "Out of reach"; talking = null; card = null; client = null; delay(3000); prepare() } } }
    }
    fun stop() { scope?.cancel(); scope = null; client = null; card = null; talking = null; if (able) note = "Off" }
}
