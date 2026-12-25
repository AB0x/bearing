package com.ab0x.bearing.core

import kotlin.math.*

/** Angles are degrees clockwise from north. Local positions are metres east (x) and north (y). */
fun wrap360(a: Double) = ((a % 360) + 360) % 360
fun wrap180(a: Double) = wrap360(a + 180) - 180
fun bearingOf(x: Double, y: Double) = wrap360(Math.toDegrees(atan2(x, y)))
val Double.rad get() = this * PI / 180

object Geo {
    private const val A = 6378137.0
    private const val E2 = 6.69437999014e-3

    /** Metres east and north from the first place to the second. Good to centimetres over a few kilometres. */
    fun offset(lat0: Double, lon0: Double, lat1: Double, lon1: Double): DoubleArray {
        val m = ((lat0 + lat1) / 2).rad; val s = 1 - E2 * sin(m) * sin(m)
        val east = A / sqrt(s) * cos(m); val north = A * (1 - E2) / (s * sqrt(s))
        return doubleArrayOf(wrap180(lon1 - lon0).rad * east, (lat1 - lat0).rad * north)
    }

    /** Turns an east/north vector from true north to magnetic north, given the local declination (east positive). */
    fun toMagnetic(x: Double, y: Double, declination: Double): DoubleArray {
        val c = cos(declination.rad); val s = sin(declination.rad)
        return doubleArrayOf(x * c - y * s, x * s + y * c)
    }

    /** Height difference in metres from two pressures in hPa, positive when [other] is higher than [mine]. */
    fun climb(mine: Double, other: Double, celsius: Double = 25.0) = 29.27 * (celsius + 273.15) * ln(mine / other)
}

/** Random numbers from a fixed seed, so every simulation and test can be repeated. */
class Dice(seed: Long) {
    private var s = seed * 6364136223846793005L + 1442695040888963407L
    fun next(): Double { s = s xor (s shl 13); s = s xor (s ushr 7); s = s xor (s shl 17); return (s ushr 11) / (1L shl 53).toDouble() }
    fun gauss(): Double { var u = next(); if (u < 1e-300) u = 1e-300; return sqrt(-2 * ln(u)) * cos(2 * PI * next()) }
    fun between(a: Double, b: Double) = a + (b - a) * next()
}
