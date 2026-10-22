# Mold DataRequest

提供一次性结果 `DataResult<T>`、可刷新请求状态 `DataFlowResult<T>`、Flow 重试扩展、Ktor cURL 调试插件，以及常用 serializer。模块没有创建全局 `HttpClient`，请求、鉴权、超时和业务码判定由使用方配置。

本文按 2026-10-12 的源码、构建脚本及本地 Maven 元数据核对。示例对应当前源码。

## 接入与平台

| 项目 | 当前配置 |
| --- | --- |
| Gradle 模块 / Kotlin 包 | `:core:dataRequest` / `org.muc.network` |
| 配置中的发布坐标 | `com.github.MucTao.Mold:dataRequest:2026.9.22` |
| 发布目录 | `F:/Android/WorkSpace/repo` |
| Android | minSdk 21、compileSdk 37；引擎依赖 OkHttp |
| 构建工具 | Kotlin 2.4.10、AGP 9.3.1、Gradle wrapper 9.7.1 |
| 主要依赖 | Ktor 3.5.2、coroutines 1.11.0、serialization 1.11.0、datetime 0.8.0、Compose UI 1.11.1 |

版本目录 `gradle/libs.versions.toml` 当前为 `isOnlyAndroid = "true"`，默认仅配置 Android。只有该值为 `false` 且环境变量 `JITPACK != "true"` 时才配置 JVM（CIO）、iosArm64 / iosSimulatorArm64（Darwin）；没有 JS/Wasm 目标。`isOnlyAndroid` 来自版本目录，不是同名 Gradle property。

在 Mold 内使用：

```kotlin
// 使用方 build.gradle.kts；KMP 项目放入 commonMain.dependencies
implementation(project(":core:dataRequest"))
```

其他项目可引入源码模块，同时保留该模块所需版本目录和插件配置；Maven 方式需要先验证发布产物：

```kotlin
// settings.gradle.kts 的 dependencyResolutionManagement.repositories
maven { url = uri("F:/Android/WorkSpace/repo") }

// 使用方 build.gradle.kts
implementation("com.github.MucTao.Mold:dataRequest:2026.9.22")
```

本地目录存在该坐标的 POM 和 `.module`，但 Android `available-at` 是 `Mold.core:dataRequest-android:unspecified`，相对 URL 为 `../../dataRequest-android/unspecified/dataRequest-android-unspecified.module`，与实际 `repo/Mold/core/...` 目录不一致。**坐标来自发布配置，尚不能当作已验证可解析的版本**；应修正/核对根元数据、平台产物及依赖解析后使用。未验证 JitPack 是否提供该版本。

仓库还需要 `google()`、`mavenCentral()`。模块的 Ktor、协程和 serialization 多为 `implementation` 依赖；使用方若直接 import 它们，应直接声明所需依赖。例如 Android Ktor 客户端代码需要：

```kotlin
// Android 使用方 dependencies；版本与当前模块保持一致
implementation("io.ktor:ktor-client-core:3.5.2")
implementation("io.ktor:ktor-client-okhttp:3.5.2")
implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
// 只有需要 Ktor 自动 JSON body 转换时再添加：
implementation("io.ktor:ktor-client-content-negotiation:3.5.2")
implementation("io.ktor:ktor-serialization-kotlinx-json:3.5.2")
```

模块自身没有安装 `ContentNegotiation`，相应依赖在构建脚本中也被注释。`@Serializable` 数据模型需要使用方应用 Kotlin serialization 插件并声明 JSON 依赖。Android 发起网络请求还需在宿主 Manifest 中声明 `android.permission.INTERNET`。

## 一次性结果

无需 SDK 初始化。同步函数用 `runCatchingAsDataResult`，挂起请求可用 `runCatchingSuspendAsDataResult`；后者在 `Dispatchers.IO` 执行。

```kotlin
import org.muc.network.DataResult
import org.muc.network.onEmpty
import org.muc.network.onFail
import org.muc.network.onSuccess
import org.muc.network.runCatchingSuspendAsDataResult

data class User(val id: String, val name: String)

suspend fun loadUser(fetch: suspend () -> User?): DataResult<User?> {
    val result = runCatchingSuspendAsDataResult { fetch() }
    result
        .onSuccess { user -> println(user?.name) }
        .onEmpty { println("没有用户") }
        .onFail { error -> println(error?.message) }
    return result
}
```

`null` 和空 `List` 会转为空态；空字符串、空 Map/Set 不会自动转为空态。模块没有约定服务器的业务成功码；应通过转换函数明确判定。

