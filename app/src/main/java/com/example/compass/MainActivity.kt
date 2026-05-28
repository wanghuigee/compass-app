package com.example.compass

import android.content.Context
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.compass.ui.theme.CompassTheme
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompassTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CompassScreen()
                }
            }
        }
    }
}

@Composable
private fun CompassScreen() {
    val context = LocalContext.current
    val hasSensor = remember {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null
    }
    if (!hasSensor) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.no_sensor),
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        return
    }

    val state by rememberCompassState()

    // 用 Animatable 在角度变化间做插值动画，跨 0/360 边界走最短路径。
    val animated = remember { Animatable(state.azimuthDegrees) }
    LaunchedEffect(state.azimuthDegrees) {
        val current = animated.value
        val diff = ((state.azimuthDegrees - current + 540f) % 360f) - 180f
        animated.animateTo(current + diff)
    }
    val displayAzimuth = ((animated.value % 360f) + 360f) % 360f

    // 是否需要校准：精度低 / 不可信，或磁场明显偏离地磁正常区间
    val magnetic = state.magneticFieldMicroTesla
    val needsCalibration = state.accuracy in 0..SensorManager.SENSOR_STATUS_ACCURACY_LOW ||
            (magnetic > 1f && !isMagneticFieldClean(magnetic))

    val isLandscape = LocalConfiguration.current.orientation ==
            Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            CompassDial(
                azimuthDegrees = animated.value,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f),
            )
            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Readout(displayAzimuth)
                Spacer(Modifier.height(24.dp))
                StatusPanel(state.accuracy, magnetic, needsCalibration)
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Readout(displayAzimuth)
            CompassDial(
                azimuthDegrees = animated.value,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
            StatusPanel(state.accuracy, magnetic, needsCalibration)
        }
    }
}

@Composable
private fun Readout(displayAzimuth: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "${displayAzimuth.toInt()}°",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 64.sp,
            fontWeight = FontWeight.Light,
        )
        Text(
            text = azimuthToDirection(displayAzimuth),
            color = MaterialTheme.colorScheme.primary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** 底部状态条：精度灯、磁场强度数值、必要时的校准提示。 */
@Composable
private fun StatusPanel(accuracy: Int, magneticMicroTesla: Float, needsCalibration: Boolean) {
    val (label, color) = when (accuracy) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH   -> "精度 高"  to Color(0xFF4CAF50)
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "精度 中"  to Color(0xFFFFC107)
        SensorManager.SENSOR_STATUS_ACCURACY_LOW    -> "精度 低"  to Color(0xFFFF9800)
        SensorManager.SENSOR_STATUS_UNRELIABLE      -> "精度 不可用" to Color(0xFFE53935)
        else                                        -> "精度 …"   to Color(0xFF9E9E9E)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
            Spacer(Modifier.width(16.dp))
            Text(
                text = "磁场 ${magneticMicroTesla.roundToInt()} μT",
                color = if (isMagneticFieldClean(magneticMicroTesla))
                    MaterialTheme.colorScheme.onBackground
                else Color(0xFFE53935),
                fontSize = 14.sp,
            )
        }

        AnimatedVisibility(visible = needsCalibration) {
            CalibrationHint(modifier = Modifier.padding(top = 16.dp))
        }
    }
}

