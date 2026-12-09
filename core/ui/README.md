# Mold UI

`core/ui` 是 Compose Multiplatform 界面模块，提供主题、通用表单与选择控件、动作对话框、Toast/Snackbar、Navigation3 状态封装、图片、Compose 内容截图和平台相机接口。本文以当前源码和 Gradle 配置为准；公共代码位于 `src/commonMain/kotlin/org/muc/ui`，平台实现位于 `androidMain`、`jvmMain` 和 `iosMain`。

## 接入与构建

| 项目 | 当前配置 |
| --- | --- |
| Gradle 项目 | `:core:ui` |
| 发布脚本坐标 | `com.github.MucTao.Mold:ui:2026.9.22` |
| Kotlin / Compose Multiplatform | `2.4.10` / `1.11.1` |
| Material3 / Navigation3 | `1.11.0-alpha07` / `1.1.1` |
| Android 插件 / compileSdk / minSdk | `com.android.kotlin.multiplatform.library` `9.3.1` / `37` / `21` |
| Android 字节码目标 | JVM `11` |
| 仓库 Gradle Wrapper | `9.7.1` |
| 默认目标 | `isOnlyAndroid = "true"`，仅 Android |
| 可选目标 | `isOnlyAndroid=false` 且环境变量 `JITPACK` 不为 `true` 时启用 JVM、`iosArm64`、`iosSimulatorArm64`；未配置 JS/Wasm |

配置来源：[版本目录](../../gradle/libs.versions.toml)、[模块构建脚本](build.gradle.kts)。以上是本仓库当前配置，不等于其他版本的最低兼容承诺。Android 字节码目标不是运行 Gradle 的 JDK 要求。

在 Mold 工程内使用源码依赖：

```kotlin
// 消费模块 build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:ui"))
        }
    }
}
```

外部工程也可纳入该源码目录：

```kotlin
// settings.gradle.kts；按本机路径调整
include(":mold-ui")
project(":mold-ui").projectDir = file("../Mold/core/ui")
```

然后在消费模块写 `implementation(project(":mold-ui"))`。该模块构建脚本使用根工程版本目录中的 `libs.plugins.*`、`libs.versions.*`、`libs.*` 别名；外部工程必须提供对应别名，或调整脚本中的插件和依赖声明。Mold 的 shared 项目直接使用 `implementation(project(":core:ui"))`，不依赖其他 Mold core 模块。

模块发布脚本写入 `F:/Android/WorkSpace/repo`。发布配置坐标为 `com.github.MucTao.Mold:ui:2026.9.22`，但仓库现有 Android Gradle module 元数据的 `available-at` 指向 `../../ui-android/unspecified/ui-android-unspecified.module`，该相对地址解析后的文件不存在；实际文件位于 `repo/Mold/core/ui-android/unspecified`。因此现有 Maven 元数据不能证明坐标可以直接解析，产物也可能落后于源码。优先用源码接入。发布修复后再配置 Maven 仓库并在消费工程以 `dependencyInsight` 等命令验证平台变体。JitPack 虽在仓库配置中出现，本说明未验证远程工件是否存在。

依赖范围：Navigation3 UI、adaptive-navigation3、lifecycle-viewmodel-navigation3、reorderable 通过 `api` 暴露；Compose、coroutines、datetime、Coil、MaterialKolor 等是 `implementation`。消费者直接使用这些库的类型时应显式声明对应依赖。Coil 版本为 `3.5.0`，Ktor `3.5.2`，CameraX `1.5.0`。

## 主题与快速开始

消费项目在已有 Activity、ComposeWindow 或 iOS Compose 宿主中调用自己的 `@Composable`：

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.muc.ui.action.feedback.FeedBackType
import org.muc.ui.action.feedback.FeedbackManager
import org.muc.ui.buttons.MoldFilledButton
import org.muc.ui.design.MoldTheme
import org.muc.ui.textfields.MoldOutlinedTextField

