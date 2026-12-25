package com.ab0x.bearing.core

import kotlin.math.*

/** Writes and reads numbers a few bits at a time, because the smallest Bluetooth announcement has room for only 20 bytes. */
class Bits(var data: ByteArray = ByteArray(256)) {
    private var at = 0
    val bytes get() = (at + 7) / 8
    fun put(v: Long, n: Int) { for (i in n - 1 downTo 0) { if ((v shr i) and 1L == 1L) data[at shr 3] = (data[at shr 3].toInt() or (0x80 shr (at and 7))).toByte(); at++ } }
    fun put(v: Int, n: Int) = put(v.toLong(), n)
    fun put(v: Boolean) = put(if (v) 1L else 0L, 1)
    fun get(n: Int): Long { var v = 0L; repeat(n) { v = (v shl 1) or ((data[at shr 3].toInt() shr (7 - (at and 7))) and 1).toLong(); at++ }; return v }
    fun int(n: Int) = get(n).toInt()
    fun signed(n: Int): Int { val v = get(n); return (if (v shr (n - 1) == 1L) v - (1L shl n) else v).toInt() }
    fun flag() = get(1) == 1L
    fun done(size: Int = bytes) = data.copyOf(size)
}

enum class Word { NONE, COMING, WAITING }

/** One satellite as one phone hears it. [range] is raw distance in metres including the phone's clock error; [rate] is how fast it changes. */
class Sat(val id: Int, val range: Double, val rate: Double, val azimuth: Double = Double.NaN, val elevation: Double = Double.NaN, val strength: Double = 35.0)
/** All satellites at one instant, [weekMs] being milliseconds into the satellite week. */
class Sky(val weekMs: Long, val sats: List<Sat>)
class Place(val lat: Double, val lon: Double, val accuracy: Double, val altitude: Double?, val ageSec: Double)

