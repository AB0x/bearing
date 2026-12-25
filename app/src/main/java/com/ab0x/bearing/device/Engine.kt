package com.ab0x.bearing.device

import android.content.Context
import android.content.Intent
import android.os.*
import androidx.core.content.ContextCompat
import com.ab0x.bearing.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.*

/** One way the phones can reach or measure each other, as shown on the live data screen. */
class Link(val name: String, val value: String?, val detail: String, val live: Boolean)

class View(
    val person: Person, val practice: Boolean, val estimate: Estimate?, val say: Guide.Say, val silent: Double?, val via: List<String>, val rise: Double?,
    val theirWord: Word, val myWord: Word, val theirName: String?, val theyHold: Boolean, val iRing: Boolean, val ringing: Boolean, val flashing: Boolean,
    val links: List<Link>, val numbers: List<Pair<String, String>>, val cloud: FloatArray, val myPath: FloatArray, val theirPath: FloatArray, val online: Boolean, val internet: Boolean,
)

/** Joins every radio and sensor to the maths, for one person at a time. All of it runs on one background thread. */
class Engine(private val c: Context) {
    val store = Store(c); val beacon = Beacon(c)
    private val th = HandlerThread("engine").apply { start() }; private val h = Handler(th.looper)
    private val _view = MutableStateFlow<View?>(null); val view: StateFlow<View?> = _view
    private val _heading = MutableStateFlow(0.0); val heading: StateFlow<Double> = _heading

    private var person: Person? = null; private var vault: Vault? = null; private var sim: Practice? = null
    private val motion = Motion(c, h) { if (sim?.auto != true) _heading.value = it.heading }
    private val position = Position(c, h) { fixed = true }
    private var finder = Finder(); private var walker = motion.walker
    private var ble: Ble? = null; private var aware: Aware? = null; private var uwb: Uwb? = null; private var chirper: Chirper? = null; private var nets = emptyList<Mqtt>(); private val netNotes = HashMap<String, String>()

    private var session = 0; private var together = 0; private var word = Word.NONE; private var ringUntil = 0.0; private var hushUntil = 0.0; private var startedAt = 0.0
    private var last: Note? = null; private var lastAt = 0.0; private var lastFull = -1e9; private val links = LinkedHashMap<String, Double>(); private var partnerX = 0.0; private var partnerY = 0.0; private var theirName: String? = null
    private var doneX = 0.0; private var doneY = 0.0; private var doneDrift = 0.0
    private val bin = ArrayList<Double>(); private var binAt = 0.0; private var strength = Double.NaN; private var strengthAt = -1e9; private var packets = 0; private var rate = 0.0
    private var moveSince = 0.0; private var turnSince = 0.0; private var turnFrom = 0.0; private var rise: Double? = null
    private var theirs: Place? = null; private var theirsAt = -1e9; private var fixed = false; private var offsetAt = -1e9; private var theirSky: Sky? = null
    private var calibrate: ArrayList<Double>? = null; private var calibrateEnd = 0.0
    private val marks = LinkedHashMap<String, Triple<Double, Double, Double>>()
    private val mine = ArrayDeque<DoubleArray>(); private val their = ArrayDeque<DoubleArray>()
    private var beat = 0; private var lock: PowerManager.WakeLock? = null; private var hold = 0

    private fun now() = SystemClock.elapsedRealtimeNanos() / 1e9
    private fun mark(k: String, v: Double, s: Double) { marks[k] = Triple(v, s, now()) }
    private fun fresh(k: String, sec: Double) = marks[k]?.takeIf { now() - it.third < sec }