@Composable
fun MoldDemo() {
    var name by remember { mutableStateOf("") }
    MoldTheme {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MoldOutlinedTextField(name, { name = it }, placeholder = "姓名")
            MoldFilledButton(
                text = "保存",
                enabled = name.isNotBlank(),
                onClick = { FeedbackManager.showToast("已保存：$name", FeedBackType.SUCCESS) },
            )
        }
    }
}
```

`MoldTheme` 用全屏 `Surface` 包裹页面，并自动挂载 Toast 和 Snackbar 宿主。参数默认是 `seedColor=MoldBlue`、`isDynamic=null`、`isDarkTheme=isSystemInDarkTheme()`；只有显式设 `isDynamic=true` 才尝试平台动态取色。Android 12+ 使用系统动态色，其余 Android、JVM 和 iOS 回退到 MaterialKolor 种子色方案。

主题公开读取入口是 `MoldTheme.colorScheme`、`typography`、`shapes`、`semanticColors`、`windowWidthType`；没有 `MoldTheme.colors`。语义色字段为 `info/success/warning/error`。窗口类型为 `COMPACT(1)`、`MEDIUM(2)`、`EXPANDED(3)`，括号值是 `col`，只提供窗口分类，不自动切换布局。圆角 `MoldCornerRadius` 为 data class，默认 `MEDIUM(10dp)`，预设 `NONE(0dp)`、`XSMALL(4dp)`、`SMALL(6dp)`、`MEDIUM(10dp)`、`LARGE(14dp)`、`XLARGE(18dp)`、`CIRCLE` 可直接引用，也可构造任意圆角。`Dimensions` 提供 4/8/12/16/24/32 dp 间距及 16/20/24/48 dp 图标尺寸。

## 组件索引与状态

所有通用包以 `org.muc.ui.` 开头。以下表格里的 `{Filled,Outlined,Plain}` 表示三个独立组件名。

| 包 | 入口和用途 | 状态 / 模型 |
| --- | --- | --- |
| `buttons` | `Mold{Filled,Outlined,Plain}Button`；文本、图标、RowScope 内容重载 | `MoldButtonType`: `NEUTRAL/DANGER/SUCCESS/NORMAL/PRIMARY`；`MoldButtonSize` 为 data class，默认 `MEDIUM`，预设 `XLARGE/LARGE/MEDIUM/SMALL/XSMALL` 可直接引用，也可构造任意尺寸 |
| `textfields` | `Mold{Filled,Outlined,Plain}TextField`；输入、只读、键盘、转换、图标、辅助文本 | 调用方持有 `value`；类型 `NORMAL/PRIMARY/NEUTRAL/DANGER/SUCCESS`；尺寸 `LARGE/MEDIUM/SMALL/XSMALL` |
| `textfields` | `Mold{Filled,Outlined,Plain}DropdownTextField` | `MoldDropdownOption<T>` 列表、选中值及 `onValueSelected` |
| `textfields` | `Mold{Filled,Outlined,Plain}AutocompleteTextField` | 可编辑文本、建议、选中回调；按 label 忽略大小写包含匹配，默认最多 20 条、菜单最大 280 dp |
| `textfields` | `Mold{Filled,Outlined,Plain}TreeDropdownTextField` | 分层进入子节点，选择叶子并显示完整路径 |
| `textfields` | `Mold{Filled,Outlined,Plain}AutocompleteTreeTextField` | 可搜索树建议；`onlyLeaf` 默认 true |
| `textfields` | `CompactTextField`、`CompactTreeTextField` | 带清空图标的紧凑输入；也接受字符串建议或树建议 |
| `textfields` | `MoldStatelessTreeSelect` | 外部持有 `expandedIds`、`checkedIds`，回调更新；父节点复选框显示三态 |
| `textfields` / `list` | `MoldTreeCheckView` / `MoldListCheckView` | 左右穿梭选择及右侧拖动排序；数据由 `sourceList/checkList/onCheckChange` 管理 |
| `segmentedbuttons` | `MoldSingleSegmentedButtons` / `MoldMultiSegmentedButtons` | `MoldSegmentedOption<T>`；单选值或多选 Set + 切换回调 |
| `menubuttons` | `MoldOutlinedMenuButton` | `MoldMenuButtonOption<T>`、选项回调、可选勾选标记 |
| `splitbuttons` | `MoldSplitButton` | 左侧主操作、右侧菜单操作；模型有旧包名，见下方 |
| `alertdialogs` | `MoldAlertDialog` | 标题、内容插槽、确认/取消 `MoldAlertDialogAction`；busy 时默认隐藏取消并阻止外部关闭 |
| `banner` | `MoldBanner` | `NORMAL/PRIMARY/INFO/SUCCESS/WARNING/ERROR`，有普通 Surface 和 Popup 对齐两种重载 |
| `sectioncards` | `MoldSectionCard` | 标题、副标题、右侧操作插槽及列内容 |
| `status` | `LoadingView` / `EmptyView` / `ErrorView` | 加载、空、错误状态；错误重试按钮可选 |
| `selection` | `MoldMultiSelectionState<T>` | 单击、Ctrl/Cmd 切换、Shift 范围；`retainVisible/selectAll/clearSelection/onItemSelectionRequested` 返回新状态 |
| `colorpicker` | `ColorPicker` / `ColorPickerPopup` | HSV、Hue、可选 Alpha、HEX；确认/取消回调；状态为 `ColorPickerState` |
| `floatdrag` | `BoxScope.DraggableContent` | 拖动内容、`isDragging` 回调；默认 15 秒后吸附到左右边缘 |
| `sheet` | `FullScreenSheet` | 全屏 ModalBottomSheet，关闭由调用方回调后移除组合 |
| `tooltiparea` | `MoldTooltipArea` | 平台实现差异见下表 |
| `i18n` | `MoldCommonStringRes` | 公共 Compose 字符串资源；当前资源为中文 |
| `camera` | `CameraManager` / `RecordButton` | 平台相机生命周期与短按/长按拍摄交互，见平台章节 |
| `snapshot` | `rememberCaptureController` / `Modifier.capture` | 捕获 Compose 图层并转 ImageBitmap、PNG bytes 或 Base64 |
| `image` | `MoldImage` / `MoldSubImage` | Coil 图片、加载/错误占位、可选提取主题色 |
| `time` / `time.datetime` | 时段、日排期及日期时间对话框 | 真实包名和示例见时间章节 |

按钮和文本框默认 `PRIMARY/MEDIUM/MEDIUM`（type/size/cornerRadius）。按钮 `loading=true` 会屏蔽点击。按钮文本为 null 或空白时是图标按钮，应传 `contentDescription`。三种组件族有各自 enum，不可混用。

`MoldDropdownOption<T>(value,label,key=value.toString(),enabled=true)` 中 value 是业务值、key 是稳定列表键。树模型 `MoldTreeDropdownOption<T>` 另有 children/id/isLeaf。不同树组件对 enabled 的检查并不一致；需强制禁选时应在回调和数据层校验。穿梭列表当前固定 600 dp 宽、列高 800 dp，小窗口使用前应评估布局。

### 表单示例

```kotlin
import androidx.compose.runtime.*
import org.muc.ui.textfields.MoldDropdownOption
import org.muc.ui.textfields.MoldOutlinedAutocompleteTextField
import org.muc.ui.textfields.MoldOutlinedDropdownTextField

