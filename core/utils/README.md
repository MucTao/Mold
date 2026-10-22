# Mold Utils

提供时间处理、常量和 Android 系统工具。本文按当前 `src` 与构建脚本整理，接口以源码为准；旧版发布产物可能不含新增接口。

## 接入与平台

| 项目 | 当前配置 |
| --- | --- |
| 源码模块 | `:core:utils` |
| 配置发布坐标 | `com.github.MucTao.Mold:utils:2026.9.22` |
| 发布仓库 | `F:/Android/WorkSpace/repo`（本机目录） |
| 编译配置 | Kotlin 2.4.10、AGP 9.3.1、compileSdk 37、minSdk 21、JVM target 11 |
| 默认目标 | `isOnlyAndroid=true`，只配置 Android |
| 可选目标 | 仅在 `isOnlyAndroid=false` 且 `JITPACK` 不为 `true` 时配置 JVM、iosArm64、iosSimulatorArm64；未验证可用 |

同工程直接使用：

```kotlin
dependencies {
    implementation(project(":core:utils"))
}
```

本地 Maven 配置示例，仓库路径替换为实际位置：

```kotlin
// settings.gradle.kts 的 dependencyResolutionManagement.repositories
maven { url = uri("F:/Android/WorkSpace/repo") }
google()
mavenCentral()

// 使用方模块 build.gradle.kts
dependencies {
    implementation("com.github.MucTao.Mold:utils:2026.9.22")
    // 使用方源码直接引用这些类型时显式声明依赖。
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
}
```

**本地元数据限制：**该版本的 POM/module 已存在，但 Android 变体指向 `Mold.core:utils-android:unspecified`，`available-at.url` 为 `../../utils-android/unspecified/utils-android-unspecified.module`，实际变体文件位于仓库的 `Mold/core/` 下，相对路径不一致。应先验证依赖解析，或使用源码模块；不能仅凭坐标存在就认定可用。跨工程迁移源码时也需迁移 `libs` 版本目录和插件配置。未核实远端 JitPack 发布状态。

`commonMain` 中大部分时间逻辑使用 kotlinx-datetime，但 `isUsingNetworkProvidedTime` 的 expect 只有 Android actual，JVM/iOS 缺失实现；`TimeConstants`、`MemoryConstants` 还引用 `androidx.annotation.IntDef`，需验证非 Android 编译依赖。因此当前源码不能直接宣称全平台可编译。全部 `androidMain` 系统工具只能从 Android 源集引用。

## Android 初始化

```kotlin
import android.app.Application
import org.muc.mold.utils.util.Utils

class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Utils.init(this)
    }
}
```

宿主 Manifest 的 application 配置 `android:name=".DemoApplication"`；已有 Application 时合并进现有 onCreate。

`Utils.init()` 保存 Application、注册 Activity 生命周期回调并预加载屏幕适配。同一 Application 重复调用直接返回。`Utils.app` 未初始化时尝试反射，失败抛 `NullPointerException("reflect failed.")`，应显式初始化。模块没有自动初始化的 `UtilsFileProvider`。`Utils.sp`、`UtilsActivityLifecycleImpl`、`FileHead` 是内部实现。

## 时间工具

时间戳以毫秒为单位，`getNowSeconds()` 为秒。默认时区为调用时的 `TimeZone.currentSystemDefault()`；解析返回 `Result`，格式参数是 `DateTimeFormat<T>`，不是 Java 格式字符串。

**成员扩展定义在 TimeUtils 对象内部，需逐项 import，或在 `with(TimeUtils)` 中调用。**

```kotlin
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import org.muc.mold.utils.util.TimeUtils
import org.muc.mold.utils.util.TimeUtils.asDate
import org.muc.mold.utils.util.TimeUtils.asDateMillis
import org.muc.mold.utils.util.TimeUtils.asDateTime
import org.muc.mold.utils.util.TimeUtils.asDateTimeString
import org.muc.mold.utils.util.TimeUtils.getFriendlyTimeSpanByNow

fun timeExample() {
    val zone = TimeZone.of("Asia/Shanghai")
    println(TimeUtils.getNowDateTimeString(zone))
    println(0L.asDateTimeString(zone)) // 1970-01-01 08:00:00
    val date = "2026-10-12".asDate().getOrThrow()
    println(TimeUtils.getChineseWeek(date)) // 星期一
    println("invalid".asDate().isFailure) // true
    val midnight = "2026-10-12".asDateMillis(zone, time = LocalTime(0, 0))
    println(midnight.getOrNull())
    println((TimeUtils.getNowMills() - 300_000L).asDateTime(zone)
        .getFriendlyTimeSpanByNow(zone))
}
```

