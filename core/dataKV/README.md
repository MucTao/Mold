# Mold DataKV

基于属性委托、kotlinx.serialization 和 DataStore 的键值存储。属性暴露的是 `DataKVDelegate<T>`，通过挂起方法读写；`dataCross()` 使用平台专用引擎。

本文按 2026-10-12 的源码、构建脚本及本地 Maven 元数据核对。示例对应当前源码，不代表旧版本二进制具有相同 API。

## 接入与平台

| 项目 | 当前配置 |
| --- | --- |
| Gradle 模块 / Kotlin 包 | `:core:dataKV` / `org.muc.datakv` |
| 配置中的发布坐标 | `com.github.MucTao.Mold:dataKV:2026.9.22` |
| 发布目录 | `F:/Android/WorkSpace/repo` |
| Android | minSdk 21、compileSdk 37、JVM target 11 |
| 构建工具 | Kotlin 2.4.10、AGP 9.3.1、Gradle wrapper 9.7.1 |
| 主要依赖 | DataStore 1.2.1、coroutines 1.11.0、serialization 1.11.0、datetime 0.8.0 |

`gradle/libs.versions.toml` 当前设置 `isOnlyAndroid = "true"`，所以默认仅配置 Android。只有该值为 `false` 且环境变量 `JITPACK != "true"` 时才配置 JVM、iosArm64、iosSimulatorArm64；没有 JS/Wasm 目标。它是版本目录配置，不是同名 Gradle 命令行属性。

| 目标 | `datakv()` | `dataCross()` |
| --- | --- | --- |
| Android | 应用私有 DataStore 文件 | 通过 `ShareProvider` 与 `ContentObserver` 共享 |
| JVM（启用目标后） | 用户主目录下的 DataStore 文件 | 当前为空实现，不持久化，读取返回默认值 |
| iOS（启用目标后） | Documents 下的 DataStore 文件 | App Group 容器中的 Preferences DataStore；当前没有变更通知实现 |

在 Mold 工程内直接使用：

```kotlin
// 使用方模块 build.gradle.kts；KMP 项目放入 commonMain.dependencies
implementation(project(":core:dataKV"))
```

在其他项目中，优先以源码模块接入，并同步该模块所需的版本目录、插件与仓库配置。若走 Maven，仓库需要 `google()`、`mavenCentral()` 和实际发布仓库。以下是当前脚本配置的坐标，使用前需验证产物：

```kotlin
// settings.gradle.kts 的 dependencyResolutionManagement.repositories
maven { url = uri("F:/Android/WorkSpace/repo") }

// 使用方 build.gradle.kts
implementation("com.github.MucTao.Mold:dataKV:2026.9.22")
```

本地目录确实存在该版本的 POM 和 `.module`，但其 Android `available-at` 指向 `Mold.core:dataKV-android:unspecified`，相对路径为 `../../dataKV-android/unspecified/dataKV-android-unspecified.module`，与实际 `repo/Mold/core/...` 目录不一致。**当前配置坐标不能视为已验证可解析的发布版本**；重新发布时需核对根元数据、平台坐标和实际 AAR 文件。未验证 JitPack 上同版本是否可用。

使用自定义 `@Serializable` 类型的项目应应用 Kotlin serialization 编译插件，并直接声明自己在源码中使用的 coroutines / serialization 依赖；本模块依赖多数声明为 `implementation`。

## Android 初始化

即使只用本地 `datakv()`，Android 路径实现也会访问 `DataKV.app.filesDir`，必须先提供 `Application`。本地存储可调用 `DataKV.setApp(this)`；共享存储需调用 `DataKV.init(this)`，它还会注册变更观察者。

```kotlin
import android.app.Application
import org.muc.datakv.di.DataKV

class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DataKV.init(this) // 本地 + 默认 authority/table 的共享引擎
        // 只用本地存储时，也可改为 DataKV.setApp(this)
    }
}
```

在宿主 Manifest 中指定 Application。提供共享数据的应用还需要注册 Provider：

```xml
<application android:name=".MyApp">
    <provider
        android:name="org.muc.datakv.ShareProvider"
        android:authorities="org.muc.content.provider.ShareProvider"
        android:exported="true"
        android:process=":MoldShareProvider" />
</application>
```

模块中的 Manifest 当前放在 `src/androidMain/kotlin/AndroidManifest.xml`，构建脚本没有配置该非标准位置，不能依赖它自动合并；仓库示例在宿主 `androidApp/src/main/AndroidManifest.xml` 中显式注册。