@Composable
fun DepartmentFields() {
    val options = remember {
        listOf(MoldDropdownOption(1, "研发"), MoldDropdownOption(2, "运营"))
    }
    var selected by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    MoldOutlinedDropdownTextField(
        options = options,
        selectedValue = selected,
        onValueSelected = { selected = it },
        placeholder = "选择部门",
    )
    MoldOutlinedAutocompleteTextField(
        value = text,
        onValueChange = { text = it },
        suggestions = options,
        onSuggestionSelected = { id ->
            selected = id
            text = options.first { it.value == id }.label
        },
    )
}
```

自动补全选中建议时只调用 `onSuggestionSelected`，不会自动改写输入文本；示例显式同步文本。

拆分按钮函数包为 `org.muc.ui.splitbuttons`，但模型定义仍位于旧包 `com.adbdeck.core.ui.splitbuttons`：

```kotlin
import org.muc.ui.splitbuttons.MoldSplitButton
import com.adbdeck.core.ui.splitbuttons.MoldSplitMenuItem
import com.adbdeck.core.ui.splitbuttons.MoldSplitButtonSize
```

`MoldSplitButtonColors` 和 `MoldSplitButtonDefaults` 也在 `com.adbdeck.core.ui.splitbuttons`。

## 反馈和动作

Toast/Snackbar 通过全局 `FeedbackManager` 调用，`MoldTheme` 已提供宿主：

```kotlin
import org.muc.ui.action.feedback.FeedBackType
import org.muc.ui.action.feedback.FeedbackManager