| 用途 | API |
| --- | --- |
| 当前时间 | `getNowDateTime/getNowDate/getNowTime`、`getNowDateTimeString/getNowDateString/getNowTimeString`、`getNowMills/getNowSeconds` |
| 毫秒转换 | `Long.asDateTime/asDate/asTime`、`asDateTimeString/asDateString/asTimeString` |
| 解析 | `String.asDateTime/asDate/asTime`、`asDateTimeMillis/asDateMillis/asTimeMillis`，均返回 Result |
| 日历跨度 | `getDateTimePeriod`、`LocalDateTime.periodUntil`、`DateTimePeriod.toChinese` |
| 跨度文本 | `getFitTimeSpan(Long, Long): String`、`getFitTimeSpan(String, String): Result<String>`、`LocalDateTime.getFitTimeSpanByNow` |
| 友好时间 | `LocalDateTime.getFriendlyTimeSpanByNow` |
| 日期信息 | `getChineseWeek/getEnglishWeek/getChineseMonth/getEnglishMonth/isLeapYear` |
| 星座/生肖/节日 | `getConstellation/getChineseZodiac`、`LocalDate.getChineseFestival` |

当前行为与部分源码注释不同：

- `asDateMillis()` 默认补上**当前时间**，不是零点；零点需传 `LocalTime(0, 0)`。`asTimeMillis()` 默认补当前日期。
- `getDateTimePeriod()` 先排序两端，返回非负跨度，不保留方向；`getFitTimeSpanByNow()` 另行追加“前/后”。
- `getFriendlyTimeSpanByNow()` 对未来时间返回“刚刚”，大于等于 7 天返回完整日期时间。
- `getChineseFestival()` 只匹配公历固定日期，不计算春节、中秋等农历节日；生肖只按公历年份取模。
- `isUsingNetworkProvidedTime` 读写 `Settings.Global.AUTO_TIME`。设置受系统权限限制，源码的 WRITE_SETTINGS 注解不能保证普通 App 可写入。

自定义格式：

```kotlin
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.char
import org.muc.mold.utils.util.TimeUtils

val customFormat = LocalDateTime.Format {
    year(); char('/'); monthNumber(); char('/'); day()
    char(' '); hour(); char(':'); minute()
}
val label = TimeUtils.getNowDateTimeString(format = customFormat)
```

## Android 工具索引

包名均为 `org.muc.mold.utils.util`。除 ReflectUtils 为链式类外，对外工具主要为 object；属性按 Kotlin 属性使用，不要猜测 getXxx 方法名。