/** 8 字校准提示：循环动画 + 文案。 */
@Composable
private fun CalibrationHint(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "calibration")
    val t by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "calibration-phase",
    )

    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(
            modifier = Modifier
                .size(width = 96.dp, height = 56.dp)
        ) {
            // 画一个躺平的 ∞，再让一个小点沿着它走，提示用户在空中比这个轨迹
            val w = size.width
            val h = size.height
            val cy = h / 2f
            val loopR = h / 2f - 2.dp.toPx()

            val path = Path().apply {
                // 左圆
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        Offset(2.dp.toPx(), cy - loopR),
                        androidx.compose.ui.geometry.Size(loopR * 2, loopR * 2),
                    )
                )
                // 右圆
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        Offset(w - loopR * 2 - 2.dp.toPx(), cy - loopR),
                        androidx.compose.ui.geometry.Size(loopR * 2, loopR * 2),
                    )
                )
            }
            drawPath(
                path,
                color = onBg.copy(alpha = 0.4f),
                style = Stroke(width = 2.dp.toPx()),
            )

            // 沿 ∞ 轨迹运动的小点：参数方程 x = a*sin(2t), y = a*sin(t)*cos(t)*2
            // 这里用更直观的双圆叠加：左半圆 0..0.5 走左圈，0.5..1 走右圈
            val phase = t
            val (cx, dotY) = if (phase < 0.5f) {
                val a = phase * 2f * Math.PI * 2 // 一圈
                val centerX = 2.dp.toPx() + loopR
                centerX + (Math.cos(a + Math.PI).toFloat()) * loopR to
                        cy + (Math.sin(a + Math.PI).toFloat()) * loopR
            } else {
                val a = (phase - 0.5f) * 2f * Math.PI * 2
                val centerX = w - loopR - 2.dp.toPx()
                centerX + (Math.cos(a).toFloat()) * loopR to
                        cy + (Math.sin(a).toFloat()) * loopR
            }
            drawCircle(
                color = accent,
                radius = 4.dp.toPx(),
                center = Offset(cx, dotY),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "拿起手机在空中比 8 字以校准磁力计",
            color = onBg.copy(alpha = 0.8f),
            fontSize = 13.sp,
        )
    }
}

/** 圆形表盘：刻度 + N/E/S/W 标签 + 红北灰南指针 */
@Composable
private fun CompassDial(azimuthDegrees: Float, modifier: Modifier = Modifier) {
    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary

    Canvas(modifier = modifier) {
        val radius = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(
            color = onBg.copy(alpha = 0.35f),
            radius = radius - 4.dp.toPx(),
            center = center,
            style = Stroke(width = 2.dp.toPx()),
        )

        rotate(degrees = -azimuthDegrees, pivot = center) {
            for (deg in 0 until 360 step 5) {
                val isMajor = deg % 30 == 0
                val tickLen = if (isMajor) 18.dp.toPx() else 8.dp.toPx()
                val tickWidth = if (isMajor) 2.5.dp.toPx() else 1.dp.toPx()
                rotate(degrees = deg.toFloat(), pivot = center) {
                    drawLine(
                        color = if (deg == 0) Color(0xFFE53935) else onBg.copy(alpha = 0.6f),
                        start = Offset(center.x, center.y - radius + 8.dp.toPx()),
                        end = Offset(center.x, center.y - radius + 8.dp.toPx() + tickLen),
                        strokeWidth = tickWidth,
                    )
                }
            }

            val paint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = 22.sp.toPx()
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            }
            val labels = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
            for ((deg, label) in labels) {
                paint.color = if (label == "N") android.graphics.Color.RED else onBg.toArgb()
                val rad = Math.toRadians((deg - 90).toDouble())
                val rText = radius - 44.dp.toPx()
                val x = center.x + (Math.cos(rad) * rText).toFloat()
                val y = center.y + (Math.sin(rad) * rText).toFloat() + paint.textSize / 3f
                drawContext.canvas.nativeCanvas.drawText(label, x, y, paint)
            }
        }

        val needleHalfWidth = 14.dp.toPx()
        val needleLen = radius - 64.dp.toPx()

        val north = Path().apply {
            moveTo(center.x, center.y - needleLen)
            lineTo(center.x - needleHalfWidth, center.y)
            lineTo(center.x + needleHalfWidth, center.y)
            close()
        }
        val south = Path().apply {
            moveTo(center.x, center.y + needleLen)
            lineTo(center.x - needleHalfWidth, center.y)
            lineTo(center.x + needleHalfWidth, center.y)
            close()
        }
        drawPath(north, Color(0xFFE53935))
        drawPath(south, onBg.copy(alpha = 0.55f))
        drawCircle(color = accent, radius = 6.dp.toPx(), center = center)
    }
}
