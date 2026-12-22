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

class GyroMotionEngine(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val isAvailable: Boolean get() = gyroSensor != null

    private val _reading = MutableStateFlow(GyroReading())
    val reading: StateFlow<GyroReading> = _reading.asStateFlow()

    private var activeListeners = 0
    private var onDeltaCallback: ((Float, Float, Float) -> Unit)? = null

    fun setCallback(callback: ((Float, Float, Float) -> Unit)?) {
        onDeltaCallback = callback
    }

    fun start() {
        val sensor = gyroSensor ?: return
        activeListeners++
        if (activeListeners == 1) {
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        if (activeListeners > 0) activeListeners--
        if (activeListeners == 0) {
            sensorManager?.unregisterListener(this)
            _reading.value = GyroReading()
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_GYROSCOPE) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        _reading.value = GyroReading(x, y, z)
        onDeltaCallback?.invoke(x, y, z)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