| `DataResult` 状态 | `shouldLoad` | `state()` |
| --- | --- | --- |
| `DataSuccess(value)` | `false` | `value` |
| `DataEmpty(load = false)` | 构造参数 `load` | `null` |
| `DataFail(error)` / `DataFail("消息")` | `true` | `null` |

`DataResult` **没有 `trigger`、`retry()` 或 Loading 状态**。`shouldLoad` 是状态标记，不等同于“正在加载”。扩展包括 `map`、`onSuccess`、`onEmpty`、`onSuccessOrEmpty`、`onFail` 和 `T?.asDataResult()`。`onFail` 的接收者类型是基类，使用回调参数 `error`，不要直接访问 `this.error`。

两组异常封装各有两个重载：

```kotlin
runCatchingAsDataResult(block = { /* 原始值 */ })
runCatchingAsDataResult(block = { /* 原始值 */ }, v2r = { /* DataResult<R> */ })
runCatchingSuspendAsDataResult(block = { /* 挂起请求 */ })
runCatchingSuspendAsDataResult(block = { /* 挂起请求 */ }, v2r = { /* DataResult<R> */ })
```

上面为签名用法示意；实际 `block` 和 `v2r` 必须返回对应数据与结果。需要保留 `DataEmpty(load = true)` 时留意 `DataResult.map()` 当前会生成普通 `DataEmpty()`，不保留该标记。

## 可刷新请求

`RetryRequestImpl.refreshableRequest()` 接受 `suspend () -> Flow<T>`。每次收集自动触发第一次请求，之后由同一个 `Trigger.retry()` 触发新请求；`flatMapLatest` 会取消上一轮。

```kotlin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.muc.network.retry.RetryRequestImpl
import org.muc.network.retry.Trigger
import org.muc.network.status.DataFlowResult

class UsersRepository(private val fetchUsers: suspend () -> List<User>) {
    private val trigger = Trigger()

    val users: Flow<DataFlowResult<List<User>>> =
        RetryRequestImpl.refreshableRequest(
            // 将实际工作放在 flow 内，异常才由内部 catch 处理
            request = { flow { emit(fetchUsers()) } },
            trigger = trigger,
        )

    suspend fun refresh() = trigger.retry()
}
```

收集时通常得到 Loading → Success / Empty / Fail；`refreshableRequest()` 自身不做自动网络重试。若需要默认自动重试，将 `request` 改为 `{ ApiRequestImpl.request { fetchUsers() } }`，并 import `org.muc.network.retry.ApiRequestImpl`。

```kotlin
import kotlinx.coroutines.flow.collect
import org.muc.network.status.DataFlowEmpty
import org.muc.network.status.DataFlowFail
import org.muc.network.status.DataFlowLoading
import org.muc.network.status.DataFlowSuccess
import org.muc.network.status.Uninitialized

suspend fun collectUsers(repository: UsersRepository) {
    repository.users.collect { state ->
        when (state) {
            Uninitialized -> Unit
            is DataFlowLoading -> println("加载中")
            is DataFlowSuccess -> println(state())
            is DataFlowEmpty -> println("空列表")
            is DataFlowFail -> println(state.error?.message)
        }
    }
}
```

收集函数不会自行结束；在 `viewModelScope`、生命周期协程或其他受控 scope 中调用。返回流是冷流，多次收集会分别请求；需要共享结果时由使用方 `stateIn` / `shareIn`。`Trigger` 的 `replay=0`，无人收集时发出的刷新不会保留。

| API | 行为 |
| --- | --- |
| `ApiRequestImpl.request { T }` | 冷 `Flow<T>`，IO 调度，默认自动重试，最终异常向收集方传播；接口 `ApiRequest` 声明为 `Flow<T?>` |
| `ApiRequestImpl.reRequest(request = { T })` | 自动重试 + Loading/Empty/Fail 包装 + 内部 Trigger |
| `RetryRequestImpl.refreshableRequest(request, trigger)` | 外部可控制刷新；不自动加 `.retry()` |
| `refreshableRequest(..., v2r)` / `reRequest(..., v2r)` | 用自定义转换生成 `DataFlowResult<R>` |
| `Trigger.retry()` | 挂起触发刷新 |
| `DataFlowResult.retry()` / `retry(scope)` | 有 trigger 时触发刷新；无 trigger 时不操作 |

业务码转换的 lambda 类型是 `suspend T.(Trigger) -> DataFlowResult<R>`：**`this` 是原始响应，lambda 参数才是 Trigger**。

