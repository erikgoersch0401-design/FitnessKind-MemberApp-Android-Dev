package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageButton

/**
 * Ein echter Kompass-Button, der die Magnetsensoren des Geräts nutzt,
 * um die Himmelsrichtung anzuzeigen. Zeichnet Himmelsrichtungen N (Rot), O, S, W.
 */
class CompassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageButton(context, attrs, defStyleAttr), SensorEventListener {

    private val sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val gravity = FloatArray(3)
    private val geomagnetic = FloatArray(3)
    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    private var azimuthInDegrees = 0f

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 35f
        color = Color.WHITE
        isFakeBoldText = true
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f
        color = Color.GRAY
    }

    fun startListening() {
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        magnetometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stopListening() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, gravity, 0, event.values.size)
        } else if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, geomagnetic, 0, event.values.size)
        }

        if (SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
            SensorManager.getOrientation(rotationMatrix, orientationAngles)
            azimuthInDegrees = Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
            invalidate()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDraw(canvas: Canvas) {
        // Hintergrund zeichnen (bg_circle_button)
        super.onDraw(canvas)

        val centerX = width / 2f
        val centerY = height / 2f
        val radius = Math.min(centerX, centerY) * 0.7f

        canvas.save()
        canvas.rotate(-azimuthInDegrees, centerX, centerY)

        // Hilfslinien und Buchstaben
        for (i in 0 until 360 step 30) {
            canvas.save()
            canvas.rotate(i.toFloat(), centerX, centerY)
            
            if (i == 0) {
                // Norden Markierung
                linePaint.color = Color.RED
                linePaint.strokeWidth = 6f
                canvas.drawLine(centerX, centerY - radius, centerX, centerY - radius + 20f, linePaint)
                
                // Buchstabe N
                textPaint.color = Color.RED
                canvas.drawText("N", centerX, centerY - radius - 15f, textPaint)
            } else {
                linePaint.color = Color.GRAY
                linePaint.strokeWidth = 3f
                canvas.drawLine(centerX, centerY - radius, centerX, centerY - radius + 10f, linePaint)
                
                // Andere Buchstaben an den Hauptrichtungen
                textPaint.color = Color.WHITE
                when (i) {
                    90 -> canvas.drawText("O", centerX, centerY - radius - 15f, textPaint)
                    180 -> canvas.drawText("S", centerX, centerY - radius - 15f, textPaint)
                    270 -> canvas.drawText("W", centerX, centerY - radius - 15f, textPaint)
                }
            }
            canvas.restore()
        }

        canvas.restore()
    }
}