    // ---- what the screens call ----
    fun open(p: Person) { h.post { if (person?.id == p.id && sim == null) return@post; close(); begin(p, null) } }
    fun practise(auto: Boolean, skip: Int = 0) { h.post { close(); begin(Person("practice", "Practice", "", "", true), Practice(auto, skip)) } }
    fun shut() { h.post { close() } }
    fun mode(online: Boolean) { h.post { store.online = online; if (person != null && sim == null) reach() } }
    fun changed() { h.post { if (person != null && sim == null) reach() } }
    fun ringThem(on: Boolean) { h.post { ringUntil = if (on) now() + 30 else 0.0; tick() } }
    fun hush() { h.post { hushUntil = now() + 40; beacon.ring(false) } }
    fun flash(on: Boolean) { h.post { beacon.flash(on); publish() } }
    fun say(w: Word) { h.post { word = if (word == w) Word.NONE else w; publish() } }
    /** Both phones are side by side: the strongest thing the maths can be told. */
    fun sideBySide() { h.post { together = (together + 1) and 3; meet() } }
    /** A position that came as a text message. */
    fun textFix(p: Place) { h.post { theirs = Place(p.lat, p.lon, p.accuracy, null, 60.0); theirsAt = now(); fixed = true; links["Text message"] = now() } }
    fun myPlace(done: (Place?) -> Unit) { h.post { val p = position.place(); Handler(Looper.getMainLooper()).post { done(p) } } }
    fun visible(on: Boolean) { h.post { hold += if (on) 1 else -1; if (on) motionOn() else if (person == null) motion.stop() } }
    private fun motionOn() { motion.stop(); motion.start() }

    // ---- start and stop ----
    private fun begin(p: Person, s: Practice?) {
        person = p; sim = s; finder = Finder(System.nanoTime()).apply { p.reference?.let { refMean = it; refSd = 2.5 }; reset() }; walker = if (s?.auto == true) Walker() else motion.walker
        session = if (s == null) store.nextSession() else 0; last = null; links.clear(); marks.clear(); theirName = null; rise = null; theirs = null; theirsAt = -1e9; theirSky = null; strength = Double.NaN; strengthAt = -1e9; lastFull = -1e9
        doneX = walker.x; doneY = walker.y; doneDrift = walker.drift; partnerX = 0.0; partnerY = 0.0; mine.clear(); their.clear(); bin.clear(); word = Word.NONE; ringUntil = 0.0; calibrate = null; startedAt = now(); offsetAt = -1e9; binAt = now(); packets = 0; rate = 0.0
        motionOn()
        if (s == null) { val v = Vault.of(hex(p.key), p.host); vault = v
            ble = Ble(c, h, { store.relay }, { b, r -> small(b, r) }, { b, r -> full(b, r, if (r == null) "Passed on" else if (ble?.longRange == true) "Long-range Bluetooth" else "Bluetooth") })
            aware = Aware(c, h, { v.seal(compose().small(), true) }, { v.open(it, true) != null }, { full(it, null, "Wi-Fi") }) { d, sd, _ -> mark("rtt", d, sd); if (d in -3.0..400.0) finder.range(max(.3, d), max(.9, sd), rise ?: 0.0) }
            uwb = Uwb(c, v) { d, az -> h.post { mark("uwb", d, .2); links["Ultra-wideband"] = now(); finder.range(max(.1, d), .25, rise ?: 0.0); if (az != null && motion.pose.pitch > 35) finder.direction(motion.pose.heading + az, 9.0) } }
            chirper = Chirper(c, h, p.host) { d -> mark("sound", d, .1); finder.range(d, .2, rise ?: 0.0) }
            ble?.start(); aware?.start(); uwb?.start(); reach()
            lock = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bearing:share").apply { acquire(6 * 3600_000L) }
            runCatching { ContextCompat.startForegroundService(c, Intent(c, ShareService::class.java).putExtra("name", p.name)) }
        } else s.warm()
        h.removeCallbacks(loop); h.post(loop)
    }
    private fun close() {
        h.removeCallbacks(loop); ble?.stop(); aware?.stop(); uwb?.stop(); chirper?.stop(); nets.forEach { it.stop() }; nets = emptyList(); netNotes.clear(); position.stop(); beacon.stop(); ble = null; aware = null; uwb = null; chirper = null
        runCatching { lock?.release() }; lock = null; if (sim == null && person != null) c.stopService(Intent(c, ShareService::class.java)); person = null; vault = null; sim = null; _view.value = null; if (hold <= 0) motion.stop()
    }
    /** Turns satellites and internet on or off to suit the chosen mode. */
    private fun reach() {
        val v = vault ?: return; nets.forEach { it.stop() }; nets = emptyList(); netNotes.clear()
        if (store.online || store.satellites) position.start(store.online) else position.stop()
        if (!store.online) return; val me = if (v.host) "a" else "b"; val them = if (v.host) "b" else "a"
        val own = store.server.takeIf { it.isNotBlank() }?.let { s -> val a = s.substringBeforeLast(":"); listOf(a to (s.substringAfterLast(":", "8883").toIntOrNull() ?: 8883)) }
        nets = (own ?: SERVERS).map { (host, port) -> Mqtt(host, port, "bearing1/${v.topic}/$them", "bearing1/${v.topic}/$me", { s -> h.post { netNotes[host] = s } }) { b -> h.post { full(b, null, "Internet") } } }
    }

