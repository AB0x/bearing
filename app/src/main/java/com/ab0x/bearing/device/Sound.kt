package com.ab0x.bearing.device

import android.Manifest
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.*
import android.os.*
import com.ab0x.bearing.core.*
import kotlin.math.*

/** Distance by chirps, for the last few metres. Both phones time the same pair of chirps and compare notes. */
class Chirper(private val c: Context, private val h: Handler, private val leader: Boolean, private val onDistance: (Double) -> Unit) {
    private var mic: Mic? = null; private var clips = emptyList<Clip>(); private var quiet = true
    var seq = 0; private set
    var gap = 0.0; private set
    var note = "Off"; private set
    private var myAt = 0L; private var theirAt = 0L; private var theirSeq = -1; private var theirGap = 0.0; private var doneAt = 0L
    val on get() = mic != null

    fun set(want: Boolean, silent: Boolean) {
        if (want == on && silent == quiet) return; stop(); if (!want) return
        if (!c.has(Manifest.permission.RECORD_AUDIO)) { note = "Needs the microphone permission"; return }
        quiet = silent; note = "Chirping"; val r = SoundRanger(RATE, leader, silent); val cl = listOf(Clip(r.up.wave, .8f), Clip(r.down.wave, .8f)); clips = cl; var last = 0
        mic = Mic(c, Chirp.HOP, false) { x, y -> when (r.feed(x, y)) { SoundRanger.Act.PLAY_UP -> cl[0].play(); SoundRanger.Act.PLAY_DOWN -> cl[1].play(); else -> {} }
            if (r.seq != last) { last = r.seq; val g = r.gap; h.post { gap = g; seq = last; myAt = SystemClock.elapsedRealtime(); match() } } }.also { it.start() }
    }
    fun stop() { mic?.stop(); mic = null; clips.forEach { it.release() }; clips = emptyList(); note = "Off"; seq = 0; gap = 0.0; theirSeq = -1 }
    fun theirs(s: Int, g: Double) { if (s == theirSeq) return; theirSeq = s; theirGap = g; theirAt = SystemClock.elapsedRealtime(); match() }
    private fun match() {
        if (gap == 0.0 || theirGap == 0.0 || abs(myAt - theirAt) > 1700 || max(myAt, theirAt) < doneAt + 200) return
        val d = SoundRanger.metres(if (leader) gap else theirGap, if (leader) theirGap else gap, RATE); if (d in -.5..40.0) { doneAt = SystemClock.elapsedRealtime(); note = "Measuring"; onDistance(max(0.05, d)) }
    }
}

/** Makes this phone easy to notice: a loud rising call, buzzing and a flashing light. */
class Beacon(private val c: Context) {
    private var track: AudioTrack? = null; private val h = Handler(Looper.getMainLooper()); private var lit = false
    @Volatile var ringing = false; private set
    @Volatile var flashing = false; private set
    private val cams = c.getSystemService(CameraManager::class.java)
    private val lamp by lazy { runCatching { cams.cameraIdList.firstOrNull { cams.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true } }.getOrNull() }
    private val vib = c.getSystemService(Vibrator::class.java)

    fun ring(on: Boolean) {
        if (on == ringing) return; ringing = on
        if (on) { runCatching {
            // Two rising sweeps in the band ears notice best, then a breath of silence.
            val n = RATE * 3 / 2; var ph = 0.0; val w = FloatArray(n) { i -> val t = i.toDouble() / RATE; val u = t % .5; if (t >= 1.0) 0f else { ph += 2 * PI * (900 + 2600 * u / .5) / RATE; (sin(ph) * min(1.0, min(u, .5 - u) * 60)).toFloat() } }
            track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 4).build().apply { write(w, 0, n, AudioTrack.WRITE_BLOCKING); setLoopPoints(0, n, -1); play() } }
            runCatching { vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 500), 0)) }
        } else { runCatching { track?.stop(); track?.release() }; track = null; runCatching { vib?.cancel() } }
        lights()
    }
    fun flash(on: Boolean) { flashing = on; lights() }
    fun tap(strong: Boolean) { if (!ringing) runCatching { vib?.vibrate(VibrationEffect.createOneShot(if (strong) 40 else 18, if (strong) 220 else 110)) } }
    fun stop() { ring(false); flash(false) }

    // Slower than three flashes a second, which is the limit for people sensitive to flicker.
    private val blink = object : Runnable { override fun run() { val id = lamp ?: return; if (!ringing && !flashing) { lit = false; runCatching { cams.setTorchMode(id, false) }; return }; lit = !lit; runCatching { cams.setTorchMode(id, lit) }; h.postDelayed(this, 330) } }
    private fun lights() { h.removeCallbacks(blink); h.post(blink) }
}