| 工具 | 主要入口/用途 |
| --- | --- |
| ActivityUtils | `topActivity/activityList`、`getActivityByContext/startActivity/finishActivity/finishToActivity/finishAllActivities` |
| AppUtils | `appPackageName/appName/appVersionName`、`getAppInfo`、安装/启动、前后台监听注册/注销 |
| AdaptScreenUtils | `adaptWidth/adaptHeight/closeAdapt/pt2Px/px2Pt`，修改 Resources 适配参数 |
| BarUtils | 状态栏/导航栏颜色、显隐、明暗、栏高度 |
| ScreenUtils | `screenWidth/screenHeight`、方向、`screenShot/getSleepDuration` |
| BrightnessUtils | `brightness/setBrightness/setWindowBrightness`、自动亮度 |
| KeyboardUtils | `showSoftInput/hideSoftInput/registerSoftInputChangedListener/unregisterSoftInputChangedListener` |
| ClipboardUtils | `copyText/text/addChangedListener/removeChangedListener` |
| LanguageUtils | `applyLanguage/applySystemLanguage/attachBaseContext` |
| MetaDataUtils | 读取 App/Activity/Service/Receiver Manifest metadata |
| IntentUtils | 安装/分享/拨号/拍照 Intent 构造，不代替权限申请 |
| PermissionUtils | `isGranted/getPermissions/isGrantedDrawOverlays/launchAppDetailsSettings`；**没有运行时权限请求 API** |
| NotificationUtils | 挂起 `notify/buildNotification`、`ChannelConfig`、取消通知 |
| NetworkUtils | `networkTypeFlow`、`wifiScanResultsFlow()`、`isConnected/isAvailableAsync/getIPAddressAsync`、DNS/Ping/Wi-Fi |
| DeviceUtils | `manufacturer/model/androidID/aBIs`、设备判断、`getUniqueDeviceId/snProvider` |
| PhoneUtils | `iMEI/iMSI/phoneType`、SIM 信息、`dial/call/sendSms` |
| ProcessUtils | `currentProcessName`（Result）、前台/后台进程查询/结束 |
| ServiceUtils | `startService/stopService`、运行状态/列表，不是前台服务封装 |
| FileUtils | 创建/复制/移动/删除/列举、大小/摘要 |
| FileIOUtils | Stream/Channel/Map、`writeFileFromString/readFile2String`，同步阻塞 |
| PathUtils | `internalAppFilesPath/internalAppCachePath` 等内部/外部路径属性 |
| SDCardUtils | 可移除存储、公共/私有目录、空间信息 |
| UriUtils | `file2Uri/filePath2Uri`、`Uri.toFile/getFileName/realPath` 成员扩展 |
| ZipUtils | 挂起 `zipFile/zipFiles/zipFilesWithStructure/unzipFile/unzipFileByPath/getFilesPath/getComment` |
| ResourceUtils | 名称查资源 ID、复制 assets/raw、`assets2String/raw2String` |
| ImageUtils | Bitmap 读取/变换/压缩/保存/相册，部分有 recycle 参数 |
| ConvertUtils | `dp2px/px2dp`、Bitmap/Drawable/流/字节/文件成员扩展、哈希/十六进制 |
| VideoUtils | 挂起 `getVideoFrame/getVideoThumbnail` |
| EncodeUtils | URL/Base64/HTML/二进制编解码 |
| EncryptUtils | MD5/SHA/HMAC、DES/3DES/AES/RSA/RC4，返回类型不统一 |
| RegexUtils | 手机/邮件/IP/日期等检查、匹配/替换及 Async 版本 |
| StringUtils | 十六进制/Base64/资源字符串/全半角 |
| NumberUtils | `format/float2Double/safeDecimalFormat`，没有随机数 API |
| ReflectUtils | `ReflectUtils.reflect(...)` 后链式 field/method/newInstance，部分有 Async 入口 |
| RomUtils | 厂商判断、`getRomInfo` |
| CrashUtils | `init` 注册全局异常处理器、OnCrashListener/CrashInfo |
| ThrowableUtils | `getFullStackTrace` |
| ThreadUtils | 线程池、Task/SimpleTask、executeByIo/executeByCpu、定时/取消、UI 调度 |
| ShellUtils | 挂起 `exec(): Result<CommandResult>`、`execStream/execStreamWithStderr` |
| CleanUtils | 清缓存/文件/数据库/SharedPreferences/应用数据，会删除内容 |
| FlashlightUtils | Camera1：`setFlashlightStatus/isFlashlightOn/destroy` |
| VibrateUtils | `vibrate`/`cancel` 在内部 IO 协程异步执行；回调重载可接收 `Result<Job>` |
| VolumeUtils | getVolume/getMaxVolume 返回 Result<Int>；挂起调整/静音/提示音 |

常量包为 `org.muc.mold.utils.constant`：TimeConstants 为毫秒（SEC=1000），CacheConstants 为秒（SEC=1），MemoryConstants 为 1024 进制字节，RegexConstants 为格式正则，PermissionConstants 为 Android 权限分组/展开规则。`PermissionConstants.getPermissions()` 支持 `ACTIVITY_RECOGNITION`，但该值未列入 `@PermissionGroup` 的 `@StringDef` 参数。

## 常用场景

### 文件读写与压缩

```kotlin
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.muc.mold.utils.util.FileIOUtils
import org.muc.mold.utils.util.Utils
import org.muc.mold.utils.util.ZipUtils

suspend fun writeAndZip(): Result<Unit> = withContext(Dispatchers.IO) {
    val text = File(Utils.app.filesDir, "example.txt")
    if (!FileIOUtils.writeFileFromString(text, "你好")) {
        Result.failure(IllegalStateException("写入失败"))
    } else {
        println(FileIOUtils.readFile2String(text, "UTF-8"))
        ZipUtils.zipFile(text, File(Utils.app.cacheDir, "example.zip"))
    }
}
```

FileIOUtils 写入通常返回 Boolean、读取失败通常返回 null，不能统一用 getOrThrow；ZipUtils 等改造过的入口返回 Result。writeFileFromIS 会关闭传入输入流。进度回调在读写线程执行，且用 available() 估算总量，不是严格文件传输进度。

