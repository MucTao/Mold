# Mold EventBus

基于 `MutableSharedFlow` 的进程内事件总线，支持按类型订阅、调度器选择、内存粘性缓存、发送统计和熔断。事件必须实现空接口 `org.muc.eventbus.event.AppEvent`；发送方与接收方必须使用同一个 `EventBus` 实例。

本文按 2026-10-12 的源码、构建脚本及本地 Maven 元数据核对。

## 接入与平台

| 项目 | 当前配置 |
| --- | --- |
| Gradle 模块 / Kotlin 包 | `:core:eventBus` / `org.muc.eventbus` |
| 配置中的发布坐标 | `com.github.MucTao.Mold:eventBus:2026.9.22` |
| 发布目录 | `F:/Android/WorkSpace/repo` |
| Android | minSdk 21、compileSdk 37、JVM target 11 |
| 构建工具 | Kotlin 2.4.10、AGP 9.3.1、Gradle wrapper 9.7.1 |
| 主要依赖 | Compose runtime 1.11.1、lifecycle-runtime-compose 2.11.0、atomicfu 0.33.0、kotlin-logging 8.0.4 |

版本目录 `gradle/libs.versions.toml` 当前设置 `isOnlyAndroid = "true"`，默认仅配置 Android。只有该值为 `false` 且环境变量 `JITPACK != "true"` 时才配置 JVM、iosArm64、iosSimulatorArm64；没有 JS/Wasm 目标。`isOnlyAndroid` 来自版本目录，不是同名 Gradle 命令行属性。

在 Mold 内接入：

```kotlin
// 使用方 build.gradle.kts；KMP 项目放入 commonMain.dependencies
implementation(project(":core:eventBus"))
```

其他项目可引入源码模块，并同步版本目录、插件与仓库配置；Maven 接入先核验发布产物：

```kotlin
// settings.gradle.kts 的 dependencyResolutionManagement.repositories
maven { url = uri("F:/Android/WorkSpace/repo") }

// 使用方 build.gradle.kts
implementation("com.github.MucTao.Mold:eventBus:2026.9.22")
```

本地目录存在该坐标的 POM 和 `.module`，但 Android `available-at` 为 `Mold.core:eventBus-android:unspecified`，相对 URL 是 `../../eventBus-android/unspecified/eventBus-android-unspecified.module`，与实际 `repo/Mold/core/...` 目录不一致。**配置坐标尚不能视为已验证可解析的发布版本**；使用前核对/修正根元数据、平台产物和实际依赖解析。未验证 JitPack 上同版本是否可用。

仓库还需要 `google()`、`mavenCentral()`。使用方若 import 协程/Compose API，应直接声明其依赖；本模块目前借助 Compose/lifecycle 的传递依赖获取协程，没有显式声明 `kotlinx-coroutines-core`。JVM 使用 Main 调度器需要安装对应实现，例如 Swing 项目的 `kotlinx-coroutines-swing`；应在目标平台验证调度器可用性。

## 定义、初始化与使用

事件可用普通 data class，也可组织为实现 `AppEvent` 的 sealed interface。不要定义一个与 SDK 同名但未实现 SDK 接口的 `sealed class AppEvent`。

```kotlin
import org.muc.eventbus.event.AppEvent
import org.muc.eventbus.event.core.EventBus

sealed interface AccountEvent : AppEvent {
    data class LoggedIn(val userId: String) : AccountEvent
    data object LoggedOut : AccountEvent
}

// 在 Application / DI 容器中共享此实例
val appEventBus = EventBus().also { it.initialize(enableMonitoring = false) }
```

`initialize()` 启动熔断自动恢复，可选择每 30 秒监控日志；发送和订阅本身不要求先 initialize。它有简单防重复标记，但没有线程同步和释放接口，因此应在应用初始化路径顺序调用一次，不要为每个页面创建并初始化新总线。

下面封装显示发送与订阅的真实签名。传入 `viewModelScope` 等受控 scope，订阅返回的 `Job` 也可单独取消：

```kotlin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.muc.eventbus.event.Priority
import org.muc.eventbus.event.core.EventBus

class AccountEvents(private val bus: EventBus) {
    fun observe(scope: CoroutineScope, onUser: (String) -> Unit): Job =
        bus.subscribe<AccountEvent.LoggedIn>(
            scope = scope,
            priority = Priority.CRITICAL, // 在 Main 调度器回调
        ) { event ->
            onUser(event.userId)
        }

    fun publish(scope: CoroutineScope, userId: String): Job = scope.launch {
        val accepted = bus.send(AccountEvent.LoggedIn(userId))
        println("发送结果=$accepted")
    }
}
```

`subscribe()` 通过 `scope.launch` 异步开始，刚调用返回时订阅不一定已建立。普通事件不会重放，首次事件需在订阅已运行后发送；需要恢复最近状态时可选择下面的粘性缓存。`send()` 返回 `true` 只表示 `tryEmit` 成功，不表示任何订阅者收到或完成处理。

