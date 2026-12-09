package org.muc.ui.time.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

object ClockManager {
    val currentTimeMillis: StateFlow<Long> field = MutableStateFlow(System.currentTimeMillis())
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val delayUnit: TimeUnit = TimeUnit.SECONDS
    private val unitMillis = delayUnit.toMillis(1)
    private var updateJob: Job? = null

    private var nextTargetTime: Long = 0
    fun start() {
        if (updateJob?.isActive == true) return
        val currentTime = System.currentTimeMillis()
        nextTargetTime = (currentTime / unitMillis + 1) * unitMillis
        updateJob = coroutineScope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                var delayMillis = nextTargetTime - now
                // 如果已经错过了目标时间（例如系统休眠后唤醒），则立即执行并重新计算下一个目标
                if (delayMillis <= 0) {
                    // 计算我们错过了多少个周期
                    val cyclesMissed = (now - nextTargetTime) / unitMillis + 1
                    nextTargetTime += cyclesMissed * unitMillis
                    delayMillis = nextTargetTime - now // 这应该是一个正数
                }
                delay(delayMillis.milliseconds)
                currentTimeMillis.value = System.currentTimeMillis()
                nextTargetTime += unitMillis
            }
        }
    }

    fun stop() {
        updateJob?.cancel()
        updateJob = null
    }

    fun destroy() {
        stop()
        coroutineScope.cancel()
    }
}

object ClockViewModel {
    val timeZone = TimeZone.currentSystemDefault()
    val currentTimeMillis: StateFlow<Long> = ClockManager.currentTimeMillis
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    val currentTimeMinutesMillis = currentTimeMillis.map {
        val lt = Instant.fromEpochMilliseconds(it)
            .toLocalDateTime(timeZone)
        LocalDateTime(lt.year, lt.month, lt.day, lt.hour, lt.minute, 0, 0)
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = Clock.System.now().toLocalDateTime(timeZone)
    )

    init {
        ClockManager.start()
    }

    // 5. ViewModel 销毁时停止计时器，避免后台一直运行
    //override fun onCleared() {
    //  clockManager.stop()
    // }

    // 可选：提供给 UI 手动控制的方法
    fun startClock() = ClockManager.start()
    fun stopClock() = ClockManager.stop()
}