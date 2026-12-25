package com.ab0x.bearing.core

import kotlin.math.*

/** A pretend crowd: two people, and radio that behaves as badly as it does in real life. Used by practice mode and the tests. */
class World(seed: Long, startMetres: Double = 35.0, startBearing: Double? = null) {
    private val d = Dice(seed)
    var px: Double; var py: Double; var partnerHeading = d.between(0.0, 360.0)
    val exponent = d.between(2.1, 3.0); val reference = -56 + 3 * d.gauss(); val body = d.between(6.0, 14.0); val twist = 6 * d.gauss(); val stride = 1 + .06 * d.gauss()
    private var shade = 4 * d.gauss(); private val ripple = 1.8; private val phase = d.between(0.0, 6.28)
    init { val b = (startBearing ?: d.between(0.0, 360.0)).rad; px = startMetres * sin(b); py = startMetres * cos(b) }

    val metres get() = hypot(px, py); val bearing get() = bearingOf(px, py)

    /** I really moved by this much; people drift through the line of sight and the shadowing slowly changes. */
    fun iMoved(dx: Double, dy: Double) { px -= dx; py -= dy; fade(hypot(dx, dy)) }
    /** The partner walks; returns what the partner's own step counter says, in the partner's compass frame. */
    fun partnerWalks(m: Double): DoubleArray {
        val dx = m * sin(partnerHeading.rad); val dy = m * cos(partnerHeading.rad); px += dx; py += dy; fade(m)
        val a = (partnerHeading - twist).rad; return doubleArrayOf(m * stride * sin(a), m * stride * cos(a)) }
    val partnerCompass get() = wrap360(partnerHeading - twist)
    private fun fade(m: Double) { val k = exp(-m / 6); shade = k * shade + 4 * sqrt(1 - k * k) * d.gauss() }
    fun wait(sec: Double) { val k = exp(-sec / 8); shade = k * shade + 4 * sqrt(1 - k * k) * d.gauss() }

    /** Average strength over a second of packets. */
    fun strength(myHeading: Double): Double {
        val b = bearing.rad
        // Deliberately not the shape the filter assumes: a narrower shadow, plus ripples from the hand and nearby reflections.
        fun block(cosine: Double) = body * ((1 - cosine) / 2).pow(1.8)
        return reference - 10 * exponent * log10(max(.4, metres)) - block(cos(b - myHeading.rad)) - block(-cos(b - partnerHeading.rad)) + shade +
            ripple * sin(3 * myHeading.rad + phase) + ripple * sin(2 * myHeading.rad - 2 * phase) + 2.2 * d.gauss()
    }
    /** Wi-Fi flight time: about a metre of noise, and now and then a reflection. */
    fun flight() = metres + .8 * d.gauss() + if (d.next() < .15) d.between(1.0, 6.0) else 0.0
    fun noise() = d.gauss()
}