FeedbackManager.showToast("保存成功", FeedBackType.SUCCESS)
FeedbackManager.showSnackbar("已完成", actionLabel = "查看", onAction = { /* 导航 */ })
```

类型 `PRIMARY/INFO/SUCCESS/ERROR/WARNING`。Toast 默认 2 秒，队列最多 3 条，超出移除最旧项。Snackbar 同时一个，新消息替换旧消息。默认 Banner 的按钮会调用 `onAction` 再关闭 Snackbar。`duration` 参数虽然存在，但默认 `SnackBarHost` 没有调度定时移除；设置 duration 不会自动消失。定时关闭需由业务控制或自定义 `snackbarContent`。

动作系统是 `ActionManager` 接口和 `ActionManagerImpl` 状态实现，**没有撤销栈**。`ActionView(manager)` 必须由应用显式组合；`MoldTheme` 不会自动显示。四种请求为 `ActionRequest<T>`、`ActionRequestDialog<T>`、`ActionRequestTips`、`ActionRequestDialogTips`。请求数据的内容插槽使用 `ActionContentScope<T>` 持有 `data/errorMsg`；确认仅在 data 非空、errorMsg 为空时执行。带数据的动作由业务调用 `onConfirmAction()` 开启 loading，任务结束调用 `onCancelAction()` 关闭；`onCancelAction(closeAction=false)` 只复位运行状态。简单确认可直接用 `ConfirmDialog`。

```kotlin
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.muc.ui.action.Action
import org.muc.ui.action.ActionManagerImpl
import org.muc.ui.action.ActionView
import org.muc.ui.buttons.MoldButtonType
import org.muc.ui.buttons.MoldFilledButton

@Composable
fun ConfirmSave(save: suspend () -> Unit) {
    val manager = remember { ActionManagerImpl() }
    val scope = rememberCoroutineScope()
    MoldFilledButton(text = "保存", onClick = {
        manager.onRequestAction(Action.ActionRequestTips(
            msg = "确认保存？",
            type = MoldButtonType.PRIMARY,
            onConfirmAction = {
                scope.launch {
                    try { save() } finally { manager.onCancelAction() }
                }
            },
            content = { Text("提交当前修改") },
        ))
    })
    ActionView(manager)
}
```

Tips 分支由 `ActionView` 在点击时设置运行态；业务仍需关闭并处理异常。数据 Action 的 `Action.errorMsg` 字段没有连到 `ActionView` 局部 scope，表单校验要更新插槽收到的 `scope.errorMsg`。Dialog 变体允许返回/外部关闭，busy 关闭保护不如 `MoldAlertDialog` 完整。

## Navigation3

主要 API 位于 `org.muc.ui.navigation`：`rememberNavigationState(startKey, topLevelKeys, serializers)` 创建顶级栈和各顶级页面子栈；`Navigator` 提供 `navigate/goBack/backTo`；`NavigationState.toEntries(entryProvider)` 加入 saveable state 与 ViewModelStore entry decorator；`EntryProviderInstaller/baseEntryProvider/pageEntry` 帮助登记页面。`BaseNavKey` 有 `PageContent()` 和可选 `PageTopBar()`，top bar 不会自动绘制。`defaultDialogMetadata` 与 `rememberListDetailStrategy()` 提供场景配置。

消费项目需启用 Kotlin serialization，并将所有 NavKey 子类加入多态 serializers：

```kotlin
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass
import org.muc.ui.buttons.MoldFilledButton
import org.muc.ui.navigation.LocalNavigator
import org.muc.ui.navigation.Navigator
import org.muc.ui.navigation.rememberNavigationState
import org.muc.ui.navigation.toEntries

@Serializable data object DemoHome : NavKey
@Serializable data class DemoDetail(val id: String) : NavKey

