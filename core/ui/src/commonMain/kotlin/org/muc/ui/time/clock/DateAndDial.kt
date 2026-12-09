package org.muc.ui.time.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

@Composable
fun DateAndDial(
    modifier: Modifier = Modifier,
    timeMillis: Long = System.currentTimeMillis(),
    hasDial: Boolean = true,
    hasTime: Boolean = true,
    hasDateWeek: Boolean = true,
    clockStyle: ClockPointerStyle = SmallStyle,
    timeStyle: TextStyle = LocalTextStyle.current,
    dateWeekStyle: TextStyle = LocalTextStyle.current,
) {
    var time by remember { mutableStateOf("") }
    var dateWeek by remember { mutableStateOf("") }

    LaunchedEffect(timeMillis) {
        val dateTime = Instant.fromEpochMilliseconds(timeMillis).toLocalDateTime(ClockViewModel.timeZone)
        val hour = dateTime.hour.toString().padStart(2, '0')
        val minute = dateTime.minute.toString().padStart(2, '0')
        time = "$hour:$minute"

        val month = dateTime.month.number.toString().padStart(2, '0')
        val day = dateTime.day.toString().padStart(2, '0')
        val week = when (dateTime.dayOfWeek) {
            DayOfWeek.MONDAY -> "周一"
            DayOfWeek.TUESDAY -> "周二"
            DayOfWeek.WEDNESDAY -> "周三"
            DayOfWeek.THURSDAY -> "周四"
            DayOfWeek.FRIDAY -> "周五"
            DayOfWeek.SATURDAY -> "周六"
            DayOfWeek.SUNDAY -> "周日"
        }
        dateWeek = "${month}月${day}日 $week"
    }
    Column(modifier, Arrangement.Top, Alignment.CenterHorizontally) {
        Spacer(modifier = Modifier.weight(1f))
        if (hasDial) {
            ClockPointer(
                Modifier
                    .fillMaxWidth(0.8f)
                    .aspectRatio(1f), clockStyle,
                timeMillis
            )
            Spacer(modifier = Modifier.weight(1f))
        }
        if (hasTime) {
            Spacer(modifier = Modifier.size(3.dp))
            Text(text = time, style = timeStyle)
            Spacer(modifier = Modifier.size(3.dp))
        }
        if (hasDateWeek) {
            Spacer(modifier = Modifier.size(3.dp))
            Text(text = dateWeek, style = dateWeekStyle)
            Spacer(modifier = Modifier.size(3.dp))
        }
        Spacer(modifier = Modifier.weight(1f))
    }
}


@Composable
inline fun SecondsClock(
    content: @Composable (Long) -> Unit
) {
    val currentTime by ClockViewModel.currentTimeMillis.collectAsStateWithLifecycle()
    content(currentTime)
}


@Composable
inline fun <T> SecondsClock(
    crossinline transform: (value: Long) -> T = { it as T },
    content: @Composable (T) -> Unit
) {
    val currentTime by ClockViewModel.currentTimeMillis.collectAsStateWithLifecycle()
    content(transform(currentTime))
}

// 每分钟更新的时钟
@Composable
inline fun MinutesClock(
    content: @Composable (Long) -> Unit
) {
    val timeZone = ClockViewModel.timeZone
    val currentTimeMinutes by ClockViewModel.currentTimeMinutesMillis.collectAsStateWithLifecycle()
    content(currentTimeMinutes.toInstant(timeZone).toEpochMilliseconds())
}

// 每分钟更新的时钟
@Composable
inline fun MinutesLocalTimeClock(
    content: @Composable (LocalDateTime) -> Unit
) {
    val currentTime by ClockViewModel.currentTimeMinutesMillis.collectAsStateWithLifecycle()
    content(currentTime)
}

// 每分钟更新的时钟
@Composable
inline fun <T> MinutesClock(
    crossinline transform: (value: LocalDateTime) -> T = { it as T },
    content: @Composable (T) -> Unit
) {
    val currentTime: LocalDateTime by ClockViewModel.currentTimeMinutesMillis.collectAsStateWithLifecycle()
    content(transform(currentTime))
}