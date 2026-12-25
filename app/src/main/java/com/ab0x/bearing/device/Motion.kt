package com.ab0x.bearing.device

import android.content.Context
import android.hardware.*
import android.os.Handler
import android.os.PowerManager
import com.ab0x.bearing.core.*
import kotlin.math.sqrt

/** Heading, steps and air pressure from the phone's own sensors. Everything arrives on the engine's thread. */
class Motion(c: Context, private val h: Handler, private val onPose: (Pose) -> Unit) : SensorEventListener {
    private val m = c.getSystemService(SensorManager::class.java); private val power = c.getSystemService(PowerManager::class.java)
    val walker = Walker(); val sweep = Sweep()
    @Volatile var pose = Pose(0.0, 0.0, true); private set
    /** Smoothed air pressure in hPa, or null when the phone has no barometer. */
    @Volatile var pressure: Double? = null; private set
    @Volatile var field = Double.NaN; private set
    @Volatile var compass = SensorManager.SENSOR_STATUS_ACCURACY_HIGH; private set
    private val r = FloatArray(9).also { it[0] = 1f; it[4] = 1f; it[8] = 1f }; private var covered = false
    val hasCompass = m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
    val held get() = pose.held && !covered && power.isInteractive

    fun start() {
        fun on(type: Int, us: Int) { m.getDefaultSensor(type)?.let { m.registerListener(this, it, us, h) } }
        on(Sensor.TYPE_ROTATION_VECTOR, 20_000); on(Sensor.TYPE_LINEAR_ACCELERATION, 20_000); on(Sensor.TYPE_PRESSURE, 200_000); on(Sensor.TYPE_MAGNETIC_FIELD, 200_000); on(Sensor.TYPE_PROXIMITY, 200_000)
    }
    fun stop() = m.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        val t = e.timestamp / 1e9; val v = e.values
        when (e.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> { SensorManager.getRotationMatrixFromVector(r, v.copyOf(minOf(v.size, 4))); pose = Pose.from(r); if (held) sweep.face(t, pose.heading); onPose(pose) }
            Sensor.TYPE_LINEAR_ACCELERATION -> walker.feed(t, (r[6] * v[0] + r[7] * v[1] + r[8] * v[2]).toDouble(), pose.heading, held)
            Sensor.TYPE_PRESSURE -> pressure = pressure?.let { it + (v[0] - it) * .06 } ?: v[0].toDouble()
            Sensor.TYPE_MAGNETIC_FIELD -> field = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
            Sensor.TYPE_PROXIMITY -> covered = v[0] < minOf(3f, e.sensor.maximumRange)
        }
    }
    override fun onAccuracyChanged(s: Sensor, a: Int) { if (s.type == Sensor.TYPE_MAGNETIC_FIELD) compass = a }
    /** The Earth's own field is 25 to 65 microtesla. Outside that, steel or a magnet is bending the compass. */
    val trusted get() = compass >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM && (field.isNaN() || field in 20.0..75.0)
}
