package com.ab0x.bearing.core

import kotlin.math.*

/** Which way the phone points and how it is being held, from its rotation matrix (device to world: x east, y magnetic north, z up). */
class Pose(val heading: Double, val pitch: Double, val held: Boolean) {
    companion object {
        fun from(r: FloatArray): Pose {
            // Flat, the top edge points forward. Upright, the back camera does. Adding both works at every tilt between.
            val east = (r[1] - r[2]).toDouble(); val north = (r[4] - r[5]).toDouble(); val up = r[7].toDouble().coerceIn(-1.0, 1.0); val face = r[8].toDouble()
            return Pose(bearingOf(east, north), Math.toDegrees(asin(up)), face > -.2 && up > -.5 && abs(r[6]) < .7)
        }
    }
}

/**
 * Counts steps from the up-and-down push of walking and adds them into a path.
 * Feed vertical acceleration without gravity, in m/s2. Stride length follows how hard each step bounces (Weinberg's rule).
 */
class Walker {
    var x = 0.0; private set
    var y = 0.0; private set
    var steps = 0; private set
    /** Metres the path may be wrong by, growing for ever. Slow when the phone is held forward, fast when it is in a pocket. */
    var drift = 0.0; private set
    var lastStep = -1e9; private set
    private var smooth = 0.0; private var high = 0.0; private var low = 0.0; private var peakAt = -1.0; private var armed = false; private var last = -1.0

    /** Returns true when this sample completed a step. */
    fun feed(t: Double, up: Double, heading: Double, held: Boolean): Boolean {
        val dt = if (last < 0) .02 else (t - last).coerceIn(.001, .2); last = t
        smooth += (up - smooth) * (1 - exp(-dt * 2 * PI * 3.2))
        if (smooth > high) { high = smooth; peakAt = t }
        if (smooth < low) low = smooth
        if (!armed && smooth > 1.0) { armed = true; low = 0.0 }
        if (armed && smooth < -.6) {
            armed = false; val gap = t - lastStep; val swing = high - min(low, smooth); high = 0.0
            if (gap < .28 || swing < 1.9) return false
            lastStep = t; steps++; val len = (.43 * swing.pow(.25)).coerceIn(.45, .95)
            x += len * sin(heading.rad); y += len * cos(heading.rad); drift += if (held) len * .12 else len * .8
            return true
        }
        if (t - peakAt > 1.2) high = 0.0
        return false
    }
    fun walking(t: Double) = t - lastStep < 1.6
    /** For practice mode, where walking is pretended. */
    fun push(dx: Double, dy: Double, t: Double) { x += dx; y += dy; drift += hypot(dx, dy) * .12; steps++; lastStep = t }
}