共享数据由一个应用提供 Provider，其他应用调用 `DataKV.init()` 连接同一 authority/table，并使用相同 key、类型和序列化结构；不要在多个已安装应用中注册相同 authority。Provider 未实现访问权限校验，上述 `exported="true"` 配置会向其他应用开放数据；需要访问控制时，由宿主配置适当权限。

`init(app, authority, table)` 默认值分别是 `org.muc.content.provider.ShareProvider`、`MoldCP`。自定义时要同时匹配 Manifest 和每个进程中的 `ShareProvider.AUTHORITY/TABLE`，并在 URI matcher、ContentResolver 首次使用前完成初始化。独立 Provider 进程只在 `onCreate()` 调用 `setApp()`，不会自动同步主进程修改过的静态配置，因此建议先沿用默认配置；自定义配置必须验证提供端进程实际匹配的 URI。

## 最小读写示例

声明属性请使用 `val`，属性本身是只读委托，读写目标数据通过 `getValue()` / `setValue {}` 完成。`value` 也是只读的阻塞访问器，没有 `value = ...` API。

```kotlin
import org.muc.datakv.IDataKVOwner
import org.muc.datakv.datakv
import kotlin.time.Duration.Companion.minutes

class SettingsStore : IDataKVOwner {
    override val storeName = "settings"
    val userName by datakv("guest")
    val loginCount by datakv(0)
    val temporaryMessage by datakv("")
}

suspend fun useSettings(store: SettingsStore) {
    println(store.userName.getValue()) // 首次安装时为 guest
    store.userName.setValue { "Alice" }
    store.loginCount.setValue { old -> old + 1 }
    store.temporaryMessage.setValue(5.minutes) { "欢迎回来" }
    println(store.loginCount.getValue())
}
```

自定义类型需可序列化；委托工厂通过 `serializer<T>()` 获取 serializer：

```kotlin
import kotlinx.serialization.Serializable
import org.muc.datakv.IDataKVOwner
import org.muc.datakv.datakv

@Serializable
data class UserProfile(val id: String = "", val name: String = "")

class UserStore : IDataKVOwner {
    override val storeName = "user"
    val profile by datakv(UserProfile())
}
```

响应式收集由使用方管理生命周期；下面函数持续收集直到调用协程被取消：

```kotlin
import kotlinx.coroutines.flow.collect

suspend fun observeSettings(store: SettingsStore) {
    store.userName.flow.collect { name -> println(name) }
}
```

Android 共享属性只需换工厂函数：

```kotlin
import org.muc.datakv.IDataKVOwner
import org.muc.datakv.dataCross

class SharedSettings : IDataKVOwner {
    override val storeName = "sharedSettings"
    val message by dataCross("") // 共享 key 为 sharedSettings_message
}
```

共享委托在创建后异步加载，`flow` 初始值是 `defaultValue`；需要本次读取的实际值时调用 `getValue()`，不要把刚创建时的 `StateFlow.value` 视为已加载的数据。

## API 与存储规则

| API | 行为 |
| --- | --- |
| `IDataKVOwner.storeName: String?` | 默认 `null`；用于命名空间，不自动包含类名 |
| `datakv(default, cross = false)` | 本地存储；`cross=true` 等同 `dataCross(default)` |
| `dataCross(default)` | 使用 `createDataEngine()` 的平台实现 |
| `DataKVDelegate.defaultValue` | 缺失/过期时使用的默认值 |
| `getValue(): V` | 挂起读取 |
| `value: V` | `runBlocking { getValue() }`，会阻塞当前线程 |
| `flow: Flow<V>` | 本地引擎为 DataStore 映射流；共享引擎具体实现为 `StateFlow` |
| `setValue(expireTime: Long = 0L, block: (V) -> V): V` | 基于旧值写入，返回写入结果；时间戳单位为毫秒 |
| `setValue(duration: Duration, block)` | 正数为相对 TTL；零或负数表示永不过期 |
| `setValue(dateTime: LocalDateTime, block)` | 按当前系统时区换算绝对过期时间 |
| `expireTimeFlow: StateFlow<Long>` / `expireTime` | 过期时间戳，初始为 `0L` |
| `expireTimeDurationFlow: Flow<Duration>` | 剩余时间流；永不过期和已过期都输出 `Duration.ZERO` |
| `clear()` | 清除当前 key；本地清理异步执行 |

