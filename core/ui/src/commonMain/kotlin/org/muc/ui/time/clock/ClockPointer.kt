package org.muc.ui.time.clock

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import org.muc.ui.design.MoldTheme
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant


@Composable
fun ClockPointer(
    modifier: Modifier = Modifier,
    clockStyle: ClockPointerStyle = ClockPointerStyle()
) {
    var minuteRotation by remember { mutableFloatStateOf(0f) }
    var secondRotation by remember { mutableFloatStateOf(0f) }
    var hourRotation by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val calender = Calendar.getInstance()
        val currentHour = calender.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calender.get(Calendar.MINUTE)
        val currentSecond = calender.get(Calendar.SECOND)
        secondRotation = -(currentSecond) * 6f
        minuteRotation = -(currentMinute) * 6f
        //时针 每12分钟走6f  每分钟走0.5f  每秒走 0.5/60f
        hourRotation = -currentHour * 30f - currentMinute.times(6f / 12f) - currentMinute.times(0.5f / 60f)
    }

    //secondRotation is updated by 6 degree clockwise every one second
    //here rotation is in negative, in order to get clockwise rotation
    LaunchedEffect(Unit) {
        while (isActive) {
            //in-order to get smooth transition we are updating rotation angle every 16ms
            //1000ms -> 6 degree
            //16ms -> 0.096
            delay(16.milliseconds)
            secondRotation -= 0.096f
        }
    }

    //minuteRotation is updated by 0.1 degree clockwise every one second
    //here rotation is in negative, in order to get clockwise rotation
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1.seconds)
            minuteRotation -= 0.1f
        }
    }

    //this will update hour label after every one hour
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1.minutes)
            hourRotation -= 0.5f
        }
    }

    Canvas(
        modifier = modifier
    ) {
        rotate(-90f) {
            val outerRadius = minOf(this.size.width, this.size.height) / 2f
            drawCircle(Color.White, style = Stroke(2f))
            dial(
                radius = outerRadius,
                rotation = 0f,
                dialStyle = clockStyle.dialStyle
            )
            //Seconds Dial
            dialPointer(
                radius = outerRadius,
                rotation = secondRotation,
                dialStyle = clockStyle.secondsDialStyle
            )
            dialPointer(
                radius = outerRadius,
                rotation = minuteRotation,
                dialStyle = clockStyle.minutesDialStyle
            )
            dialPointer(
                radius = outerRadius,
                rotation = hourRotation,
                dialStyle = clockStyle.hourLabelStyle
            )
        }
    }
}

@Composable
fun ClockPointer(
    modifier: Modifier = Modifier,
    clockStyle: ClockPointerStyle = ClockPointerStyle(),
    timeMillis: Long = System.currentTimeMillis()
) {

    var minuteRotation by remember { mutableFloatStateOf(0f) }
    var secondRotation by remember { mutableFloatStateOf(0f) }
    var hourRotation by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(timeMillis) {
        launch(Dispatchers.IO) {
            val timeS = Instant.fromEpochMilliseconds(timeMillis).toLocalDateTime(ClockViewModel.timeZone)
            val currentHour = timeS.hour
            val currentMinute = timeS.minute
            val currentSecond = timeS.second
            secondRotation = -(currentSecond) * 6f
            minuteRotation = -(currentMinute) * 6f
            //时针 每12分钟走6f  每分钟走0.5f  每秒走 0.5/60f
            hourRotation = -currentHour * 30f - currentMinute.times(6f / 12f) - currentMinute.times(0.5f / 60f)
        }
    }

    Canvas(
        modifier = modifier
    ) {
        rotate(-90f) {
            val outerRadius = minOf(this.size.width, this.size.height) / 2f
            drawCircle(Color.White, style = Stroke(2f))
            dial(
                radius = outerRadius,
                rotation = 0f,
                dialStyle = clockStyle.dialStyle
            )
            //Seconds Dial
            dialPointer(
                radius = outerRadius,
                rotation = secondRotation,
                dialStyle = clockStyle.secondsDialStyle
            )
            dialPointer(
                radius = outerRadius,
                rotation = minuteRotation,
                dialStyle = clockStyle.minutesDialStyle
            )
            dialPointer(
                radius = outerRadius,
                rotation = hourRotation,
                dialStyle = clockStyle.hourLabelStyle
            )
        }
    }
}


fun DrawScope.dialPointer(
    radius: Float,
    rotation: Float,
    dialStyle: DialPointerStyle = DialPointerStyle()
) {
    val stepsEndOffset = Offset(
        x = center.x + (radius.times(dialStyle.length)) * cos((rotation) * (Math.PI / 180)).toFloat(),
        y = center.y - (radius.times(dialStyle.length)) * sin((rotation) * (Math.PI / 180)).toFloat()
    )
    drawLine(
        color = dialStyle.stepsColor,
        start = center,
        end = stepsEndOffset,
        strokeWidth = dialStyle.stepsWidth.toPx(),
        cap = StrokeCap.Round
    )
}

data class DialPointerStyle(
    val stepsWidth: Dp = 1.2.dp,//指针宽度
    val stepsColor: Color = Color.Black,//指针颜色
    val length: Float = 0.8f,//指针长度百分比
)

data class ClockPointerStyle(
    val dialStyle: DialStyle = DialStyle(),
    val secondsDialStyle: DialPointerStyle = DialPointerStyle(),
    val minutesDialStyle: DialPointerStyle = DialPointerStyle(),
    val hourLabelStyle: DialPointerStyle = DialPointerStyle(),
)


val SmallStyle = ClockPointerStyle(
    dialStyle = DialStyle(
        stepsWidth = 0.8.dp,
        stepsColor = Color.White,
        normalStepsLineHeight = 4.dp,
        fiveStepsLineHeight = 8.dp,
    ),
    secondsDialStyle = DialPointerStyle().copy(
        stepsColor = Color.Black,
        stepsWidth = 1.dp,
        length = 0.8f
    ),
    minutesDialStyle = DialPointerStyle().copy(
        stepsColor = Color.White,
        stepsWidth = 1.dp,
        length = 0.5f
    ),
    hourLabelStyle = DialPointerStyle().copy(
        stepsColor = Color.White,
        stepsWidth = 2.dp,
        length = 0.3f
    ),
)