    private val loop = object : Runnable { override fun run() { runCatching { tick() }.onFailure { android.util.Log.e("Bearing", "tick", it) }; h.postDelayed(this, 200) } }

    private fun tick() {
        val t = now(); beat++; val s = sim
        if (s != null) s.step(.2) else {
            if (t - startedAt > 6 * 3600) { close(); return }
            walk(); if (bin.isNotEmpty() && t - binAt > .8) flushStrength(t); satellites(t)
            if (beat % 2 == 0) { val n = compose(); vault?.let { v -> ble?.shout(v.seal(if (beat % 8 == 2) n.extra() else n.small(), true)); if (beat % 6 == 0) { val f = v.seal(n.full(), false); ble?.shoutFar(f); aware?.send(f) }; if (beat % 10 == 0) { val f = v.seal(n.full(), false); nets.forEach { it.send(f) } } } }
            if (beat % 4 == 1 || Math.random() < .1) aware?.range()
            if (beat % 40 == 0) { ble?.nudge(); aware?.nudge(); uwb?.start() }
            if (beat % 25 == 0) { rate = packets / 5.0; packets = 0 }
            calibrate?.let { l -> if (t > calibrateEnd) { if (l.size >= 5) { val r = l.sorted()[l.size / 2] - 3.7; finder.refMean = r; finder.refSd = 2.5; keep(person!!.copy(reference = r)) }; calibrate = null } }
            val near = finder.estimate()?.let { it.near < 40 } == true || fresh("rtt", 6.0)?.let { it.first < 40 } == true; val heard = last?.takeIf { t - lastAt < 8 }
            chirper?.set(near && canChirp() && heard?.sound == true, !(store.sound == SoundUse.AUDIBLE || heard?.loud == true))
            beacon.ring(heard?.ring == true && t > hushUntil)
        }
        publish()
    }
    private fun canChirp() = store.sound != SoundUse.OFF && c.has(android.Manifest.permission.RECORD_AUDIO) && hold > 0

    /** Feeds my own new steps to the maths. */
    private fun walk() {
        val dx = walker.x - doneX; val dy = walker.y - doneY; if (dx == 0.0 && dy == 0.0) return; val dd = walker.drift - doneDrift
        doneX = walker.x; doneY = walker.y; doneDrift = walker.drift; moveSince += hypot(dx, dy); finder.moved(dx, dy, dd, 0.0, 0.0, 0.0); trail(mine, walker.x, walker.y)
    }
    private fun trail(l: ArrayDeque<DoubleArray>, x: Double, y: Double) { val e = l.lastOrNull(); if (e == null || hypot(e[0] - x, e[1] - y) > .6) { l.addLast(doubleArrayOf(x, y)); while (l.size > 400) l.removeFirst() } }

    private fun flushStrength(t: Double) {
        val v = bin.average(); bin.clear(); binAt = t; strength = if (strength.isNaN() || t - strengthAt > 6) v else strength + (v - strength) * .4; strengthAt = t; calibrate?.add(v)
        val face = _heading.value; turnSince = abs(wrap180(face - turnFrom)); turnFrom = face
        // Standing still tells the maths nothing new, so repeated readings from one spot count for little.
        val trust = (.1 + moveSince * .3 + turnSince / 90 * .3).coerceAtMost(.6); moveSince = 0.0
        finder.strength(v, face.takeIf { motion.held }, last?.heading?.takeIf { last?.held == true }, rise ?: 0.0, trust)
    }