### 网络观察与音量

```kotlin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.muc.mold.utils.util.NetworkUtils
import org.muc.mold.utils.util.VolumeUtils

fun observeNetwork(scope: CoroutineScope): Job = scope.launch {
    NetworkUtils.networkTypeFlow.collect { type -> println(type) }
}

suspend fun increaseVolume(): Result<Int> = VolumeUtils.volumeUp(delta = 1)
```

宿主声明 ACCESS_NETWORK_STATE。网络 Flow 首次发当前值，广播后约 1 秒防抖，取消收集时注销 receiver。页面使用绑定生命周期的 scope；联网探测另需 INTERNET。同步 isAvailable 的 DNS/Ping 会阻塞，优先 Async 入口。

### 分享文件的 FileProvider

模块没有自带 Provider。`UriUtils.file2Uri(file, authority)`/`filePath2Uri(path, authority)` 及默认 authority 的分享/安装工具需宿主配置 Provider。`IntentUtils` 的 `File`/路径重载没有 authority 参数，始终使用 `${applicationId}.utilcode.fileprovider`；若宿主使用自定义 authority，应先调用 `UriUtils.file2Uri(file, authority)`，再使用 `IntentUtils` 的 Uri 重载或自行构造 Intent：

```xml
<!-- AndroidManifest.xml，application 内 -->
<provider android:name="androidx.core.content.FileProvider"
    android:authorities="${applicationId}.utilcode.fileprovider"
    android:exported="false" android:grantUriPermissions="true">
    <meta-data android:name="android.support.FILE_PROVIDER_PATHS"
        android:resource="@xml/utils_file_paths" />
</provider>
```

```xml
<!-- res/xml/utils_file_paths.xml，只暴露业务实际使用目录 -->
<paths xmlns:android="http://schemas.android.com/apk/res/android">
    <files-path name="shared_files" path="shared/" />
    <cache-path name="shared_cache" path="shared/" />
</paths>
```

例如 `File(Utils.app.cacheDir, "shared/photo.png")`，文件需存在，Intent 按接收方需要添加 FLAG_GRANT_READ_URI_PERMISSION。

## 当前限制

