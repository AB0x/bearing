package com.ab0x.bearing.core

import kotlin.math.*

/**
 * The offset between two phones straight from raw satellite distances, with no internet and no map position needed.
 * Both phones suffer nearly the same orbit, clock and atmosphere errors, so subtracting one phone's distances from the other's
 * removes them. What is left depends only on the gap between the phones and one clock difference per satellite family.
 */
object Satellites {
    private const val SPAN = 42949672.96
    class Result(val east: Double, val north: Double, val sigma: Double, val used: Int)

    /** [mine] must carry the direction of each satellite. [rise] is the height difference if a barometer knows it. */
    fun offset(mine: Sky, theirs: Sky, rise: Double = 0.0, riseSigma: Double = 8.0): Result? {
        var dt = (theirs.weekMs - mine.weekMs) / 1000.0; if (dt > 302400) dt -= 604800; if (dt < -302400) dt += 604800; if (abs(dt) > 5) return null
        class Row(val g: Int, val e: DoubleArray, val v: Double, var w: Double)
        val other = theirs.sats.associateBy { it.id }
        val raw = mine.sats.mapNotNull { a -> val b = other[a.id] ?: return@mapNotNull null; if (a.elevation.isNaN() || a.elevation < 12) return@mapNotNull null
            // Move my reading to their instant, using the average of both phones' rates.
            val v = Note.wrapDiff(b.range, (a.range + (a.rate + b.rate) / 2 * dt) % SPAN, SPAN); val c = cos(a.elevation.rad)
            Row(a.id shr 6, doubleArrayOf(c * sin(a.azimuth.rad), c * cos(a.azimuth.rad), sin(a.elevation.rad)), v, sin(a.elevation.rad).pow(2) * min(1.0, 10.0.pow((a.strength - 38) / 20))) }
        val rows = raw.groupBy { it.g }.filter { it.value.size >= 2 }.values.flatten(); val fam = rows.map { it.g }.distinct()
        // Unknowns: east, north, up, then one clock per family. Too few satellites leaves nothing to check the answer with.
        val k = 3 + fam.size; if (rows.size < k + 1) return null
        // Take out a rough clock first so the numbers stay small.
        val mid = fam.associateWith { f -> rows.filter { it.g == f }.map { it.v }.sorted().let { it[it.size / 2] } }
        val base = rows.map { it.w }; var s = DoubleArray(k); var inv: Array<DoubleArray>? = null
        fun line(r: Row) = DoubleArray(k) { if (it < 3) -r.e[it] else if (fam[it - 3] == r.g) 1.0 else 0.0 }
        fun miss(r: Row) = r.v - mid[r.g]!! - line(r).let { l -> var q = 0.0; for (i in 0 until k) q += l[i] * s[i]; q }
        repeat(8) { val a = Array(k) { DoubleArray(k) }; val b = DoubleArray(k)
            for (r in rows) { val l = line(r); val v = r.v - mid[r.g]!!; for (i in 0 until k) { b[i] += r.w * l[i] * v; for (j in 0 until k) a[i][j] += r.w * l[i] * l[j] } }
            val hw = 16 / (riseSigma * riseSigma); a[2][2] += hw; b[2] += hw * rise
            inv = invert(a) ?: return null; s = DoubleArray(k) { i -> var q = 0.0; for (j in 0 until k) q += inv!![i][j] * b[j]; q }
            val m = rows.map { abs(miss(it)) }.sorted()[rows.size / 2].coerceAtLeast(1.5)
            rows.forEachIndexed { i, r -> val z = abs(miss(r)) / (2 * m); r.w = base[i] * if (z > 1) 1 / (z * z) else 1.0 } }
        val good = rows.withIndex().filter { (i, r) -> r.w > base[i] * .3 }.map { it.value }; if (good.size < k + 1) return null
        val rms = sqrt(good.sumOf { miss(it).pow(2) } / (good.size - k + 1)); val q = inv!!
        val sigma = max(1.5, rms) * sqrt((q[0][0] + q[1][1]) / 2) * sqrt(good.sumOf { it.w } / good.size).coerceAtLeast(.3) * 1.4
        if (rms > 25 || hypot(s[0], s[1]) > 20_000) return null
        return Result(s[0], s[1], max(2.5, sigma), good.size)
    }

    private fun invert(m: Array<DoubleArray>): Array<DoubleArray>? {
        val n = m.size; val a = Array(n) { i -> DoubleArray(2 * n) { j -> if (j < n) m[i][j] else if (j - n == i) 1.0 else 0.0 } }
        for (c in 0 until n) { var p = c; for (r in c until n) if (abs(a[r][c]) > abs(a[p][c])) p = r; if (abs(a[p][c]) < 1e-9) return null; val t = a[c]; a[c] = a[p]; a[p] = t
            val d = a[c][c]; for (j in 0 until 2 * n) a[c][j] /= d; for (r in 0 until n) if (r != c) { val f = a[r][c]; if (f != 0.0) for (j in 0 until 2 * n) a[r][j] -= f * a[c][j] } }
        return Array(n) { i -> a[i].copyOfRange(n, 2 * n) }
    }
}
