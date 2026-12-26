package com.example.usb

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GyroReading(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f)

/**
 * Owner-keyed gyroscope controller that guarantees the hardware listener is
 * always unregistered immediately when toggled off or when all owners leave.
 */
class GyroMotionEngine(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val isAvailable: Boolean get() = gyroSensor != null

    private val _reading = MutableStateFlow(GyroReading())
    val reading: StateFlow<GyroReading> = _reading.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val lock = Any()
    private val activeOwners = LinkedHashMap<String, (Float, Float, Float) -> Unit>()
    private var isRegistered = false

    fun start(ownerId: String, callback: (Float, Float, Float) -> Unit) {
        val sensor = gyroSensor ?: return
        synchronized(lock) {
            activeOwners[ownerId] = callback
            if (!isRegistered) {
                val ok = sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) == true
                isRegistered = ok
                _isRunning.value = ok
            }
        }
    }

    fun stop(ownerId: String) {
        synchronized(lock) {
            activeOwners.remove(ownerId)
            if (activeOwners.isEmpty()) {
                unregisterLocked()
            }
        }
    }

    fun forceStop() {
        synchronized(lock) {
            activeOwners.clear()
            unregisterLocked()
        }
    }

    private fun unregisterLocked() {
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
        isRegistered = false
        _isRunning.value = false
        _reading.value = GyroReading()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        val callbacks = synchronized(lock) {
            if (activeOwners.isEmpty()) {
                // Self-heal if a buffered event arrives after stop
                unregisterLocked()
                return
            }
            activeOwners.values.toList()
        }
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        _reading.value = GyroReading(x, y, z)
        callbacks.forEach { it(x, y, z) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