    private fun compose(): Note { val t = now(); val p = position.place(); return Note(((System.currentTimeMillis() / 250) and 0xFFFF).toInt(), session, motion.held, walker.walking(SystemClock.elapsedRealtimeNanos() / 1e9), t < ringUntil, word, canChirp(), together, walker.x, walker.y, walker.drift, _heading.value, motion.pressure,
        p?.let { Note.fraction(it.lat) }, p?.let { Note.fraction(it.lon) }, p?.accuracy ?: 0.0, strength.takeIf { !it.isNaN() && t - strengthAt < 4 }, store.myName, chirper?.takeIf { it.on && it.seq > 0 }?.seq, chirper?.gap ?: 0.0, uwb?.card, p, position.skies.lastOrNull(), store.sound == SoundUse.AUDIBLE) }

    // ---- hearing the other phone ----
    private fun small(b: ByteArray, rssi: Int?): Boolean { val x = vault?.open(b, true) ?: return false; Note.read(x)?.let { heard(it, if (rssi == null) "Passed on" else "Bluetooth", rssi) }; return true }
    private fun full(b: ByteArray, rssi: Int?, via: String) { val x = vault?.open(b, false) ?: return; Note.read(x)?.let { lastFull = now(); heard(it, via, rssi) } }

    private fun heard(n: Note, via: String, rssi: Int?) {
        val t = now(); links[via] = t; packets++; if (rssi != null && rssi < 0) bin.add(rssi.toDouble())
        // The smallest packets carry only the start of a name, so a longer version replaces it, but never a name typed on this phone.
        n.name?.let { val old = theirName; if (old == null || (it.length > old.length && it.startsWith(old))) { theirName = it; person?.let { p -> if (p.name.isBlank() || p.name == old) keep(p.copy(name = it)) } } }
        n.gapSeq?.let { chirper?.theirs(it, n.gap) }; n.uwb?.let { uwb?.meet(it) }
        if (n.session < 0) return
        val o = last; if (o != null && !Note.newer(n.tick, o.tick) && t - lastAt < 5) { more(n, t); return }
        if (o == null) { partnerX = n.x; partnerY = n.y } else if (o.session == n.session) {
            val dx = Note.wrapDiff(n.x, o.x, 16384.0); val dy = Note.wrapDiff(n.y, o.y, 16384.0); val dd = Note.wrapDiff(n.drift, o.drift, 4096.0).coerceAtLeast(0.0)
            if (dx != 0.0 || dy != 0.0) { finder.moved(0.0, 0.0, 0.0, dx, dy, dd); moveSince += hypot(dx, dy); partnerX += dx; partnerY += dy; trail(their, partnerX, partnerY) }
        } else { val lost = min(100.0, 1.2 * (t - lastAt)); finder.moved(0.0, 0.0, 0.0, 0.0, 0.0, lost); their.clear() }
        val was = o?.together; last = n; lastAt = t
        if (was != null && was != n.together) meet()
        n.heard?.let { finder.strength(it, _heading.value.takeIf { motion.held }, n.heading.takeIf { n.held }, rise ?: 0.0, .12) }
        val mp = motion.pressure; val lift = person?.lift; if (mp != null && n.pressure != null && lift != null) { val r = Geo.climb(mp, n.pressure) - lift; rise = rise?.let { it + (r - it) * .08 } ?: r }
        more(n, t)
    }
    private fun more(n: Note, t: Double) {
        if (n.place != null) { theirs = n.place; theirsAt = t; fixed = true }
        else if (n.latPart != null && n.lonPart != null && t - lastFull > 4) position.fix?.let { f -> theirs = Place(Note.unfold(n.latPart, f.latitude), Note.unfold(n.lonPart, f.longitude), n.accuracy, null, 1.0); theirsAt = t; fixed = true }
        if (n.sky != null) theirSky = n.sky
    }