- 返回约定混合 Result、Boolean、null、空串与异常；按实际签名处理，不应认为全部工具自动吞错或切线程。
- View 操作在主线程；screenShot 自行切 Main，部分 suspend API 自行切 IO；同步文件/图片/加密需宿主安排后台线程。
- 权限注解不申请权限。通知/相机/震动/电话/Wi-Fi/系统设置由宿主声明并授权；调用本库不授予系统特权。通知 builder 需设置有效小图标。
- `NetworkUtils.wifiScanResultsFlow()` 还要求 `ACCESS_WIFI_STATE`、`CHANGE_WIFI_STATE`、`ACCESS_COARSE_LOCATION`、`ACCESS_FINE_LOCATION`，并需要位置运行时授权；Wi-Fi 关闭时不会发值，开启时调用 `startScan()` 后立即读取系统扫描缓存且忽略启动结果，不能保证每次发射都是新扫描，仍受系统扫描节流/策略影响。
- `LanguageUtils` 的保存语言要在 Activity 创建时生效，需在 Activity 的 `attachBaseContext` 中调用 `LanguageUtils.attachBaseContext`；配置变化时按需调用 `applyLanguage(activity)`。
- `MetaDataUtils` 的四类读取入口返回 `Result<String>`；metadata bundle 缺失或组件查询抛出异常时会进入 `Result.failure`。源码直接调用 `get(key).toString()`，没有先校验 key 是否存在；使用方需自行明确缺失键的处理规则，不要把成功结果直接视为已配置该键。
- `IntentUtils.getCaptureIntent()` 对输出 URI 只授予读权限；相机写入 `content://` URI 时，调用方可能还需补 `FLAG_GRANT_WRITE_URI_PERMISSION`/`ClipData`，并自行确认相机应用可用。
- ThreadUtils.Task 默认成功/失败/取消回调投递主线程，可用 setDeliver 改变；任务单次提交，周期任务需取消。
- 前后台/剪贴板/键盘监听需对应注销。Utils.ActivityLifecycleCallbacks 类与方法均非 open，不能当作可重写回调接口。
- `AdaptScreenUtils.adaptWidth/adaptHeight/closeAdapt` 会修改传入及全局 Resources 的 `DisplayMetrics.xdpi`，属于全局适配副作用；`adaptHeight(includeNavBar = true)` 实际加的是状态栏高度，不是导航栏高度。
- `CleanUtils.cleanInternalFiles()` 会删除整个 `filesDir` 内容，`cleanInternalSp()` 会删除整个 `shared_prefs` 目录内容，`cleanAppUserData()` 直接请求系统清除全应用数据；这些入口都是同步调用。
- `CrashUtils.init()` 会替换进程级默认未捕获异常处理器；写入崩溃文件后先调用初始化时保存的原处理器，再调用 `OnCrashListener`。原处理器可能终止进程，因此 listener 不保证执行；多次初始化会继续覆盖默认处理器。
- FlashlightUtils 占用 Camera1，可能与 CameraX/人脸预览冲突；destroy 后未重置 lateinit 状态，重新开启可能用到已释放对象。
- VideoUtils.getVideoFrame 的 timeUs 是微秒；getVideoThumbnail 实际读取 embeddedPicture，无内嵌图片时失败，并非任意视频的帧封面。
- ShellUtils.exec 默认 isRoot=false，两个流式入口默认 true，普通应用显式传 false。CommandResult 只有 stdout/stderr，没有 exitCode/result。流式实现涉及跨协程 emit，使用前需验证实际 Flow 行为。
- `ImageUtils.save2Album` 虽为挂起函数，但源码未切换到 `Dispatchers.IO`，其中的压缩与 MediaStore 操作仍可能阻塞调用方线程，应由宿主安排 IO 调度。
- `ImageUtils.getBitmap(InputStream, maxWidth, maxHeight)` 会对同一输入流先读 bounds、再读像素但不执行 `mark/reset`；普通不可重置流第二次可能已到 EOF，建议传可重置流或先读成 `ByteArray`。
- `ImageUtils.save2Album` 保存后会通过 `UriUtils.toFile()` 把 MediaStore URI 转回本地 `File`；Android 10+ 或不提供 `DATA` 列的 provider 可能转换失败并删除刚插入的记录，不能把该方法当作稳定返回本地文件的 scoped-storage 方案。
- `DeviceUtils.getUniqueDeviceId()` 按序列号、Android ID、MAC 或随机值择一并可缓存到 `Utils.sp`，不应当作稳定且不可变的硬件标识；`isSameDevice()` 还声明了 Wi-Fi/网络/切 Wi-Fi 权限。
- `EncryptUtils.encryptSHA384ToString` 通过 `ConvertUtils.ByteArray.sha384()` 使用了错误的算法名 `SHA-364`，当前实现会返回失败的 `Result`，不能当作可用 SHA-384 入口。
- `EncodeUtils.binaryEncode/binaryDecode` 按 Kotlin `Char` 的 16 位 code unit 编解码，不是 UTF-8 字节编解码；处理非 ASCII 或补充平面字符时不要按字节协议使用。
- `EncodeUtils.urlDecode()` 会先把 `+` 转义为 `%2B`，因此不会按表单规范把 `+` 解码为空格。
- `EncryptUtils` 的部分 HMAC/对称/RSA 方法在空输入或失败时返回 `null`，再经过 Base64 包装可能折叠为空字节数组/空字符串；MD5、SHA-1、DES、3DES、RC4 仅适合兼容旧协议，不应用于新安全设计。
- `FileUtils.getFileLines()` 对空文件、null 或不存在文件也可能得到 `1`（异常被吞掉）；`getFileLength(String)` 对 URL 只正确处理 `HttpsURLConnection`，HTTP URL 会回退为本地路径并返回 `-1`，且相关调用同步阻塞，应放在后台线程。
- ZIP 解压直接拼接条目名，没有规范路径边界校验，不能直接作为任意外部 ZIP 的完整处理方案。
- minSdk 21 是模块声明，仍需核对传递依赖、AAR metadata、最终 Manifest 和所用系统 API。编译配置不代表其他工具链组合已验证兼容。

## 源码

- [构建与发布配置](build.gradle.kts)
- [TimeUtils 与成员扩展](src/commonMain/kotlin/org/muc/mold/utils/util/TimeUtils.kt)
- [Android 自动时间 actual](src/androidMain/kotlin/org/muc/mold/utils/util/TimeUtils.android.kt)
- [Utils 初始化](src/androidMain/kotlin/org/muc/mold/utils/util/Utils.kt)
- [Android 工具目录](src/androidMain/kotlin/org/muc/mold/utils/util)