```kotlin
import kotlinx.coroutines.flow.Flow
import org.muc.network.retry.ApiRequestImpl
import org.muc.network.status.DataFlowFail
import org.muc.network.status.DataFlowResult
import org.muc.network.status.DataFlowSuccess

data class UserResponse(val code: Int, val message: String, val users: List<User>)

fun usersWithBusinessCode(fetch: suspend () -> UserResponse): Flow<DataFlowResult<List<User>>> =
    ApiRequestImpl.reRequest(
        request = { fetch() },
        v2r = { trigger ->
            if (code == 0) DataFlowSuccess(users, trigger)
            else DataFlowFail(message, trigger)
        },
    )
```

自定义转换不会自动将空列表转为空态；需要时在 `v2r` 显式返回 `DataFlowEmpty(trigger)`。

## 状态与重试边界

| `DataFlowResult` 状态 | `complete` | `shouldLoad` |
| --- | --- | --- |
| `Uninitialized` | `false` | `true` |
| `DataFlowLoading(trigger)` | `false` | `false` |
| `DataFlowSuccess(value, trigger)` | `true` | `false` |
| `DataFlowEmpty(trigger)` | `true` | `false` |
| `DataFlowFail(error, trigger)` | `true` | `true` |

取值用 `state()` 或 `org.muc.network.status.data`。`map` 保留流状态及 trigger；`asResult(transform)` 只将成功/失败映射为一次性结果，其余状态变为空态。还有 `onSuccess`、`onEmpty`、`onSuccessOrEmpty`、`onFail`、`onLoading`、`onComplete`。

`Flow<T?>.asDataStatusResult()` 会发 Loading 后映射状态，并把上游 `NullPointerException` 视为空态、其他异常视为失败。其 `value` 参数当前未使用，传入 `getValue` 的重载会执行回调但不会把结果作为缓存值发出。`Flow<Pair<Trigger, T?>>.asDataStatusResult(tigger)` 的参数名确实拼为 `tigger`；异常分支当前没有保留 trigger。`T?.asDataFlowResult(trigger)` 可单独把值转为状态。

默认重试扩展是 `org.muc.network.retry.retry`：条件为 `attempt <= 10 && cause !is JsonConvertException`。`attempt` 从 0 开始，故当前最多 **11 次重试、共 12 次尝试**，每次随机等待 1000～5000 ms。它不区分 HTTP 4xx、连接错误或业务异常，没有可配置次数/退避参数；`JsonConvertException` 不重试。涉及提交订单、支付等有副作用的请求应由使用方采用合适的幂等与重试策略，或选择不套用此扩展的请求流。

异常处理限制：

- `refreshableRequest` 的 `catch` 包在返回的 Flow 上，`request()` 在创建这个 Flow 时直接抛出的异常不在其捕获范围内；请像示例一样把挂起工作放进 `flow {}`。
- `NullPointerException` 被映射为空态，可能掩盖程序错误；业务失败请显式生成 `DataFlowFail`。
- `runCatching*AsDataResult` 在代码中也捕获 `CancellationException` 并尝试转为 `DataFail`，不要假定这些辅助方法总是按标准方式重新抛出取消。取消语义严格的场景应在业务边界明确处理；挂起版外围 `withContext` 仍受调用协程取消约束。
- Flow 的 `catch` 不捕获下游收集回调错误。HTTP 状态与业务码不会自动检查；是否对非 2xx 抛错由使用方的 Ktor 配置/请求函数决定。模块不定义统一业务错误码。

## Ktor 调试插件

使用方创建和关闭自己的 `HttpClient`。Android 最小示例读取文本，不依赖 JSON ContentNegotiation：

```kotlin
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import org.muc.network.curlplugin.curlLoggerPlugin
import org.muc.network.curlplugin.history.InMemoryHistoryStore

suspend fun debugRequest(url: String, debug: Boolean) {
    val history = InMemoryHistoryStore(capacity = 99)
    val client = HttpClient(OkHttp) {
        install(curlLoggerPlugin(
            enableLog = { debug },
            historyStore = history,
            onServerTime = { dateHeader, durationMs ->
                println("服务器 Date=$dateHeader，耗时=$durationMs ms")
            },
        ))
    }
    try {
        println(client.get(url).bodyAsText())
        println("历史条数=${history.entries.value.size}")
    } finally {
        client.close()
    }
}
```