本地文件名由属性名决定：`storeName == null` 时为 `<属性名>.json`，否则为 `<storeName>/<属性名>.json`。Android 根目录为 `filesDir`；JVM 根目录为 `System.getProperty("user.home")`。iOS 路径函数额外追加 `.json`，因此当前本地文件实际形如 `Documents/settings/userName.json.json`。不要据此手动迁移或删除文件，升级存储命名应设计迁移。

共享 key 为 `<属性名>` 或 `<storeName>_<属性名>`。不同宿主类若使用相同 `storeName` 与属性名，会共享同一数据；同一 key/文件不能声明成不同泛型类型。修改属性名、命名空间或 serializer 结构都可能影响历史数据。

默认持久化结构为 `ExpirableData<T>(data: T? = null, expireTime: Long = 0L)`。JSON 实例 `org.muc.datakv.di.json` 启用 `prettyPrint`、`isLenient`、`ignoreUnknownKeys`、`coerceInputValues`、`encodeDefaults`、`explicitNulls`、结构化 Map key 和特殊浮点值；这些设置不保证任何损坏数据都能解析。

高级扩展入口包括 `DataKVProperty`、`DataStoreKVProperty`、`DataContentKVProperty`、`DataContentEngine` 和 `DataStoreCache.createExpirableDataStore()`。`DataContentEngine` 需实现 `put`、`delete`、`get` 以及 `valueChangeKeyFlow`；写入成功后应发出 key 通知，才能让共享委托更新。

## 线程、错误与当前限制

- 本地与共享委托的 `setValue()` 切换到 `Dispatchers.IO`。Android 共享引擎的 `get()` / `delete()` 内部直接调用同步 `ContentResolver`，虽有挂起签名，`getValue()` 仍应在后台执行。避免在主线程使用 `value`；共享 `clear()` 也可能阻塞调用线程。
- `ioScope` 是模块级 `Dispatchers.IO + SupervisorJob()`，用于定时清理和共享观察；没有关闭/释放 API。共享委托每创建一个实例都会注册长期收集任务，适合复用应用级仓库，避免不断创建临时宿主。Android `init()` 没有防重复注册或注销观察者的接口，观察者注册失败被 `runCatching` 包装后未向外报告。
- 本地 DataStore 读写和 JSON 解码异常会传播，没有通用“失败即默认值”兜底，也没有 corruption handler。调用方应捕获所需的 I/O / 序列化异常并明确恢复策略。Android 共享 `get()` 捕获失败并记录日志、返回默认值；共享 `put()` 返回传入值，未检查 Provider 返回的更新行数，所以返回值不能证明持久化成功。iOS 共享解码错误会传播。
- 本地 `setValue { old -> ... }` 在 DataStore 的 `updateData` 内执行；当前检查的是**本次传入**的过期时间，未先验证旧数据是否已过期。共享 `setValue` 使用内存 `flow.value` 计算新值，不提供跨进程原子读改写，不能用来实现可靠的跨应用自增。
- TTL 当前存在定时清理限制：本地重新写入“永不过期”值不会取消之前的清理任务；Android 共享引擎全局只有一个 `clearJob`，不同 key 的 TTL 会相互取消，改写为永不过期也不会取消旧任务。不能将其当作严格的多 key 到期调度器；重要的有效期应由业务同时保存并在使用前校验。
- iOS 共享使用前需在相关 Xcode Target 开启同一 App Group，并调用 `org.muc.datakv.di.DataKV.init("group.<你的标识>")`。当前 `valueChangeKeyFlow` 从未发射，写入/删除不会自动刷新共享委托 `flow`，也没有跨应用观察与定时 TTL 清理；需主动 `getValue()`，过期在读取时处理。容器不可用时写入可能直接返回传入值而不落盘。
- JVM `dataCross` 不具备共享功能；Android 本地文件引擎也没有使用多进程 DataStore，跨进程场景应选择经过验证的共享引擎。

## 核对依据与验证

已阅读本模块全部 `src` 文件、构建脚本，以及 `shared/.../MainViewModel.kt`、`shared/src/androidMain/.../Platform.android.kt` 和宿主 Manifest 的调用方式。仓库示例展示了本地读写、倒计时、共享属性和 Compose 收集。本文对照源码修正了旧文档的 `var ... by datakv`、可写 `value`、Android 本地无需初始化、iOS 无共享实现、所有错误自动兜底等不准确描述。

本次变更仅涉及文档；源码/API 已静态交叉核对。模块编译、设备上的持久化、跨应用观察和 iOS App Group 行为需在目标工程验证。仓库未提供本模块明确的许可证文件，不能根据旧 README 的 MIT 文字推断授权。
