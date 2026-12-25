package com.ab0x.bearing

import com.ab0x.bearing.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class CoreTest {
    private fun median(n: Int, f: (Long) -> Double) = (1L..n).map(f).sorted()[n / 2]
    private fun miss(f: Finder, w: World) = abs(wrap180(f.estimate()!!.bearing - w.bearing))
    private fun spin(f: Finder, w: World) { for (t in 0 until 14) { val h = 360.0 * t / 14; w.wait(1.0); f.strength(w.strength(h), h, w.partnerCompass) } }
    private fun walk(f: Finder, w: World, dir: Double, steps: Int, timing: Boolean = false, partner: Boolean = false, radio: Boolean = true) {
        for (k in 1..steps) { val dx = .7 * sin(dir.rad); val dy = .7 * cos(dir.rad); w.iMoved(dx, dy); val p = if (partner) w.partnerWalks(.6) else doubleArrayOf(0.0, 0.0); val s = 1 + .05 * w.noise()
            f.moved(dx * s, dy * s, .08, p[0], p[1], if (partner) .08 else 0.0)
            if (k % 2 == 0) { if (radio) f.strength(w.strength(dir), dir, w.partnerCompass); if (timing) f.range(max(.1, w.flight()), 1.2) } }
    }

    @Test fun oneTurnOnTheSpotGivesADirection() { val m = median(80) { val w = World(it); val f = Finder(it); spin(f, w); miss(f, w) }; assertTrue("median error $m", m < 30) }
    @Test fun walkingACornerWithTimingIsPrecise() { val m = median(80) { val w = World(it); val f = Finder(it); walk(f, w, 0.0, 12, true); walk(f, w, 90.0, 12, true); miss(f, w) }; assertTrue("median error $m", m < 12) }
    @Test fun aStraightWalkAdmitsTwoAnswers() { var two = 0; for (s in 1L..40) { val w = World(s, 30.0, 90.0); val f = Finder(s); walk(f, w, 0.0, 14, true, radio = false); if (f.estimate()!!.other != null) two++ }; assertTrue("only $two of 40", two > 25) }
    @Test fun startingTogetherNeedsNoRadio() { val m = median(60) { val w = World(it, .3); val f = Finder(it); f.together(); walk(f, w, 0.0, 60, partner = true, radio = false); walk(f, w, 90.0, 40, partner = true, radio = false); miss(f, w) }; assertTrue("median error $m", m < 10) }
    @Test fun recoversFromABadStart() { val f = Finder(3); repeat(10) { f.offset(200.0, 0.0, 5.0) }; repeat(12) { f.offset(-80.0, 30.0, 5.0) }; val e = f.estimate()!!; assertEquals(bearingOf(-80.0, 30.0), e.bearing, 6.0) }
    @Test fun strengthAloneLeadsPeopleTogether() { var ok = 0; for (s in 1L..60) { val w = World(s, 40.0); val f = Finder(s); spin(f, w); var k = 0; while (k < 40 && w.metres > 4) { walk(f, w, f.estimate()!!.bearing, 5); k++; if (k % 8 == 0) spin(f, w) }; if (w.metres <= 4) ok++ }; assertTrue("$ok of 60", ok >= 48) }

    @Test fun codesSurviveHandwriting() { val c = Code.make(); assertEquals(c, Code.clean(Code.show(c).lowercase())); assertEquals(c, Code.find("Find me with Bearing. Add someone, then enter this code:\n${Code.show(c)}")); assertEquals(c, Code.find("bearing:$c")); assertNull(Code.clean("ABC")) }
    @Test fun onlyThePartnerCanRead() {
        val k = Vault.master("7M2QX9TARB"); val a = Vault.of(k, true); val b = Vault.of(k, false); val x = Vault.of(Vault.master("7M2QX9TARC"), false); val m = "hello".toByteArray()
        assertArrayEquals(m, b.open(a.seal(m, true), true)); assertArrayEquals(m, a.open(b.seal(m, false), false)); assertNull(a.open(a.seal(m, true), true)); assertNull(x.open(a.seal(m, true), true))
        val s = a.seal(m, false); s[s.size - 1] = (s.last() + 1).toByte(); assertNull(b.open(s, false)); assertEquals(a.topic, b.topic)
    }
    private val note = Note(65530, 3, true, false, true, Word.WAITING, true, 2, -1234.25, 77.5, 99.75, 271.0, 1002.53, .713546, .675299, 6.0, -71.0, "خالد محمد", 9, 43111.4375, byteArrayOf(1, 2, 9, 11), Place(24.713546, 46.675299, 6.0, 612.0, 2.0), Sky(604799000, (1..13).map { Sat(it, 2.2e7 + it * 1234.567, -512.3) }), true)
    @Test fun packetsFitAndReturn() {
        assertEquals(20, note.small().size); assertEquals(20, note.extra().size); assertEquals(27, Vault.of(ByteArray(32), true).seal(note.small(), true).size); assertTrue(note.full().size < 230)
        val r = Note.read(note.full())!!; assertEquals(note.x, r.x, .01); assertEquals(note.drift, r.drift, .01); assertEquals(note.heading, r.heading, 1.0); assertEquals(note.pressure!!, r.pressure!!, .01); assertEquals(note.name, r.name); assertEquals(24.713546, r.place!!.lat, 2e-7); assertEquals(13, r.sky!!.sats.size); assertEquals(note.sky!!.sats[12].range, r.sky!!.sats[12].range, .01); assertEquals(Word.WAITING, r.word); assertTrue(r.loud && r.ring && r.held && !r.walking); assertEquals(43111.4375, r.gap, .05); assertEquals(2, r.together)
        val s = Note.read(note.small())!!; assertEquals(.713546, s.latPart!!, 1e-6); assertEquals(-71.0, s.heard!!, .1); assertNull(Note.read(ByteArray(3)))
    }
    @Test fun degreesAreRestored() { assertEquals(24.999, Note.unfold(.999, 25.001), 1e-9); assertEquals(25.002, Note.unfold(.002, 24.9995), 1e-9); assertEquals(-33.4, Note.unfold(Note.fraction(-33.4), -33.41), 1e-9); assertTrue(Note.newer(2, 65535)); assertFalse(Note.newer(65535, 2)) }
    @Test fun satellitesGiveTheOffset() {
        val errors = (1L..150).map { seed -> val d = Dice(seed); val b = doubleArrayOf(d.between(-150.0, 150.0), d.between(-150.0, 150.0), d.between(-5.0, 5.0)); val clock = d.between(-3e5, 3e5); val dt = d.between(-1.0, 1.0); val family = d.between(-20.0, 20.0); val a = ArrayList<Sat>(); val o = ArrayList<Sat>()
            for (k in 0 until 14) { val az = d.between(0.0, 360.0); val el = Math.toDegrees(asin(d.between(.1, 1.0))); val c = cos(el.rad); val s = doubleArrayOf(2.2e7 * c * sin(az.rad), 2.2e7 * c * cos(az.rad), 2.2e7 * sin(el.rad)); val v = doubleArrayOf(d.between(-2500.0, 2500.0), d.between(-2500.0, 2500.0), d.between(-600.0, 600.0))
                fun far(t: Double, p: DoubleArray) = sqrt((0..2).sumOf { (s[it] + v[it] * t - p[it]).pow(2) })
                val z = DoubleArray(3); val rate = far(.5, z) - far(-.5, z); val shared = d.between(-30.0, 30.0); val id = (if (k < 8) 0 else 64) + k + 1
                a += Sat(id, far(0.0, z) + shared + 2 * d.gauss() + 7e7, rate, round(az), round(el), d.between(25.0, 45.0)); o += Sat(id, far(dt, b) + shared + clock + (if (k < 8) 0.0 else family) + 2 * d.gauss() + (if (d.next() < .1) 20.0 else 0.0) + 7e7, rate) }
            Satellites.offset(Sky(300_000_000, a), Sky(300_000_000 + (dt * 1000).toLong(), o))?.let { hypot(it.east - b[0], it.north - b[1]) } ?: 999.0 }.sorted()
        assertTrue("median ${errors[75]}", errors[75] < 8)
    }
    @Test fun stepsAreCounted() { val w = Walker(); val d = Dice(3); var t = 0.0; while (t < 30) { w.feed(t, 2.6 * sin(2 * PI * 1.8 * t) + 1.3 * sin(4 * PI * 1.8 * t + .6) + .4 * d.gauss(), 90.0, true); t += .02 }; assertEquals(54.0, w.steps.toDouble(), 3.0); assertTrue(w.x in 25.0..45.0); val n = w.steps; while (t < 60) { w.feed(t, .35 * d.gauss() + .5 * sin(t * 1.3), 90.0, true); t += .02 }; assertTrue(w.steps - n < 2) }
    @Test fun headingAtAnyTilt() { for (deg in 0..80 step 20) { val p = deg.toDouble().rad; val a = 60.0.rad
        // Facing 60 degrees, tilted up by [deg]: columns are the phone's right, top and screen directions in the world.
        val right = doubleArrayOf(cos(a), -sin(a), 0.0); val top = doubleArrayOf(sin(a) * cos(p), cos(a) * cos(p), sin(p)); val out = doubleArrayOf(-sin(a) * sin(p), -cos(a) * sin(p), cos(p))
        val q = Pose.from(FloatArray(9) { val r = it / 3; when (it % 3) { 0 -> right[r]; 1 -> top[r]; else -> out[r] }.toFloat() }); assertEquals(60.0, q.heading, .1); assertEquals(deg.toDouble(), q.pitch, .1); assertTrue(q.held) } }
    @Test fun chirpsMeasureMetres() {
        val fs = 48000; val a = SoundRanger(fs, true, true); val b = SoundRanger(fs, false, true); val n = fs * 8; val d = Dice(5); val x = FloatArray(n) { (.02 * d.gauss()).toFloat() }; val y = FloatArray(n) { (.02 * d.gauss()).toFloat() }; val fly = 7.3 / 343 * fs
        fun add(m: FloatArray, w: FloatArray, at: Double, g: Float) { val i = at.toInt(); val f = (at - i).toFloat(); for (k in 1 until w.size) if (i + k < n) m[i + k] += g * (w[k] * (1 - f) + w[k - 1] * f) }
        var i = 0; while (i + 4096 <= n) { val e = i + 4096.0; if (a.feed(x.copyOfRange(i, i + 4096), null) == SoundRanger.Act.PLAY_UP) { add(x, a.up.wave, e + 2000, .5f); add(y, a.up.wave, e + 2000 + fly, .06f) }; if (b.feed(y.copyOfRange(i, i + 4096), null) == SoundRanger.Act.PLAY_DOWN) { add(y, b.down.wave, e + 3100, .5f); add(x, b.down.wave, e + 3100 + fly, .06f) }; i += 4096 }
        assertTrue(a.seq > 0); assertEquals(7.3, SoundRanger.metres(a.gap, b.gap, fs), .05)
    }
    @Test fun positionsTravelAsText() { val p = TextFix.read(TextFix.write(Place(24.713546, -46.675299, 8.0, null, 0.0), "14:32"))!!; assertEquals(24.713546, p.lat, 1e-6); assertEquals(-46.675299, p.lon, 1e-6); assertEquals(8.0, p.accuracy, .1); assertNull(TextFix.read("see you at 14:32")) }
    @Test fun northsAreNotMixedUp() { val g = Geo.toMagnetic(0.0, 1.0, 5.0); assertEquals(355.0, bearingOf(g[0], g[1]), .01); val o = Geo.offset(24.7, 46.7, 24.701, 46.7); assertEquals(110.8, o[1], .3) }
}