@Composable
fun DemoNavigation() {
    val serializers = remember {
        SerializersModule {
            polymorphic(NavKey::class) {
                subclass(DemoHome::class, DemoHome.serializer())
                subclass(DemoDetail::class, DemoDetail.serializer())
            }
        }
    }
    val topKeys = remember { setOf<NavKey>(DemoHome) }
    val state = rememberNavigationState(DemoHome, topKeys, serializers)
    val navigator = remember(state) {
        Navigator(state, { DemoHome }, isLoggedIn = { true })
    }
    val provider = entryProvider<NavKey> {
        entry<DemoHome> {
            MoldFilledButton(text = "详情", onClick = { navigator.navigate(DemoDetail("42")) })
        }
        entry<DemoDetail> { key -> Text("详情 ${key.id}") }
    }
    CompositionLocalProvider(LocalNavigator provides navigator) {
        NavDisplay(entries = state.toEntries(provider), onBack = navigator::goBack)
    }
}
```

`topLevelKeys` 应包含 `startKey` 且保持稳定。`LocalNavigator` 必须由业务提供。`navigate` 未登录时将所有目标交给 restricted-key 回调；当前没有每页权限标记。普通目的地按运行时类去重，同类型不同参数实例不会同时留在栈中；`backTo` 也按类匹配。`isTopLevel(key)` 当前实现把 key 和集合直接比较，判断时使用 `key in state.topLevelKeys`。起始页返回时是否退出应用由宿主负责。

## 图片与截图

`org.muc.ui.image.MoldImage(model)` 用 Coil AsyncImage；`MoldSubImage` 使用 SubcomposeAsyncImage 并显示加载/错误视图。`model` 支持类型由 Coil loader 决定；null 会显示占位。默认 contentScale 是 Fit，可传描述、图标、ColorFilter。可选 `onSeedColor` 在成功后提取主题色并在 IO dispatcher 回调；更新 Compose/UI 状态前切回主线程。主题色缓存当前没有容量限制。网络图片宿主需声明 `android.permission.INTERNET`。

截图捕获的是 Compose `GraphicsLayer` 内容，不是系统屏幕或整个窗口：

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.muc.ui.buttons.MoldFilledButton
import org.muc.ui.snapshot.capture
import org.muc.ui.snapshot.rememberCaptureController
import org.muc.ui.snapshot.toBase64

@Composable
fun CaptureCard(onPngBase64: (String) -> Unit) {
    val controller = rememberCaptureController()
    Column {
        Column(Modifier.capture(controller)) { Text("被捕获的内容") }
        MoldFilledButton(text = "截图", enabled = !controller.isRunning, onClick = {
            controller.capture { bitmap -> onPngBase64(bitmap.toBase64()) }
        })
    }
}
```

`capture` 等待下一帧，通过 callback 返回 ImageBitmap；应在目标内容已绘制后调用。可选 `onDrawRecord` 在 capture 绘制时触发。各平台 `encodeToBytes/ toBase64` 均输出 PNG，quality 参数不会改变为 JPEG。相机预览和平台原生表面不保证包含在捕获图层内。控制器没有错误 callback，异常后的运行状态复位也需要设备验证。

## 相机与平台实际能力

公共 API 为 `CameraManager` 与 `createCameraManager()`。在 Compose 中记住 manager，组合 `manager.Preview(modifier)` 完成初始化，再从协程调用拍照/录像；Preview 离开组合时 Android/iOS actual 会 release。Android 宿主自行声明 `CAMERA`、`RECORD_AUDIO` 权限。`RecordButton` 短按拍照、默认 300 ms 长按开始录像、松手停止，默认录制上限 60 秒；它只提供交互回调，不初始化相机。

```kotlin
// Preview 已组合，且平台相机准备好后：
val photoPath: String? = manager.takePhoto(onFail = { error -> /* 显示 */ })
manager.startRecording(
    onFail = { error -> /* 显示 */ },
    onSuccess = { suspendResultGetter ->
        // 此参数是挂起的结果读取函数，不是直接给出的路径
        val videoPath = suspendResultGetter()
    },
)
manager.stopRecording()
```

| 能力 | Android | Desktop/JVM | iOS |
| --- | --- | --- | --- |
| 动态取色 | Android 12+ 系统颜色；较旧版本回退种子色 | 种子色 | 种子色 |
| 图片解码 / 截图编码 | Coil / Bitmap PNG | Coil / Skia PNG | Coil / Skia PNG |
| Tooltip | 空实现，**不会调用 content，包裹的内容也不显示** | 悬停延时 500 ms 显示 | 空实现，**不会调用 content，包裹的内容也不显示** |
| 自动补全滚动条 | 无可视滚动条；列表仍可滚 | 有可视滚动条 | 无可视滚动条；列表仍可滚 |
| 相机 | CameraX 后置摄像头、拍照、录像 | Preview 空实现，拍照/录像走失败回调 | AVFoundation 预览、拍照、录像 |
| 拍照结果 | 私有目录 JPG 文件路径 | 失败回调并返回 null | 图片 Base64 字符串，非路径 |
| 录像结果 | finalize 后由 suspend getter 复制为私有 MP4 路径 | 失败回调 | Documents 下 MOV 路径 |

平台差异和限制：

- Android Preview 当前要求 Camera 和录音两项都授权，即使只拍照也受录音权限影响；首次仅在缺相机权限时请求两项，用户可通过重试再次请求。等待 CameraX 异步绑定完成后再调用。`imageCapture` 未就绪时 `takePhoto` 有协程不恢复路径。录像写入 `DCIM/课堂评价智能体`，版本兼容与 finalize 错误处理并不完整。minSdk 配置不代表每台设备能力均经过验证。
- iOS 宿主须在 Info.plist 说明相机用途，录音还需要麦克风说明并接入音频输入。当前 iOS 输出配置/校验边界和拍照错误分支有实现缺陷；平台初始化、delegate 生命周期、授权与结果需真机验证，不能把其返回值当路径。
- 默认构建仅启用 Android；打开 JVM/iOS target 是构建配置选择，不代表已完成跨平台验证。

