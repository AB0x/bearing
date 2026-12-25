package com.ab0x.bearing.core

import kotlin.math.*

/** What to tell the person to do next. */
object Guide {
    enum class Say { LISTENING, LOST, COMPASS, HERE, TWO_WAYS, SPIN, WALK, AHEAD, SLIGHT_LEFT, SLIGHT_RIGHT, LEFT, RIGHT, BEHIND }
    /** [silent] is seconds since anything was heard, null if never. [turned] is how much of a circle was swept lately, [walked] metres lately. */
    fun next(e: Estimate?, heading: Double, silent: Double?, turned: Double, compassGood: Boolean): Say {
        if (silent == null || e == null) return Say.LISTENING
        if (silent > 25) return Say.LOST
        if (e.metres < 3 && e.far < 6) return Say.HERE
        if (!compassGood) return Say.COMPASS
        if (e.halfWidth > 55 && turned < 300) return Say.SPIN
        if (e.other != null) return Say.TWO_WAYS
        if (e.halfWidth > 70) return Say.WALK
        val t = wrap180(e.bearing - heading); val a = abs(t)
        return when { a < 20 -> Say.AHEAD; a < 60 -> if (t < 0) Say.SLIGHT_LEFT else Say.SLIGHT_RIGHT; a < 135 -> if (t < 0) Say.LEFT else Say.RIGHT; else -> Say.BEHIND }
    }
}

/** Remembers which directions the phone has faced recently, to know whether a full turn has been made. */
class Sweep(private val memory: Double = 40.0) {
    private val seen = DoubleArray(36) { -1e9 }
    fun face(t: Double, heading: Double) { seen[(wrap360(heading) / 10).toInt().coerceIn(0, 35)] = t }
    fun degrees(t: Double) = seen.count { t - it < memory } * 10.0
}

/** Positions sent as plain text, for when a text message gets through but the internet does not. */
object TextFix {
    fun write(p: Place, clock: String) = "Bearing position %.6f,%.6f ±%.0f m at %s https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, p.lat, p.lon, p.accuracy, clock, p.lat, p.lon)
    fun read(s: String): Place? {
        val m = Regex("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})").find(s) ?: return null
        val la = m.groupValues[1].toDouble(); val lo = m.groupValues[2].toDouble(); if (abs(la) > 90 || abs(lo) > 180) return null
        return Place(la, lo, Regex("±\\s*(\\d+)").find(s)?.groupValues?.get(1)?.toDouble()?.coerceAtLeast(3.0) ?: 30.0, null, 0.0)
    }
}
