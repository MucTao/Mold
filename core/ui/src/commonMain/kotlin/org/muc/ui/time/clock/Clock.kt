package org.muc.ui.time.clock

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds


@Composable
fun Clock(
    modifier: Modifier = Modifier,
    clockStyle: ClockStyle = ClockStyle()
) {
    val textMeasurer = rememberTextMeasurer()

    var minuteRotation by remember { mutableFloatStateOf(0f) }
    var secondRotation by remember { mutableFloatStateOf(0f) }
    var hour by remember { mutableIntStateOf(0) }

    LaunchedEffect(key1 = true) {
        val calender = Calendar.getInstance()
        val currentHour = calender.get(Calendar.HOUR_OF_DAY)
        val currentMinute = calender.get(Calendar.MINUTE)
        val currentSecond = calender.get(Calendar.SECOND)
        secondRotation = -(currentSecond) * 6f
        minuteRotation = -(currentMinute) * 6f
        hour = currentHour
    }

    //secondRotation is updated by 6 degree clockwise every one second
    //here rotation is in negative, in order to get clockwise rotation
    LaunchedEffect(key1 = true) {
        while (true) {
            //in-order to get smooth transition we are updating rotation angle every 16ms
            //1000ms -> 6 degree
            //16ms -> 0.096
            delay(16.milliseconds)
            secondRotation -= 0.096f
        }
    }

    //minuteRotation is updated by 0.1 degree clockwise every one second
    //here rotation is in negative, in order to get clockwise rotation
    LaunchedEffect(key1 = true) {
        while (true) {
            delay(1.seconds)
            minuteRotation -= 0.1f
        }
    }

    //this will update hour label after every one hour
    LaunchedEffect(key1 = true) {
        while (true) {
            delay(1.hours)
            hour = (hour + 1) % 24
        }
    }

    Canvas(
        modifier = modifier
    ) {
        val outerRadius = minOf(this.size.width, this.size.height) / 2f
        val innerRadius = outerRadius - 60.dp.toPx()

        //Seconds Dial
        dial(
            radius = outerRadius,
            rotation = secondRotation,
            textMeasurer = textMeasurer,
            dialStyle = clockStyle.secondsDialStyle
        )

        //Minute Dial
        dial(
            radius = innerRadius,
            rotation = minuteRotation,
            textMeasurer = textMeasurer,
            dialStyle = clockStyle.minutesDialStyle
        )

        //draw hour
        val hourString = String.format(Locale.CHINA, "%02d", hour)
        val hourTextMeasureOutput = textMeasurer.measure(
            text = buildAnnotatedString { append(hourString) },
            style = clockStyle.hourLabelStyle
        )
        val hourTopLeft = Offset(
            x = this.center.x - (hourTextMeasureOutput.size.width / 2),
            y = this.center.y - (hourTextMeasureOutput.size.height / 2),
        )
        drawText(
            textMeasurer = textMeasurer,
            text = hourString,
            topLeft = hourTopLeft,
            style = clockStyle.hourLabelStyle
        )

        //drawing minute-second overlay
        val minuteHandOverlayPath = Path().apply {
            val startOffset = Offset(
                x = center.x + (outerRadius * cos(8f * Math.PI / 180f)).toFloat(),
                y = center.y - (outerRadius * sin(8f * Math.PI / 180f)).toFloat(),
            )
            val endOffset = Offset(
                x = center.x + (outerRadius * cos(-8f * Math.PI / 180f)).toFloat(),
                y = center.y - (outerRadius * sin(-8f * Math.PI / 180f)).toFloat(),
            )
            val overlayRadius = (endOffset.y - startOffset.y) / 2f

            val secondsLabelMaxWidth = textMeasurer.measure(
                text = buildAnnotatedString { append("60") },
                style = clockStyle.secondsDialStyle.stepsTextStyle
            ).size.width

            val minutesLabelMaxWidth = textMeasurer.measure(
                text = buildAnnotatedString { append("60") },
                style = clockStyle.minutesDialStyle.stepsTextStyle
            ).size.width

            val overlayLineX =
                size.width - clockStyle.secondsDialStyle.fiveStepsLineHeight.toPx() - clockStyle.secondsDialStyle.stepsLabelTopPadding.toPx() - secondsLabelMaxWidth - clockStyle.minutesDialStyle.fiveStepsLineHeight.toPx() - clockStyle.minutesDialStyle.stepsLabelTopPadding.toPx() - (minutesLabelMaxWidth / 2f)
            moveTo(x = startOffset.x, y = startOffset.y)
            lineTo(x = overlayLineX, y = startOffset.y)
            cubicTo(
                x1 = overlayLineX - overlayRadius,
                y1 = startOffset.y,
                x2 = overlayLineX - overlayRadius,
                y2 = endOffset.y,
                x3 = overlayLineX,
                y3 = endOffset.y
            )
            lineTo(endOffset.x, endOffset.y)
        }

        drawPath(
            path = minuteHandOverlayPath,
            color = clockStyle.overlayStrokeColor,
            style = Stroke(width = clockStyle.overlayStrokeWidth.toPx())
        )
    }
}

