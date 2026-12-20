package io.github.abhik9.zzztimer.system

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import io.github.abhik9.zzztimer.core.ShakeDetector
import io.github.abhik9.zzztimer.core.ShakeSetting

/**
 * Detects shakes of the strength [level] with the accelerometer, see [ShakeDetector]. Register and release on
 * the main thread, where Android delivers sensor events. Each strength change gets a fresh detector.
 * @param onForce every sample, in g, e.g. to show it while testing.
 */
class ShakeWatcher(
    context: Context,
    level: Int,
    private val onForce: ((Double) -> Unit)? = null,
    private val onShake: () -> Unit,
) : SensorEventListener {

    private val sensors: SensorManager? = context.getSystemService(SensorManager::class.java)
    private val accelerometer: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val detector = ShakeDetector(ShakeSetting.thresholdG(level))
    private var listening = false

    /** Registration can fail even when the device advertises an accelerometer. */
    fun start(): Boolean {
        listening = accelerometer != null && sensors?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME) == true
        return listening
    }

    fun stop() {
        listening = false
        sensors?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        // Ignore a last sample queued for a previous timer or strength setting.
        if (!listening || event.values.size < 3) return
        val (x, y, z) = event.values
        val force = ShakeDetector.gForce(x, y, z)
        if (!force.isFinite()) return
        onForce?.invoke(force)
        // Sensor timestamps are in nanoseconds, on a monotonic timeline.
        if (detector.onSample(event.timestamp / 1_000_000, force)) onShake()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
