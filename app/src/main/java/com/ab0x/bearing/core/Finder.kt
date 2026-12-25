package com.ab0x.bearing.core

import kotlin.math.*

/** What the maths currently believes about where the other person is. */
class Estimate(
    /** Most likely bearing from magnetic north, and the half-width that holds about two thirds of the belief. */
    val bearing: Double, val halfWidth: Double,
    val metres: Double, val near: Double, val far: Double,
    /** Belief per 5 degree slice of the horizon, scaled so the strongest is 1. */
    val ring: FloatArray,
    /** A second direction that fits almost as well, or null. */
    val other: Double?,
    val shadow: Double, val exponent: Double, val reference: Double,
)

/**
 * A particle filter over where the partner stands relative to me.
 *
 * Every particle is one complete guess: the partner's position, how fast radio fades here, how much a body blocks it, and how far
 * apart the two compasses are. Each measurement makes some guesses more believable. Walking or turning changes what the guesses
 * predict, so wrong ones die out. That is how plain distances, which have no direction in them, turn into a direction.
 */
class Finder(seed: Long = 7, private val n: Int = 3000) {
    val x = DoubleArray(n); val y = DoubleArray(n); val w = DoubleArray(n) { 1.0 / n }
    private val ref = DoubleArray(n); private val exp = DoubleArray(n); private val body = DoubleArray(n); private val twist = DoubleArray(n)
    private val like = DoubleArray(n); private val d = Dice(seed)
    private var surprises = 0
    var started = false; private set
    /** Signal strength expected at one metre, facing each other. Learned when two people stand together. */
    var refMean = -56.0; var refSd = 5.0

    init { fresh() }
    private fun fresh() { for (i in 0 until n) freshRadio(i); w.fill(1.0 / n) }
    private fun freshRadio(i: Int) { ref[i] = refMean + refSd * d.gauss(); exp[i] = (2.4 + .4 * d.gauss()).coerceIn(1.7, 3.8); body[i] = d.between(3.0, 17.0); twist[i] = 9 * d.gauss() }

    fun reset() { started = false; surprises = 0; fresh() }

    /** Both people are standing at the same spot right now. */
    fun together(sigma: Double = .7) { for (i in 0 until n) { freshRadio(i); x[i] = sigma * d.gauss(); y[i] = sigma * d.gauss() }; w.fill(1.0 / n); started = true; surprises = 0 }

    /** Both step counters moved. Partner steps are in the partner's compass frame; [spreadMe] and [spreadPartner] are one-sigma metres. */
    fun moved(mx: Double, my: Double, spreadMe: Double, px: Double, py: Double, spreadPartner: Double) {
        if (!started) return
        for (i in 0 until n) { val c = cos(twist[i].rad); val s = sin(twist[i].rad); val g = 1 + .07 * d.gauss(); val h = 1 + .07 * d.gauss()
            x[i] += (px * c + py * s) * g - mx * h + spreadPartner * d.gauss() + spreadMe * d.gauss()
            y[i] += (-px * s + py * c) * g - my * h + spreadPartner * d.gauss() + spreadMe * d.gauss() }
    }

    /**
     * Signal strength. A phone held in front of the chest hears about 5 to 20 dB less through its owner's body, so strength
     * depends on which way each person faces as well as on distance. Headings are null when that phone is not being held up.
     * [trust] is lower when nothing has moved since the last reading, because the same reading again is not new evidence.
     */
    fun strength(dbm: Double, myHeading: Double?, partnerHeading: Double?, rise: Double = 0.0, trust: Double = .6) {
        if (!started) { ring { i -> val s = body[i] * .5 * ((if (myHeading == null) 0 else 1) + (if (partnerHeading == null) 0 else 1)); 10.0.pow(((ref[i] - s - dbm + 5 * d.gauss()) / (10 * exp[i])).coerceIn(-.3, 2.6)) }; return }
        update(trust) { i ->
            val r = sqrt(x[i] * x[i] + y[i] * y[i] + rise * rise); val b = atan2(x[i], y[i])
            var e = ref[i] - 10 * exp[i] * log10(max(r, .4))
            e -= if (myHeading == null) body[i] * .4 else body[i] * (1 - cos(b - myHeading.rad)) / 2
            e -= if (partnerHeading == null) body[i] * .4 else body[i] * (1 + cos(b - (partnerHeading + twist[i]).rad)) / 2
            // People in between only ever weaken a signal, so weaker than expected is less surprising than stronger.
            val o = dbm - e; tail(o / if (o > 0) 4.5 else 7.0) }
    }

    /** A measured distance. Reflections only ever make a path longer, so the far side of the error is wider. */
    fun range(m: Double, sigma: Double, rise: Double = 0.0) {
        val flat = sqrt(max(.01, m * m - rise * rise))
        if (!started) { ring { max(.2, flat + sigma * d.gauss()) }; return }
        val fit = update(1.0) { i -> val r = sqrt(x[i] * x[i] + y[i] * y[i] + rise * rise); val o = m - r; tail(o / if (o > 0) sigma * 2.2 else sigma) }
        surprised(fit, .012) { i -> val b = if (d.next() < .5) atan2(x[i], y[i]) else 2 * PI * d.next(); val r = max(.2, flat + sigma * d.gauss()); x[i] = r * sin(b); y[i] = r * cos(b) }
    }

    /** A measured direction from magnetic north. */
    fun direction(deg: Double, sigma: Double) { if (started) update(1.0) { i -> tail(wrap180(Math.toDegrees(atan2(x[i], y[i])) - deg) / sigma) } }