## 粘性事件

```kotlin
import kotlinx.coroutines.CoroutineScope
import org.muc.eventbus.event.core.EventBus
import org.muc.eventbus.utils.sendStackEvent

suspend fun saveLoginEvent(bus: EventBus, userId: String) {
    bus.sendStackEvent(AccountEvent.LoggedIn(userId))
    // 等价：bus.send(AccountEvent.LoggedIn(userId), cacheable = true)
}

fun restoreLoginEvent(bus: EventBus, scope: CoroutineScope) {
    bus.subscribeSticky<AccountEvent.LoggedIn>(scope) { event ->
        println("最近或新登录用户=${event.userId}")
    }
}
```

缓存按事件的**具体运行时类型**保存，每类型最多 5 条；`getCachedEvent<T>()` 只返回最后一条。它使用精确 `T::class` 查缓存，而普通订阅使用 `filterIsInstance<T>()`，因此订阅父接口能接收子类的实时事件，但不会从父接口缓存里恢复子类事件。

`subscribeSticky()` 返回 `Unit`，内部启动“读缓存”和“实时订阅”两个协程；缓存和新事件的回调可能并发、重复或顺序交错，不保证原子衔接或严格一次投递。它没有 priority 参数：缓存回调沿用传入 scope，实时回调使用默认 IO 调度器。取消整个 scope 才能统一停止这两个任务。缓存只在当前总线内存中存在，进程重启后清空；需要持久化状态请使用存储方案。

## Compose 使用

```kotlin
import androidx.compose.runtime.Composable
import org.muc.eventbus.event.Priority
import org.muc.eventbus.event.core.EventBus
import org.muc.eventbus.utils.EventBusCollector

@Composable
fun AccountEventObserver(bus: EventBus, onUser: (String) -> Unit) {
    bus.EventBusCollector<AccountEvent.LoggedIn>(priority = Priority.CRITICAL) { event ->
        onUser(event.userId)
    }
}
```

`EventBusCollector` 与 `EventBusStickyCollector` 用 `LaunchedEffect(Unit)` 建立订阅，离开组合时会取消。它们没有 `LifecycleOwner` / STARTED 自动启停 API；留在组合但进入后台时不会因此暂停。effect 的 key 固定为 `Unit`，更换总线实例、priority 或回调捕获值不会自动重启/更新订阅。需要响应这些变化时，可由使用方用合适的 `LaunchedEffect` key 和 `rememberUpdatedState` 编写收集逻辑；总线实例应保持稳定。

## API 速查

| `EventBus` 成员 | 行为 |
| --- | --- |
| `initialize(enableMonitoring: Boolean = false)` | 启动熔断恢复和可选监控 |
| `send(event, priority = NORMAL, usePool = false, cacheable = false): Boolean` | 挂起发送；通常保持 `usePool=false` |
| `subscribe<T>(scope, priority = NORMAL, onEvent): Job` | 按类型过滤，订阅工作在所选调度器执行 |
| `subscribeSticky<T>(scope, onEvent)` | 缓存最近一条 + 实时订阅，返回 Unit |
| `getCachedEvent<T>(): T?` | 挂起读取精确类型的最后一条缓存 |
| `clearCache()` | 挂起清空全部缓存；不会通知订阅者 |
| `events: SharedFlow<AppEvent>` | 实时原始事件流；`replay=0` |
| `getStats(): UltimateStats` | 挂起读取统计快照 |

`Priority` 位于 `org.muc.eventbus.event`，调度器映射如下。发送方和订阅方分别选择调度器，发送时的 priority 不会附着到事件，也不会覆盖订阅回调的线程。

| Priority | level | 对应调度器 |
| --- | --- | --- |
| `CRITICAL` | 4 | `Dispatchers.Main.limitedParallelism(1)` |
| `HIGH` | 3 | `Dispatchers.IO.limitedParallelism(4)` |
| `NORMAL` | 2 | `Dispatchers.IO.limitedParallelism(8)` |
| `LOW` | 1 | `Dispatchers.IO.limitedParallelism(2)` |
| `BACKGROUND` | 0 | `Dispatchers.IO.limitedParallelism(1)` |

priority 不实现高优事件抢占、排序或“必须立刻处理”。`EventBus` 没有接收调度器/熔断参数的构造器，也没有 `init(dispatchers)` API。

所有扩展位于 `org.muc.eventbus.utils`：

| 扩展 | 默认值与返回 |
| --- | --- |
| `sendAll(events: List<AppEvent>, priority)` | 依次调用 send，返回 Unit，忽略每次发送结果 |
| `sendStackEvent(event, priority, usePool)` | 缓存发送；拼写确实是 Stack；返回 Unit |
| `debounceEvents(timeout)` | 默认 300 ms，安静窗口后发出最近事件 |
| `throttleEvents(timeout)` | 默认 1000 ms，实际为 `sample` 周期采样 |
| `monitor(scope, interval)` | 默认 30 秒打印统计，返回 Unit，随 scope 取消 |
| `trackEvents<T>(scope, onEvent)` | 记录处理耗时，超过 100 ms 记日志；返回 Unit |
| `EventBusCollector<T>(priority, onEvent)` | Compose 普通订阅 |
| `EventBusStickyCollector<T>(onEvent)` | Compose 粘性订阅 |

