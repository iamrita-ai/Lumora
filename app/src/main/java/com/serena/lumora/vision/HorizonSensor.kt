package com.serena.lumora.vision

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Screen-plane tilt from the gravity vector, in degrees where 0 = level
 * (nearest screen axis). Purely local sensor data — used for the horizon level.
 */
@Composable
fun rememberRoll(): Float {
    val ctx = LocalContext.current
    var roll by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values[0]
                val gy = event.values[1]
                val deg = Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat()
                // Deviation from the nearest screen axis (0 / ±180 portrait, ±90 landscape)
                var rel = ((deg + 45f) % 90f + 90f) % 90f - 45f
                if (abs(deg) > 135f) rel = deg - (if (deg > 0) 180f else -180f)
                roll = rel.coerceIn(-40f, 40f)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sensor?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { sm.unregisterListener(listener) }
    }
    return roll
}