| 参数 | 默认值 | 实际行为 |
| --- | --- | --- |
| `enableLog: () -> Boolean` | `{ false }` | 请求/响应阶段分别读取；打印请求头、body、响应正文 |
| `historyStore: HistoryStore?` | `null` | 日志开启且响应能关联请求属性时才追加记录，单独传 store 不会打开记录 |
| `onServerTime: ((String, Long) -> Unit)?` | `null` | 有 Date 头且耗时优于历史最小值时回调；只提供原始头和耗时，不直接校准时钟 |

插件当前没有网络失败 hook；未收到响应的请求不一定留下历史，`shortError` 在插件创建的条目中固定为 `null`。`minResponseTime` 是文件级共享变量，多个 client/plugin 实例共用，不是每个请求必回调。日志与历史保存完整响应文本，没有脱敏、正文大小限制或摘要截断；敏感头与大响应需由使用方控制开关和用途。

cURL 文本为调试近似值：通用 `OutgoingContent` / multipart 字段不保证保留真实字节，换行也没有 shell 行续接符。应在调试工具中检查请求内容，不能把它作为可直接执行、完全等价且已安全转义的脚本。

## 历史存储与序列化

`HistoryStore` 在 `org.muc.network.curlplugin.history`：`entries: StateFlow<List<HistoryEntry>>`、`append(entry)`、`update(id, transform)`、`clear()`。`InMemoryHistoryStore(capacity = 99)` 用锁保护内存列表，超出容量时淘汰最旧条目，`capacity <= 0` 不保存，进程重启后清空。

`HttpHistoryEntry` 包含 `id`、`timestampEpochMs`、`method`、`url`、`curl`、`responseBodyString`、`durationMs`、`httpCode`、`shortError`。`isSuccess` 仅检查 HTTP 为 2xx 且 `shortError` 为空，与业务响应 code 无关。

serializer 均位于 `org.muc.network.serializer`：

| Serializer | 输入/输出规则 |
| --- | --- |
| `IntAsBooleanSerializer` | 写为 1/0；读取任意非 0 Int 为 true |
| `StringAsBooleanSerializer` | 默认写 Y/N；读取仅与 `trueString` 忽略大小写相等时为 true；`trueString/falseString` 是全局可变配置 |
| `ColorSerializer` | 写为 `#AARRGGBB`；读支持 `#RGB/#ARGB/#RRGGBB/#AARRGGBB`，无 `#` 时按十进制 ULong 解析，错误返回 `Color.Gray` |
| `LocalDateStringSerializer` | `yyyy-MM-dd` |
| `LocalDateLongSerializer` | 当前系统时区当天开始的毫秒时间戳；读取 10 位数字按秒处理 |
| `LocalDateTimeStringSerializer` | `yyyy-MM-dd HH:mm:ss` |
| `LocalDateTimeLongSerializer` | 当前系统时区的毫秒时间戳；读取 10 位数字按秒处理 |

Long serializer 在单例初始化时保存系统时区；运行期间更改系统时区不会自动更新该对象的时区。日期格式错误会抛出异常。Color 输出只对最后一个拼接片段调用大写转换，因此不能要求全部十六进制字母为大写。

```kotlin
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.muc.network.serializer.LocalDateStringSerializer
import org.muc.network.serializer.StringAsBooleanSerializer

@Serializable
data class Profile(
    val name: String,
    @Serializable(with = LocalDateStringSerializer::class)
    val birthday: LocalDate,
    @Serializable(with = StringAsBooleanSerializer::class)
    val enabled: Boolean,
)
```

其他工具：`ColorSerializer.hexStrToColor()` / `colorToHexStr()`、`Int.toHexColor()`、`DayOfWeek.shortName`、`weekFullNames` / `weekShortNames`、`LocalDate.Companion.now()` / `LocalDateTime.Companion.now()`。`org.muc.network.di` 提供宽松 `json`、`nowMillis()`、字符串 JSON 编解码扩展和模块级 `ioScope`；不是配置好的网络客户端。

## 核对依据与验证

已阅读全部 13 个 Kotlin 源文件、模块构建脚本、版本目录与本地发布元数据。`shared` 未依赖本模块，仓库没有对应的完整网络调用示例，因此本文示例以真实签名重新编写。旧文档中 DataResult 的 trigger/retry、10 次重试、反置的 `v2r` 参数、响应摘要、无条件保存历史等描述已修正。

本次仅更新文档，完成静态 API/导入核对；未在本模块文档工作中执行真实网络请求或设备验证。仓库未提供本模块明确的许可证文件，旧 README 的 MIT 声明不能替代许可证核验。