防抖和采样默认作用于所有类型混合的 `events`；需要每类型独立处理时由调用方先过滤再使用 Flow 操作符。`sendAll` 是顺序发送，不是批处理事务；防抖会丢弃窗口内较早的事件，不会合并为事件列表。

## 交付语义、错误与当前限制

- 只有进程内通信，没有 IPC、多进程广播、持久队列或消息确认。`MutableSharedFlow` 配置为 `replay=0`、`extraBufferCapacity=1024`、`DROP_OLDEST`：无人订阅时普通事件立即丢失；慢订阅者落后过多时旧事件可能被淘汰。`send=true` 不保证可靠送达，也不能据此推断业务处理成功。
- `subscribe` 的 `.catch` 位于 `.collect { onEvent(it) }` 之前，不能捕获 `onEvent` 抛出的异常。回调错误会结束当前订阅，并按父 scope 的规则影响其他任务。需要持续订阅时在回调内部处理业务异常；模块的 `trackEvents` 可捕获回调 `Exception`，但也会捕获取消异常，取消语义严格时应自定义处理。
- `send` 的发送主体捕获 `Exception`、记录日志并返回 false，也会捕获该路径上的 `CancellationException`；缓存步骤位于 try 之前，不能承诺 send 完全不抛异常。UI 回调不要依赖默认 IO 线程，普通订阅可用 CRITICAL，或显式切到 Main；粘性订阅要处理两个不同线程的回调。
- 熔断默认阈值 5 次发送失败、超时 5000 ms、半开成功 3 次后复位；监测的是发送失败，**不监测订阅者处理失败或 SharedFlow 淘汰事件**。`initialize()` 才启动自动恢复；如果没有调用它而进入 OPEN，当前 EventBus 没有公开手动复位入口。
- `initialize()` 的自动恢复及内部监控创建独立 IO scope，没有停止接口，建议仅用于应用寿命的单例。页面级外部监控可用 `monitor(scope)` 并在退出时取消 scope。
- 保持 `usePool=false`。当前池按所有 `AppEvent` 共用，命中时不会更新成这次传入的事件数据；发送后还会立即 `reset()` 并归还实现 `Resettable` 的对象，早于异步订阅者处理，缓存也可能引用同一个已重置对象。因此对象池模式可能发送错误类型/旧数据，不适合承诺消息内容正确的业务流程。

## 统计与底层组件

`UltimateStats` 包含 `totalEvents`、`droppedEvents`、`bufferSize`、`cacheSize`、`circuitBreakerState`、`poolStats`、`eventStats`。耗时单位为毫秒。

统计字段不能当作消息交付指标：`bufferSize` 实际取 `_events.replayCache.size`，在 `replay=0` 时通常为 0，不是缓冲队列水位；`droppedEvents` 未覆盖 `DROP_OLDEST` 或无人订阅丢失；外层 `totalEvents` 与 `eventStats.totalEvents` 的统计入口不同，熔断拒绝事件只计入后者。`cacheSize` 是类型数量，不是缓存事件总条数。统计快照中的缓存大小读取也没有持有缓存锁。

`org.muc.eventbus.event.core` 还公开：

- `CircuitBreaker(failureThreshold = 5, timeout = 5000L, halfOpenMaxAttempts = 3)`：`state`、`isOpen()`、`recordFailure()`、`recordSuccess()`、`tryReset()`、`reset()`、`startAutoRecovery(scope)`。单独构造的实例不会配置 EventBus 内部熔断器。
- `EventPool<T>(maxSize = 100)`：挂起 `acquire(block)`、`release(event)`、`getStats()`；`Resettable.reset()` 会在归还时调用。
- `EventStats`：挂起 `recordEvent(name, success, duration)`、`getStats()`；快照包含计数、累计/平均耗时、按事件名计数与 uptime。

## 核对依据与验证

已阅读全部 7 个 Kotlin 源文件、构建脚本、版本目录、`shared/.../MainViewModel.kt` 调用示例及本地发布元数据。示例工程展示普通订阅、Compose 收集和粘性恢复。本文修正了旧文档中的同名事件类、跨进程通信、LifecycleOwner 订阅、回调异常自动恢复、缓冲水位和可靠投递等不准确描述。

本次仅更新文档，完成静态签名/导入核对；未在本模块文档工作中执行设备事件投递或并发压力测试。仓库没有针对本模块的许可证说明；根目录许可证文件注明的是 FaceAISDK demo，不应据此推断 Mold EventBus 的授权。