## 时间与辅助工具

时间代码包含两个历史包名，真实 import：

```kotlin
import com.adbdeck.core.ui.time.TimeRange
import com.adbdeck.core.ui.time.TimeRangePickerDialog
import com.adbdeck.core.ui.time.show
import org.muc.ui.time.DaySchedule
import org.muc.ui.time.DayScheduleChart
import org.muc.ui.time.DaySchedulePickerDialog
import org.muc.ui.time.datetime.DateTimePickerModal
```

`TimeRange(startTime,endTime)` 使用 `kotlinx.datetime.LocalTime`，提供序列化、format、intersects。`TimeRangePickerDialog(timeList,onConfirm)` 返回可推断状态值；点击事件中用 `.show(range,index)`，index `-1` 新增，否则由业务按索引替换。内部 state typealias 和 remember 函数不可从其他模块访问。

```kotlin
import androidx.compose.runtime.*
import com.adbdeck.core.ui.time.TimeRange
import com.adbdeck.core.ui.time.TimeRangePickerDialog
import com.adbdeck.core.ui.time.show
import kotlinx.datetime.LocalTime
import org.muc.ui.buttons.MoldFilledButton

@Composable
fun TimeRanges() {
    var ranges by remember { mutableStateOf(emptyList<TimeRange>()) }
    val picker = TimeRangePickerDialog(timeList = ranges, onConfirm = { range, index ->
        ranges = if (index == -1) ranges + range
        else ranges.toMutableList().apply { this[index] = range }
    })
    MoldFilledButton(text = "新增时段", onClick = {
        picker.show(TimeRange(LocalTime(9, 0), LocalTime(10, 0)))
    })
}
```

时段选择分开选择开始/结束，检查顺序及重叠，不支持跨午夜录入。`DaySchedule` 持有时段列表；`DaySchedulePickerDialog` 通过返回的状态对象 `.show(schedule)` 打开，至少需要一段时段才可提交。名称字段仅在 name 非空时显示，长度最多 15。`DayScheduleChart` 显示 24 小时环形视图并支持跨天区间。`org.muc.ui.time.datetime` 提供日期、时间、日期范围、日期时间范围对话框及 `LocalDate.now()/LocalDateTime.now()` 扩展；默认可选日期从今天到 12 个月内，范围结束日期从开始日期次日开始。不同系统时区的毫秒转换应验证。

颜色工具位于 `design` 和 `colorpicker`：颜色调亮/调暗/协调、HSV、HEX 转换、`ColorPickerState`。注意 `design.Color.rand(other)` 实际是协调色函数别名。`CornerLineShape` 可通过 `Modifier.border` 用作扫描框角线。`FullScreenSheet` 设置零系统 Insets，内容需自行处理系统栏安全空间。公共字符串资源当前主要是中文，并非完整多语言实现。

## 已知实现限制与验收

- `TimeRange.contains(value)` 当前没有比较 value 与上界，区间判断请显式写 `value >= startTime && value <= endTime`。时段交集判断对边界相触采用严格重叠（不算冲突），点 contains 又使用闭区间，语义不同。
- `ColorPicker` 对 initialColor 的 `remember` 未带 key，外部更改不会重置内部状态；HEX 提交重建状态时没有保留 supportAlpha。改变初始输入和 alpha 场景需单独验证。
- 树下拉内部层级状态对 options 更新不一定重置；`MoldListCheckView` 过滤的 remember key 未包含 sourceList。动态替换选项时应使用稳定数据或由外部 key 重建。
- 根仓库 shared 示例见 [App.kt](../../shared/src/commonMain/kotlin/org/muc/mold/App.kt) 和 [MainViewModel.kt](../../shared/src/commonMain/kotlin/org/muc/mold/MainViewModel.kt)，包含组件、图片和 ActionView 用法。
- 本文根据模块 85 个 Kotlin 源文件、字符串资源、Gradle 脚本和各平台 actual 编写；只更新文档，没有改生产源码。接入后验证目标平台编译、状态更新、反馈宿主、导航恢复、截图 PNG、相机权限与生命周期。仓库根 LICENSE 描述 FaceAISDK demo 与第三方 SDK 条款，不能据此推断本 UI 模块及全部依赖共享该许可证。
