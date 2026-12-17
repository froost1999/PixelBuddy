package com.king.buddy.sense

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.view.Display
import android.view.Surface
import androidx.core.content.ContextCompat
import com.king.buddy.core.sense.FaceDownDetector
import com.king.buddy.core.sense.Hysteresis
import com.king.buddy.core.sense.LowPass
import com.king.buddy.core.sense.ShakeDetector
import com.king.buddy.core.sense.Tilt
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class PhoneState(
    val battery: Int = 100,
    val charging: Boolean = false,
    val dark: Boolean = false,
    val faceDown: Boolean = false,
)

/** Battery, light, shake, face-down and tilt. Only listens while something is on screen. */
class PhoneSensors(private val context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val display: Display? =
        (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY)

    private val _state = MutableStateFlow(PhoneState())
    val state: StateFlow<PhoneState> = _state.asStateFlow()
    private val _tilt = MutableStateFlow(0f)
    /** Where gravity pulls the eyes, -1..1 across the screen. */
    val tilt: StateFlow<Float> = _tilt.asStateFlow()
    private val _shakes = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val shakes: SharedFlow<Unit> = _shakes.asSharedFlow()

    private val darkness = Hysteresis(enterBelow = 3f, exitAbove = 8f)
    private val luxFilter = LowPass(0.15f)
    private val tiltFilter = LowPass(0.2f)
    private val shake = ShakeDetector()
    private val faceDown = FaceDownDetector()
    private var running = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = onBattery(i)
    }

    private fun onBattery(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0) level * 100 / scale else _state.value.battery
        _state.value = _state.value.copy(battery = pct, charging = charging)
    }

    fun start() {
        if (running) return
        running = true
        ContextCompat.registerReceiver(
            context, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )?.let(::onBattery)
        sm.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        if (!running) return
        running = false
        try { context.unregisterReceiver(batteryReceiver) } catch (e: IllegalArgumentException) { /* not registered */ }
        sm.unregisterListener(this)
        _state.value = _state.value.copy(faceDown = false)
    }

    private fun rotationDegrees(): Int = when (display?.rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    override fun onSensorChanged(e: SensorEvent) {
        val now = System.currentTimeMillis()
        when (e.sensor.type) {
            Sensor.TYPE_LIGHT -> {
                val dark = darkness.update(luxFilter.update(e.values[0]))
                if (dark != _state.value.dark) _state.value = _state.value.copy(dark = dark)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                if (shake.update(x, y, z, now)) _shakes.tryEmit(Unit)
                val down = faceDown.update(z, now)
                if (down != _state.value.faceDown) _state.value = _state.value.copy(faceDown = down)
                val (sx, _) = Tilt.toScreen(x, y, rotationDegrees())
                _tilt.value = tiltFilter.update(Tilt.gazeX(sx))
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