    /** A measured east/north offset, from satellites. */
    fun offset(ex: Double, ny: Double, sigma: Double) {
        fun put(i: Int) { x[i] = ex + sigma * d.gauss(); y[i] = ny + sigma * d.gauss() }
        if (!started) { for (i in 0 until n) put(i); w.fill(1.0 / n); started = true; return }
        val fit = update(1.0) { i -> tail(hypot(x[i] - ex, y[i] - ny) / sigma) }
        surprised(fit, .012, ::put)
    }

    private inline fun ring(dist: (Int) -> Double) { for (i in 0 until n) { val b = 2 * PI * (i + d.next()) / n; val r = dist(i); x[i] = r * sin(b); y[i] = r * cos(b) }; w.fill(1.0 / n); started = true }
    /** Student-t with 4 degrees of freedom: near a bell curve in the middle, forgiving of outliers. */
    private fun tail(z: Double): Double { val t = 1 + z * z / 4; return 1 / (t * t * sqrt(t)) }

    private inline fun update(power: Double, f: (Int) -> Double): Double {
        var sum = 0.0; var fit = 0.0
        for (i in 0 until n) { val l = f(i); fit += w[i] * l; like[i] = if (power == 1.0) l else l.pow(power); w[i] *= like[i]; sum += w[i] }
        if (sum < 1e-300 || sum.isNaN()) { w.fill(1.0 / n); return 0.0 }
        var sq = 0.0; for (i in 0 until n) { w[i] /= sum; sq += w[i] * w[i] }
        if (1 / sq < n * .5) resample()
        return fit
    }

    /** When good measurements keep disagreeing with every guess, part of the cloud starts again from the measurement. */
    private inline fun surprised(fit: Double, limit: Double, put: (Int) -> Unit) {
        surprises = if (fit < limit) surprises + 1 else 0
        if (surprises >= 3) { for (i in 0 until n) if (d.next() < .4) put(i); w.fill(1.0 / n); surprises = 0 }
    }

    private fun resample() {
        val o = arrayOf(x.copyOf(), y.copyOf(), ref.copyOf(), exp.copyOf(), body.copyOf(), twist.copyOf()); var c = w[0]; var j = 0; val u0 = d.next() / n
        for (i in 0 until n) { val u = u0 + i.toDouble() / n; while (u > c && j < n - 1) { j++; c += w[j] }
            val r = .12 + .015 * hypot(o[0][j], o[1][j])
            x[i] = o[0][j] + r * d.gauss(); y[i] = o[1][j] + r * d.gauss(); ref[i] = o[2][j] + .2 * d.gauss(); exp[i] = (o[3][j] + .02 * d.gauss()).coerceIn(1.6, 4.0)
            body[i] = (o[4][j] + .3 * d.gauss()).coerceIn(1.0, 22.0); twist[i] = o[5][j] + .4 * d.gauss() }
        w.fill(1.0 / n)
    }

    fun estimate(): Estimate? {
        if (!started) return null
        val k = 72; val h = DoubleArray(k); var es = 0.0; var ee = 0.0; var er = 0.0
        for (i in 0 until n) { h[((bearingOf(x[i], y[i]) / 360 * k).toInt()).coerceIn(0, k - 1)] += w[i]; es += w[i] * body[i]; ee += w[i] * exp[i]; er += w[i] * ref[i] }
        val g = DoubleArray(k) { b -> var s = 0.0; for (j in -2..2) s += h[(b + j + k) % k] * WIN[j + 2]; s }
        var top = 0; for (b in 0 until k) if (g[b] > g[top]) top = b
        // Average the belief within 40 degrees of the peak for a bearing finer than one slice.
        val centre = (top + .5) * 5; var sx = 0.0; var sy = 0.0
        for (i in 0 until n) { val b = bearingOf(x[i], y[i]); if (abs(wrap180(b - centre)) < 40) { sx += w[i] * sin(b.rad); sy += w[i] * cos(b.rad) } }
        val best = bearingOf(sx, sy)
        val sorted = g.sortedDescending(); var acc = 0.0; var bins = 0.0; for (v in sorted) { if (acc + v >= .68) { bins += (.68 - acc) / v; break }; acc += v; bins++ }
        var rival: Double? = null; var rv = 0.0
        for (b in 0 until k) { val off = abs(wrap180((b + .5) * 5 - centre)); if (off < 50 || g[b] < .4 * g[top] || g[b] <= rv) continue
            // A real second peak has a valley between it and the first.
            val dir = if (wrap180((b + .5) * 5 - centre) > 0) 1 else -1; var low = 1.0; var q = top; while (q != b) { low = min(low, g[q]); q = (q + dir + k) % k }
            if (low < .5 * g[b]) { rv = g[b]; rival = (b + .5) * 5 } }
        val order = (0 until n).map { hypot(x[it], y[it]) to w[it] }.sortedBy { it.first }
        fun at(p: Double): Double { var s = 0.0; for ((r, v) in order) { s += v; if (s >= p) return r }; return order.last().first }
        val m = g[top].coerceAtLeast(1e-9)
        return Estimate(best, max(2.0, bins * 2.5), at(.5), at(.16), at(.84), FloatArray(k) { (g[it] / m).toFloat() }, rival, es, ee, er)
    }

    private companion object { val WIN = doubleArrayOf(.1, .23, .34, .23, .1) }
}