    private fun satellites(t: Double) {
        val p = theirs; val f = position.fix
        if (fixed && p != null && f != null && position.age < 12 && t - offsetAt > 2) { fixed = false; offsetAt = t; val age = p.ageSec + (t - theirsAt); val moving = last?.word != Word.WAITING
            if (age < 900) { val o = Geo.offset(f.latitude, f.longitude, p.lat, p.lon); val q = Geo.toMagnetic(o[0], o[1], position.declination); val s = max(4.0, hypot(f.accuracy.toDouble(), p.accuracy) * 1.1) + if (moving) age * .7 else age * .1; mark("gps", hypot(o[0], o[1]), s); finder.offset(q[0], q[1], s) } }
        val a = theirSky ?: return; theirSky = null; val b = position.skies.minByOrNull { abs(it.weekMs - a.weekMs) } ?: return
        val r = Satellites.offset(b, a, rise ?: 0.0, if (rise != null) 3.0 else 10.0) ?: return; val q = Geo.toMagnetic(r.east, r.north, position.declination); mark("raw", hypot(r.east, r.north), r.sigma); finder.offset(q[0], q[1], r.sigma * 1.6 + 1)
    }

    private fun meet() { finder.together(); mine.clear(); their.clear(); val a = motion.pressure; val b = last?.pressure; if (a != null && b != null) { keep(person!!.copy(lift = Geo.climb(a, b))); rise = 0.0 }; calibrate = ArrayList(); calibrateEnd = now() + 5; beacon.tap(true); publish() }
    private fun keep(p: Person) { person = p; if (sim == null) store.save(p) }

    // ---- telling the screens ----
    private fun publish() {
        val p = person ?: return; val t = now(); val e = finder.estimate(); val silent = if (sim != null) .3 else if (last == null && links.isEmpty()) null else t - (links.values.maxOrNull() ?: lastAt)
        val good = sim != null || (motion.trusted && motion.hasCompass); val sweep = if (sim?.auto == true) 360.0 else motion.sweep.degrees(t)
        val cloud = FloatArray(600) { val i = it / 2 * (finder.x.size / 300); if (it % 2 == 0) finder.x[i].toFloat() else finder.y[i].toFloat() }
        val mx = walker.x; val my = walker.y; val ex = e?.let { it.metres * sin(it.bearing.rad) } ?: 0.0; val ey = e?.let { it.metres * cos(it.bearing.rad) } ?: 0.0
        fun flat(l: ArrayDeque<DoubleArray>, ox: Double, oy: Double) = FloatArray(l.size * 2) { val q = l[it / 2]; (if (it % 2 == 0) q[0] - ox else q[1] - oy).toFloat() }
        val via = links.filter { t - it.value < 8 }.keys.toList()
        _view.value = View(p, sim != null, e, Guide.next(e, _heading.value, silent, sweep, good), silent, via, rise, if (sim != null) Word.WAITING else last?.word ?: Word.NONE, word, theirName, last?.held ?: true, t < ringUntil, beacon.ringing, beacon.flashing,
            rows(t), numbers(e, t), cloud, flat(mine, mx, my), flat(their, partnerX - ex, partnerY - ey), store.online, nets.any { it.up })
    }
    private fun m(v: Double) = if (v < 10) "%.1f m".format(v) else "%.0f m".format(v)
    private fun rows(t: Double): List<Link> = buildList {
        fun r(name: String, key: String, sec: Double, idle: String) { val x = fresh(key, sec); add(Link(name, x?.let { m(it.first) }, if (x != null) "give or take ${m(x.second)}, ${(t - x.third).roundToInt()} s ago" else idle, x != null)) }
        val s = sim; if (s != null) { add(Link("Pretend Bluetooth", "%.0f dBm".format(s.lastDbm), "Weakened by distance and by bodies", true)); add(Link("Pretend Wi-Fi timing", m(s.lastFlight), "About a metre of error, with reflections", true)); add(Link("True answer", m(s.world.metres), "Bearing %.0f°, hidden from the maths".format(s.world.bearing), true)); return@buildList }
        val st = !strength.isNaN() && t - strengthAt < 6; add(Link("Bluetooth strength", if (st) "%.0f dBm".format(strength) else null, if (st) "%.0f packets a second".format(rate) + (last?.heard?.let { ", they hear me at %.0f dBm".format(it) } ?: "") else ble?.note ?: "Off", st))
        r("Wi-Fi flight time", "rtt", 6.0, aware?.note ?: "Off"); r("Ultra-wideband", "uwb", 4.0, uwb?.note ?: "Off"); r("Sound chirps", "sound", 7.0, if (chirper?.on == true) chirper!!.note else if (store.sound == SoundUse.OFF) "Switched off" else "Starts when they are near")
        r("Satellite positions", "gps", 15.0, when { position.fix == null -> position.note; theirs == null -> "Waiting for their position"; else -> "Out of date" }); r("Raw satellite difference", "raw", 15.0, if (position.skies.isEmpty()) "No raw readings yet" else "${position.skies.last().sats.size} satellites here, waiting for theirs")
        add(Link("Internet", if (nets.any { it.up }) "On" else null, if (!store.online) "Not used in no-network mode" else netNotes.entries.joinToString { "${it.key}: ${it.value}" }.ifEmpty { "Connecting" }, nets.any { it.up }))
    }
    private fun numbers(e: Estimate?, t: Double): List<Pair<String, String>> = buildList {
        if (e != null) { add("Bearing from magnetic north" to "%.0f° ± %.0f°".format(e.bearing, e.halfWidth)); add("Distance, two in three chance" to "${m(e.near)} to ${m(e.far)}"); add("Signal fade exponent" to "%.2f".format(e.exponent)); add("Lost through a body" to "%.0f dB".format(e.shadow)); add("Signal at one metre" to "%.0f dBm".format(e.reference)) }
        add("My heading" to "%.0f°".format(_heading.value)); add("My steps" to "${walker.steps}, ${m(hypot(walker.x, walker.y))} from start"); last?.let { add("Their heading" to if (it.held) "%.0f°".format(it.heading) else "Phone not held up") }
        if (sim == null) { add("Magnetic field" to if (motion.field.isNaN()) "No reading" else "%.0f µT".format(motion.field)); motion.pressure?.let { add("Air pressure" to "%.2f hPa".format(it)) }; add("Height difference" to (rise?.let { "%+.1f m".format(it) } ?: "Known after Side by side")); add("Satellites used" to "${position.inUse}") }
    }