@OptIn(ExperimentalTextApi::class)
fun DrawScope.dial(
    radius: Float,
    rotation: Float,
    textMeasurer: TextMeasurer? = null,
    dialStyle: DialStyle = DialStyle()
) {
    var stepsAngle = 0

    //this will draw 60 steps
    repeat(60) { steps ->

        //fiveStep lineHeight > normalStep lineHeight
        val stepsHeight = if (steps % 5 == 0) {
            dialStyle.fiveStepsLineHeight.toPx()
        } else {
            dialStyle.normalStepsLineHeight.toPx()
        }

        //calculate steps, start and end offset
        val stepsStartOffset = Offset(
            x = center.x + (radius * cos((stepsAngle + rotation) * (Math.PI / 180f))).toFloat(),
            y = center.y - (radius * sin((stepsAngle + rotation) * (Math.PI / 180))).toFloat()
        )
        val stepsEndOffset = Offset(
            x = center.x + (radius - stepsHeight) * cos(
                (stepsAngle + rotation) * (Math.PI / 180)
            ).toFloat(),
            y = center.y - (radius - stepsHeight) * sin(
                (stepsAngle + rotation) * (Math.PI / 180)
            ).toFloat()
        )

        //draw step
        drawLine(
            color = dialStyle.stepsColor,
            start = stepsStartOffset,
            end = stepsEndOffset,
            strokeWidth = dialStyle.stepsWidth.toPx(),
            cap = StrokeCap.Round
        )
        //draw steps labels
        if (textMeasurer != null && steps % 5 == 0) {
            //measure the given label width and height
            val stepsLabel = String.format(Locale.CHINA, "%02d", steps)
            val stepsLabelTextLayout = textMeasurer.measure(
                text = buildAnnotatedString { append(stepsLabel) },
                style = dialStyle.stepsTextStyle
            )

            //calculate the offset
            val stepsLabelOffset = Offset(
                x = center.x + (radius - stepsHeight - dialStyle.stepsLabelTopPadding.toPx()) * cos(
                    (stepsAngle + rotation) * (Math.PI / 180)
                ).toFloat(),
                y = center.y - (radius - stepsHeight - dialStyle.stepsLabelTopPadding.toPx()) * sin(
                    (stepsAngle + rotation) * (Math.PI / 180)
                ).toFloat()
            )

            //subtract the label width and height to position label at the center of the step
            val stepsLabelTopLeft = Offset(
                stepsLabelOffset.x - ((stepsLabelTextLayout.size.width) / 2f),
                stepsLabelOffset.y - (stepsLabelTextLayout.size.height / 2f)
            )

            drawText(
                textMeasurer = textMeasurer,
                text = stepsLabel,
                topLeft = stepsLabelTopLeft,
                style = dialStyle.stepsTextStyle
            )
        }
        stepsAngle += 6
    }
}

data class DialStyle(
    val stepsWidth: Dp = 1.2.dp,
    val stepsColor: Color = Color.Black,
    val normalStepsLineHeight: Dp = 8.dp,
    val fiveStepsLineHeight: Dp = 16.dp,
    val stepsTextStyle: TextStyle = TextStyle(),
    val stepsLabelTopPadding: Dp = 20.dp,
)

data class ClockStyle(
    val secondsDialStyle: DialStyle = DialStyle(),
    val minutesDialStyle: DialStyle = DialStyle(),
    val hourLabelStyle: TextStyle = TextStyle(),
    val overlayStrokeWidth: Dp = 2.dp,
    val overlayStrokeColor: Color = Color.Red
)


val StandardClockStyle = ClockStyle(
    secondsDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.White.copy(alpha = 0.8f),
        stepsLabelTopPadding = 20.dp
    ),
    minutesDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.White.copy(alpha = 0.8f),
        stepsLabelTopPadding = 20.dp
    ),
    hourLabelStyle = TextStyle(
        color = Color.White,
        fontSize = 60.sp,
        fontWeight = FontWeight.Bold,
    ),
    overlayStrokeColor = Color.White,
    overlayStrokeWidth = 2.dp
)

val Marron = Color(0xFF260813)
val Marron2 = Color(0xFF8C3253)

val MarronStyle = ClockStyle(
    secondsDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Marron2,
        stepsLabelTopPadding = 20.dp
    ),
    minutesDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Marron2,
        stepsLabelTopPadding = 20.dp
    ),
    hourLabelStyle = TextStyle(
        color = Color.White,
        fontSize = 60.sp,
        fontWeight = FontWeight.Bold,
    ),
    overlayStrokeColor = Color.White,
    overlayStrokeWidth = 2.dp
)


val lightStyle = ClockStyle(
    secondsDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.Black.copy(alpha = 0.8f),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.Black.copy(alpha = 0.5f),
        stepsLabelTopPadding = 20.dp
    ),
    minutesDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.Black.copy(alpha = 0.8f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.Black.copy(alpha = 0.5f),
        stepsLabelTopPadding = 20.dp
    ),
    hourLabelStyle = TextStyle(
        color = Color.Black,
        fontSize = 60.sp,
        fontWeight = FontWeight.Bold,
    ),
    overlayStrokeColor = Color.Black,
    overlayStrokeWidth = 2.dp
)


val BrownStyle = ClockStyle(
    secondsDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.Black.copy(alpha = 0.8f),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.Black.copy(alpha = 0.5f),
        stepsLabelTopPadding = 20.dp
    ),
    minutesDialStyle = DialStyle().copy(
        stepsTextStyle = TextStyle(
            color = Color.Black.copy(alpha = 0.8f),
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        ),
        stepsColor = Color.Black.copy(alpha = 0.5f),
        stepsLabelTopPadding = 20.dp
    ),
    hourLabelStyle = TextStyle(
        color = Color.Black,
        fontSize = 60.sp,
        fontWeight = FontWeight.Bold,
    ),
    overlayStrokeColor = Color.Black,
    overlayStrokeWidth = 2.dp
)