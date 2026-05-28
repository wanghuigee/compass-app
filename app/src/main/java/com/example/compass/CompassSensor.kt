package com.example.compass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlin.math.sqrt

/**
 * 指南针实时状态。
 *
 * @param azimuthDegrees 方位角，单位度，范围 [0, 360)。0 = 北，90 = 东。
 * @param accuracy 来自 ROTATION_VECTOR 传感器的精度等级：
 *   - [SensorManager.SENSOR_STATUS_ACCURACY_HIGH] = 3（绿）
 *   - [SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM] = 2（黄）
 *   - [SensorManager.SENSOR_STATUS_ACCURACY_LOW] = 1（橙，建议校准）
 *   - [SensorManager.SENSOR_STATUS_UNRELIABLE] = 0（红，必须校准）
 *   - -1 = 还没收到任何精度回调
 * @param magneticFieldMicroTesla 三轴磁场强度模值，单位 μT。
 *   地球磁场正常范围约 25–65 μT；显著偏离意味着附近有干扰。
 */
data class CompassState(
    val azimuthDegrees: Float = 0f,
    val accuracy: Int = -1,
    val magneticFieldMicroTesla: Float = 0f,
)

/**
 * 通过 ROTATION_VECTOR + MAGNETIC_FIELD 两个传感器读取指南针状态。
 *
 * ROTATION_VECTOR 已融合 加速度计 + 磁力计 + 陀螺仪，给出稳定的 azimuth；
 * MAGNETIC_FIELD 用来单独评估磁场强度，提示用户附近有没有干扰源。
 */
@Composable
fun rememberCompassState(): State<CompassState> {
    val context = LocalContext.current
    // configuration 作为 key 的目的：屏幕方向变化时重新读取 displayRotation
    // 并重新注册监听器，否则横竖屏切换后坐标重映射会用错。
    val configuration = LocalConfiguration.current
    val state = remember { mutableStateOf(CompassState()) }

    DisposableEffect(context, configuration.orientation) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val magneticSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        @Suppress("DEPRECATION")
        val displayRotation = (context.getSystemService(Context.WINDOW_SERVICE)
                as android.view.WindowManager).defaultDisplay.rotation

        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var filtered = Float.NaN

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

                        val (axisX, axisY) = when (displayRotation) {
                            Surface.ROTATION_90 ->
                                SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                            Surface.ROTATION_180 ->
                                SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                            Surface.ROTATION_270 ->
                                SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                        }
                        SensorManager.remapCoordinateSystem(
                            rotationMatrix, axisX, axisY, remappedMatrix
                        )
                        SensorManager.getOrientation(remappedMatrix, orientation)

                        var degrees = Math.toDegrees(orientation[0].toDouble()).toFloat()
                        if (degrees < 0f) degrees += 360f

                        // 低通滤波 + 跨 0/360 边界走最短路径
                        filtered = if (filtered.isNaN()) {
                            degrees
                        } else {
                            val diff = ((degrees - filtered + 540f) % 360f) - 180f
                            (filtered + diff * SMOOTHING + 360f) % 360f
                        }
                        state.value = state.value.copy(azimuthDegrees = filtered)
                    }

                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val x = event.values[0]
                        val y = event.values[1]
                        val z = event.values[2]
                        val magnitude = sqrt(x * x + y * y + z * z)
                        state.value = state.value.copy(magneticFieldMicroTesla = magnitude)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
                    state.value = state.value.copy(accuracy = accuracy)
                }
            }
        }

        rotationSensor?.let {
            sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME)
        }
        magneticSensor?.let {
            sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose { sensorManager.unregisterListener(listener) }
    }

    return state
}

private const val SMOOTHING = 0.15f

/** 把 0..360 度的方位角映射到 8 方向中文名。 */
fun azimuthToDirection(deg: Float): String {
    val sectors = arrayOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
    val index = (((deg + 22.5f) % 360f) / 45f).toInt()
    return sectors[index]
}

/**
 * 判断当前磁场是否"干净"。地磁通常 25–65 μT，远离该区间意味着
 * 附近有强磁体 / 电器 / 金属，方位读数会不准。
 */
fun isMagneticFieldClean(microTesla: Float): Boolean =
    microTesla in 20f..70f
