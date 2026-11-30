package com.example.data.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.example.domain.model.CompassTelemetry
import com.example.domain.model.GeoPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Real hardware compass engine using Android SensorManager
 * (TYPE_ROTATION_VECTOR with fallback to TYPE_ACCELEROMETER + TYPE_MAGNETIC_FIELD).
 */
class CompassSensorManager(context: Context) : SensorEventListener {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val rotationVectorSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometerSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometerSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val _telemetry = MutableStateFlow(
        CompassTelemetry(
            isSensorAvailable = rotationVectorSensor != null ||
                (accelerometerSensor != null && magnetometerSensor != null)
        )
    )
    val telemetry: StateFlow<CompassTelemetry> = _telemetry.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val lastAccel = FloatArray(3)
    private val lastMag = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false
    private var smoothedSin = 0f
    private var smoothedCos = 1f
    private var isListening = false

    fun start() {
        val mgr = sensorManager ?: return
        if (isListening) return

        when {
            rotationVectorSensor != null -> {
                mgr.registerListener(this, rotationVectorSensor, SensorManager.SENSOR_DELAY_UI)
                isListening = true
            }
            accelerometerSensor != null && magnetometerSensor != null -> {
                mgr.registerListener(this, accelerometerSensor, SensorManager.SENSOR_DELAY_UI)
                mgr.registerListener(this, magnetometerSensor, SensorManager.SENSOR_DELAY_UI)
                isListening = true
            }
        }
    }

    fun stop() {
        if (!isListening) return
        sensorManager?.unregisterListener(this)
        isListening = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val rawDegrees: Float? = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, lastAccel, 0, 3)
                hasAccel = true
                computeFromAccelMag()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, lastMag, 0, 3)
                hasMag = true
                computeFromAccelMag()
            }
            else -> null
        }

        if (rawDegrees != null) {
            val normalized = ((rawDegrees % 360f) + 360f) % 360f
            // Circular low-pass filter avoids 359° <-> 0° jitter
            val rad = Math.toRadians(normalized.toDouble())
            val alpha = 0.22f
            smoothedSin = smoothedSin * (1f - alpha) + sin(rad).toFloat() * alpha
            smoothedCos = smoothedCos * (1f - alpha) + cos(rad).toFloat() * alpha
            val smoothDeg = ((Math.toDegrees(atan2(smoothedSin.toDouble(), smoothedCos.toDouble())).toFloat() % 360f) + 360f) % 360f

            _telemetry.update {
                it.copy(
                    azimuthDegrees = smoothDeg,
                    cardinal = degreesToCardinal(smoothDeg),
                    isSensorAvailable = true
                )
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        _telemetry.update { it.copy(accuracy = accuracy) }
    }

    private fun computeFromAccelMag(): Float? {
        if (!hasAccel || !hasMag) return null
        val ok = SensorManager.getRotationMatrix(rotationMatrix, null, lastAccel, lastMag)
        if (!ok) return null
        SensorManager.getOrientation(rotationMatrix, orientationAngles)
        return Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
    }

    companion object {
        fun degreesToCardinal(degrees: Float): String {
            val d = ((degrees % 360f) + 360f) % 360f
            return when {
                d < 22.5f || d >= 337.5f -> "N"
                d < 67.5f -> "NE"
                d < 112.5f -> "E"
                d < 157.5f -> "SE"
                d < 202.5f -> "S"
                d < 247.5f -> "SW"
                d < 292.5f -> "W"
                else -> "NW"
            }
        }

        /** True initial bearing in degrees [0..360) from point A to point B. */
        fun bearingDegrees(from: GeoPoint, to: GeoPoint): Float {
            val lat1 = Math.toRadians(from.latitude)
            val lat2 = Math.toRadians(to.latitude)
            val dLon = Math.toRadians(to.longitude - from.longitude)
            val y = sin(dLon) * cos(lat2)
            val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
            val deg = Math.toDegrees(atan2(y, x)).toFloat()
            return ((deg % 360f) + 360f) % 360f
        }
    }
}