    /** A pretend person to look for, so the app can be learned alone. Real steps and turns count; [auto] walks by itself for pictures. */
    inner class Practice(val auto: Boolean, private val skip: Int) {
        val world = World(System.nanoTime().let { if (auto) 5L else it }, if (auto) 46.0 else 30.0); var lastDbm = 0.0; var lastFlight = 0.0; private var t = 0.0; private var next = 0.0; private var turned = 0.0; private var px = 0.0; private var py = 0.0
        fun warm() { if (auto) repeat(skip * 5) { step(.2) } }
        fun step(dt: Double) {
            t += dt; world.wait(dt)
            if (auto) { if (t < 9) _heading.value = wrap360(t / 9 * 360) else { val to = finder.estimate()?.bearing ?: 0.0; val off = if (t > 40) 24.0 else 0.0; _heading.value = wrap360(_heading.value + wrap180(to + off - _heading.value) * .2); if (world.metres > 12) walker.push(.24 * sin(_heading.value.rad), .24 * cos(_heading.value.rad), t) } }
            val dx = walker.x - doneX; val dy = walker.y - doneY; world.iMoved(dx, dy); walk()
            if ((t / 12).toInt() % 3 == 1) { if ((t / 12).toInt() != ((t - dt) / 12).toInt()) world.partnerHeading = wrap360(world.partnerHeading + 100 * world.noise()); val q = world.partnerWalks(.6 * dt); finder.moved(0.0, 0.0, 0.0, q[0], q[1], .03); px += q[0]; py += q[1]; partnerX = px; partnerY = py; trail(their, px, py) }
            turned += abs(wrap180(_heading.value - turnFrom)); turnFrom = _heading.value
            if (t >= next) { next = t + .9; val h = _heading.value; lastDbm = world.strength(h); finder.strength(lastDbm, h.takeIf { auto || motion.held }, world.partnerCompass, 0.0, (.1 + moveSince * .3 + turned / 90 * .3).coerceAtMost(.6)); moveSince = 0.0; turned = 0.0; if (t > 6) { lastFlight = max(.3, world.flight()); finder.range(lastFlight, 1.2) } }
        }
    }

    companion object {
        /** Free public relays. Messages are locked before they leave the phone, so a relay sees only scrambled bytes. */
        val SERVERS = listOf("broker.hivemq.com" to 8883, "broker.emqx.io" to 8883)
        fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
