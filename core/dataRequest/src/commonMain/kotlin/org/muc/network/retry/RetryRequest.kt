package org.muc.network.retry

import io.ktor.serialization.JsonConvertException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.withContext
import org.muc.network.DataFail
import org.muc.network.DataResult
import org.muc.network.DataSuccess
import org.muc.network.status.DataFlowEmpty
import org.muc.network.status.DataFlowFail
import org.muc.network.status.DataFlowLoading
import org.muc.network.status.DataFlowResult
import org.muc.network.status.asDataFlowResult
import kotlin.time.Duration.Companion.milliseconds


interface RetryRequest {
    fun <T> refreshableRequest(
        request: suspend () -> Flow<T>,
        trigger: Trigger = Trigger(), // 外部传入的触发器
    ): Flow<DataFlowResult<T>>

    fun <T, R> refreshableRequest(
        request: suspend () -> Flow<T>,
        trigger: Trigger = Trigger(), // 外部传入的触发器
        v2r: suspend T.(Trigger) -> DataFlowResult<R>
    ): Flow<DataFlowResult<R>>
}

@OptIn(ExperimentalCoroutinesApi::class)
object RetryRequestImpl : RetryRequest {
    override fun <T> refreshableRequest(
        request: suspend () -> Flow<T>,
        trigger: Trigger
    ): Flow<DataFlowResult<T>> = trigger.getRetryFlow()
        .flatMapLatest {
            val res: Flow<DataFlowResult<T>> = request()
                .map { v ->
                    v.asDataFlowResult(trigger)
                }
                .onStart { emit(DataFlowLoading(trigger)) }
                .catch {
                    if (it is NullPointerException) {
                        emit(DataFlowEmpty(trigger))
                    } else
                        emit(DataFlowFail(it, trigger))
                }
            res
        } //.distinctUntilChanged() 避免重复结果

    override fun <T, R> refreshableRequest(
        request: suspend () -> Flow<T>, trigger: Trigger,
        v2r: suspend T.(Trigger) -> DataFlowResult<R>
    ): Flow<DataFlowResult<R>> = trigger.getRetryFlow()
        .flatMapLatest {
            val res: Flow<DataFlowResult<R>> = request()
                .map {
                    v2r(it, trigger)
                }
                .onStart { emit(DataFlowLoading(trigger)) }
                .catch {
                    if (it is NullPointerException) {
                        emit(DataFlowEmpty(trigger))
                    } else
                        emit(DataFlowFail(it, trigger))
                }
            res
        } //.distinctUntilChanged() 避免重复结果
}

interface ApiRequest : RetryRequest {
    suspend fun <T> request(request: suspend () -> T): DataResult<T>

    fun <T> reRequest(
        request: suspend () -> T,
    ): Flow<DataFlowResult<T>>

    fun <T, R> reRequest(
        request: suspend () -> T,
        v2r: suspend T.(Trigger) -> DataFlowResult<R>
    ): Flow<DataFlowResult<R>>
}

object ApiRequestImpl : ApiRequest, RetryRequest by RetryRequestImpl {
    override suspend fun <T> request(request: suspend () -> T): DataResult<T> =
        withContext(Dispatchers.IO) {
            try {
                DataSuccess(request())
            } catch (error: Throwable) {
                println("onError:${error.message}")
                DataFail(error)
            }
        }


    override fun <T> reRequest(request: suspend () -> T): Flow<DataFlowResult<T>> = refreshableRequest(request = {
        flow { emit(request()) }
            .retry()
            .flowOn(Dispatchers.IO)
    })

    override fun <T, R> reRequest(
        request: suspend () -> T,
        v2r: suspend T.(Trigger) -> DataFlowResult<R>
    ): Flow<DataFlowResult<R>> =
        refreshableRequest(
            request = { flow { emit(request()) }.retry().flowOn(Dispatchers.IO) },
            v2r = v2r
        )
}


fun <T> Flow<T>.retry() = this.retryWhen { cause, attempt ->
    println(cause.toString())
    if (attempt <= 10 && cause !is JsonConvertException) {
        delay((1000L..5000).random().milliseconds) // 重试随机间隔
        true // 允许重试
    } else {
        false // 超过次数/其他异常，不重试
    }
}