/** Everything one phone tells the other. The core fits any Bluetooth radio; the rest is added when the link has room. */
class Note(
    val tick: Int, val session: Int, val held: Boolean, val walking: Boolean, val ring: Boolean, val word: Word, val sound: Boolean, val together: Int,
    val x: Double, val y: Double, val drift: Double, val heading: Double, val pressure: Double?,
    /** Only the fraction of a degree: the receiver knows which degree, because it is standing in the same crowd. */
    val latPart: Double? = null, val lonPart: Double? = null, val accuracy: Double = 0.0, val heard: Double? = null,
    val name: String? = null, val gapSeq: Int? = null, val gap: Double = 0.0, val uwb: ByteArray? = null, val place: Place? = null, val sky: Sky? = null,
    /** I would rather use chirps people can hear than silent ones. */
    val loud: Boolean = false,
) {
    fun small() = Bits().apply { put(1, 3); core(this) }.done(SMALL)
    /** Second small packet, sent in turn with the first: chirp timing, ultra-wideband address and a short name. */
    fun extra() = Bits().apply { put(2, 3); put(tick, 16); tail(this, 8) }.done(SMALL)
    fun full(satellites: Boolean = true) = Bits().apply {
        put(3, 3); core(this); tail(this, 24)
        put(place != null); place?.let { put(((it.lat + 90) * 1e7).roundToLong(), 31); put(((it.lon + 180) * 1e7).roundToLong(), 32); put((it.accuracy * 4).roundToInt().coerceIn(1, 65535), 16); put(((it.altitude ?: -999.0) + 1000).roundToInt().coerceIn(1, 16383), 14); put(it.ageSec.roundToInt().coerceIn(0, 1023), 10) }
        val s = sky?.takeIf { satellites }; put(s != null); s?.let { val l = it.sats.sortedByDescending { q -> q.strength }.take(15); put(it.weekMs, 30); put(l.size, 4); for (q in l) { put(q.id, 8); put((q.range * 100).roundToLong() and 0xFFFFFFFFL, 32); put((q.rate * 10).roundToInt().coerceIn(-32767, 32767), 16) } }
    }.let { it.done(it.bytes) }

    private fun core(b: Bits) = with(b) {
        put(tick, 16); put(session, 2); put(held); put(walking); put(ring); put(word.ordinal, 2); put(sound); put(loud); put(together, 2)
        put((x * 4).roundToInt(), 16); put((y * 4).roundToInt(), 16); put((drift * 4).roundToInt(), 14); put((wrap360(heading) / 360 * 256).roundToInt(), 8)
        put(if (pressure == null) 0 else ((pressure - 300) * 70).roundToInt().coerceIn(1, 65535), 16)
        val fix = latPart != null && lonPart != null
        put(if (fix) (latPart!! * FINE).roundToInt() else 0, 22); put(if (fix) (lonPart!! * FINE).roundToInt() else 0, 22)
        put(if (fix) 1 + (ln(accuracy.coerceIn(1.0, 400.0)) / ln(400.0) * 14).roundToInt() else 0, 4)
        put(heard?.let { (-it).roundToInt().coerceIn(1, 127) } ?: 0, 7)
    }
    private fun tail(b: Bits, letters: Int) = with(b) {
        put(gapSeq != null); put(gapSeq ?: 0, 8); put((gap * 16).roundToInt().coerceIn(0, 0xFFFFFF), 24)
        val u = uwb?.takeIf { it.size == 4 }; put(u != null); for (i in 0..3) put((u?.get(i)?.toInt() ?: 0) and 255, 8)
        val n = cut(name ?: "", letters); put(n.size, 5); n.forEach { put(it.toInt() and 255, 8) }
    }

    companion object {
        const val SMALL = 20; private const val FINE = 4194304.0
        /** Shortens to a byte limit without splitting a letter. */
        fun cut(s: String, max: Int): ByteArray { var t = s; while (t.toByteArray().size > max) t = t.dropLast(1); return t.toByteArray() }
        fun read(data: ByteArray): Note? = runCatching {
            val b = Bits(data)
            when (b.int(3)) {
                1 -> core(b) { null }
                2 -> { val t = b.int(16); val z = tail(b); Note(t, -1, false, false, false, Word.NONE, false, 0, 0.0, 0.0, 0.0, 0.0, null, name = z.name, gapSeq = z.seq, gap = z.gap, uwb = z.uwb) }
                3 -> core(b) { val z = tail(b)
                    z.place = if (b.flag()) { val la = b.get(31) / 1e7 - 90; val lo = b.get(32) / 1e7 - 180; val a = b.int(16) / 4.0; val h = b.int(14) - 1000.0; Place(la, lo, a, h.takeIf { it > -999 }, b.int(10).toDouble()) } else null
                    z.sky = if (b.flag()) { val t = b.get(30); Sky(t, List(b.int(4)) { Sat(b.int(8), b.get(32) / 100.0, b.signed(16) / 10.0) }) } else null; z }
                else -> null
            }
        }.getOrNull()

        private class Tail(val seq: Int?, val gap: Double, val uwb: ByteArray?, val name: String?) { var place: Place? = null; var sky: Sky? = null }
        private fun tail(b: Bits): Tail { val has = b.flag(); val s = b.int(8); val g = b.int(24) / 16.0; val hu = b.flag(); val u = ByteArray(4) { b.int(8).toByte() }; val n = ByteArray(b.int(5)) { b.int(8).toByte() }; return Tail(s.takeIf { has }, g, u.takeIf { hu }, String(n).ifEmpty { null }) }
        private fun core(b: Bits, more: () -> Tail?): Note {
            val tick = b.int(16); val ses = b.int(2); val held = b.flag(); val walk = b.flag(); val ring = b.flag(); val word = Word.entries[b.int(2)]; val snd = b.flag(); val loud = b.flag(); val tog = b.int(2)
            val x = b.signed(16) / 4.0; val y = b.signed(16) / 4.0; val dr = b.int(14) / 4.0; val h = b.int(8) * 360.0 / 256; val p = b.int(16); val la = b.int(22) / FINE; val lo = b.int(22) / FINE; val ac = b.int(4); val hr = b.int(7); val z = more()
            return Note(tick, ses, held, walk, ring, word, snd, tog, x, y, dr, h, if (p == 0) null else p / 70.0 + 300, if (ac == 0) null else la, if (ac == 0) null else lo, if (ac == 0) 0.0 else exp((ac - 1) / 14.0 * ln(400.0)), if (hr == 0) null else -hr.toDouble(), z?.name, z?.seq, z?.gap ?: 0.0, z?.uwb, z?.place, z?.sky, loud)
        }
        /** Puts back the whole degrees that were left out, choosing the copy nearest to me. */
        fun unfold(part: Double, near: Double) = part + round(near - part)
        fun fraction(v: Double) = v - floor(v)
        /** Difference between two counters that wrap round. */
        fun wrapDiff(new: Double, old: Double, span: Double): Double { val d = (new - old) % span; return if (d > span / 2) d - span else if (d < -span / 2) d + span else d }
        fun newer(a: Int, b: Int) = ((a - b) and 0xFFFF).let { it in 1..0x7FFF }
    }
}
