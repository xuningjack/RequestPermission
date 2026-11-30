# RequestPermission

> 面向 **Android 6.0 (API 23) ~ Android 16+ (API 36+)** 主流原生设备的轻量级 **Kotlin** 动态权限兼容管理框架与示例工程。

本项目已完成从早期 2018 年 Java + `compileSdk 26` 原型到现代 **纯 Kotlin + Gradle 9.1 / AGP 9.0.1 + Jetpack Activity Result API + Android 16 (API 36)** 架构的全面重构，解决了跨代 Android 权限模型演进、分区存储、Android 14+ 部分媒体授权、AppOps 双重校验、Edge-to-Edge 沉浸式适配及安全 Intent 调用等全部核心兼容性问题。

---

## 1. Android 市场占有量分析与 SDK 兼容策略（2026）

结合 2026 年全球 Android 系统版本分布与 Google Play 生态基线：

| Android 版本 | API Level | 约占市场份额 | 关键权限与系统行为演进 |
| :--- | :---: | :---: | :--- |
| **Android 17** | 37 | ~1% | 早期推送阶段，前向兼容 |
| **Android 16** | 36 | **~25%–38%** | 主力版本；强制 Edge-to-Edge、`AppOpsManager.checkOpNoThrow(..., attributionTag)` |
| **Android 15** | 35 | ~15%–16% | 强化 Edge-to-Edge 与 Intent 安全限制 |
| **Android 14** | 34 | ~15% | 新增部分照片/视频选择权限 `READ_MEDIA_VISUAL_USER_SELECTED` |
| **Android 13** | 33 | ~12% | 废弃 `READ/WRITE_EXTERNAL_STORAGE` 媒体授权，拆分为 `READ_MEDIA_IMAGES/VIDEO/AUDIO`，新增 `POST_NOTIFICATIONS` |
| **Android 12 / 12L** | 31–32 | ~10% | 强制声明 `android:exported` |
| **Android 11** | 30 | ~10% | 单次授权、连续两次拒绝即永久拒绝、强制 `<queries>` 包可见性 |
| **Android 10** | 29 | ~5.7% | 引入分区存储（Scoped Storage）、`AppOpsManager.unsafeCheckOpNoThrow` |
| **Android 9** | 28 | ~3.1% | 传统外部存储最后一代 |
| **Android 6–8.1** | 23–27 | < 2% | 动态运行时权限起始基线（Android 6.0）、Android 7.0 引入 `FileProvider` |

### 本项目 SDK 与构建矩阵

- **`minSdk = 23` (Android 6.0)**：覆盖动态运行时权限全生命周期，兼容全球 **>99.5%** 在网主流 Android 原生设备。
- **`compileSdk = 36` / `targetSdk = 36` (Android 16)**：完全对齐 2026 年最新 Android 16 规范。
- **工具链**：Gradle `9.1.0` + AGP `9.0.1`（内置 Kotlin 2.2）+ Version Catalog (`gradle/libs.versions.toml`) + JVM 17 字节码目标。

---

## 2. 整体实现架构

项目采用 **高内聚、单向依赖的分层架构**，将业务演示层、权限协调层、跨版本策略解析层、纯函数结果评估层与底层权限探针彻底解耦：

```mermaid
flowchart TD
    subgraph UI["示例业务层 (com.jack.jurisdiction)"]
        Main["MainActivity\nEdge-to-Edge · 实时状态看板\nFileProvider 拍照 · 安全拨号"]
    end

    subgraph Core["权限兼容核心引擎 (com.jack.compat)"]
        Manager["PermissionManager\n基于 ActivityResultContracts\n权限调度 · 预检过滤 · 设置页跳转"]
        Resolver["PermissionCompatResolver\n跨版本策略映射 (API 23~36+)\n去重保序 · 媒体/存储/通知适配"]
        Evaluator["PermissionResultEvaluator\n纯函数状态机\n中断防护 · 部分授权折叠 · 永久拒绝判定"]
        Checker["PermissionChecker\nPackageManager + AppOps 双重检测\nPermissionProbe 依赖倒置"]
        AppOps["AppOpsCompat\n三代只读 AppOps 检测\nAPI 23-28 / 29-35 / 36+"]
        Model["PermissionState & PermissionResult\n统一权限状态与结果模型"]
    end

    subgraph OS["Android Framework / Jetpack"]
        ARA["Activity Result API\nRequestMultiplePermissions / TakePicture"]
        PM["PackageManager & AppOpsManager"]
        FP["FileProvider & System Settings"]
    end

    Main --> Manager
    Main --> Checker
    Main --> Resolver
    Main --> FP
    Manager --> Resolver
    Manager --> Checker
    Manager --> Evaluator
    Manager --> ARA
    Manager --> FP
    Checker --> Resolver
    Checker --> AppOps
    Checker --> PM
    AppOps --> PM
    Evaluator --> Model
    Checker --> Model
```

### 权限请求与结果评估时序

```mermaid
sequenceDiagram
    participant App as MainActivity
    participant Mgr as PermissionManager
    participant Res as PermissionCompatResolver
    participant Chk as PermissionChecker
    participant Sys as Android System (ActivityResult)
    participant Eval as PermissionResultEvaluator

    App->>Mgr: request(permissions)
    Mgr->>Res: resolveForRequest(permissions, sdkInt)
    Res-->>Mgr: 适配当前 API 的权限列表
    Mgr->>Chk: checkRawPermission(each)
    Chk-->>Mgr: 过滤已完整 GRANTED 项 (preGranted)

    alt 全部已完整授予
        Mgr-->>App: 直接回调 PermissionResult(isAllGranted = true)
    else 存在待申请权限
        Mgr->>Sys: launch(toRequest)
        Sys-->>Mgr: onActivityResult(grantResults)
        Mgr->>Eval: evaluate(requested, preGranted, grantResults, shouldShowRationale, appOpsCheck)
        Eval-->>Mgr: PermissionResult (GRANTED / PARTIALLY_GRANTED / DENIED / PERMANENTLY_DENIED / DENIED_APP_OP / isCancelled)
        Mgr-->>App: 回调结构化 PermissionResult
        opt requiresSettingsRedirect == true
            App->>Mgr: PermissionManager.openAppSettings(context)
        end
    end
```

---

## 3. 代码结构说明

```text
RequestPermission/
├── build.gradle.kts                             # 根工程 Gradle Kotlin DSL
├── settings.gradle.kts                          # 模块与仓库配置 (google + mavenCentral)
├── gradle/
│   ├── libs.versions.toml                       # 集中式依赖与 SDK 版本目录
│   └── wrapper/gradle-wrapper.properties        # Gradle 9.1.0 Wrapper
└── app/
    ├── build.gradle.kts                         # :app 模块配置 (minSdk 23 / targetSdk 36)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml              # 含 maxSdkVersion、uses-feature、queries、exported、FileProvider
        │   ├── res/
        │   │   ├── layout/activity_main.xml     # 支持 Edge-to-Edge 与可滚动状态看板
        │   │   ├── xml/file_paths.xml           # FileProvider 私有缓存路径配置
        │   │   └── values/                      # DayNight 主题与字符串/尺寸资源
        │   └── java/com/jack/
        │       ├── compat/
        │       │   ├── PermissionState.kt       # 5 态统一权限状态枚举
        │       │   ├── PermissionResult.kt      # 结构化请求结果模型
        │       │   ├── PermissionCompatResolver.kt # API 23~36+ 跨版本权限策略解析器
        │       │   ├── AppOpsCompat.kt          # API 23-28 / 29-35 / 36+ 三代只读 AppOps 适配
        │       │   ├── PermissionChecker.kt     # PackageManager + AppOps 双重检测器
        │       │   ├── PermissionResultEvaluator.kt # 纯函数结果评估器（零崩溃 & 部分授权折叠）
        │       │   └── PermissionManager.kt     # 基于 Activity Result API 的权限协调器
        │       └── jurisdiction/
        │           └── MainActivity.kt          # 示例页面：单/多权限、拍照、拨号、状态刷新
        └── test/java/com/jack/compat/
            ├── PermissionCompatResolverTest.kt  # API 23~37 权限映射单元测试
            ├── PermissionResultEvaluatorTest.kt # 中断、部分授权、永久拒绝、AppOps 拦截单测
            └── PermissionCheckerTest.kt         # 基于 FakePermissionProbe 的双重检测单测
```

---

## 4. 核心兼容性设计与重构要点

### 4.1 跨版本存储与媒体权限无感映射
原项目在代码中硬编码 `WRITE_EXTERNAL_STORAGE`，在 Android 13+ 会直接被系统静默拒绝且不弹框。重构后 `PermissionCompatResolver` 自动按设备 API 映射：

| 设备版本 | 自动解析后的运行时权限 | 行为说明 |
| :--- | :--- | :--- |
| **Android 6–9 (API 23–28)** | `WRITE_EXTERNAL_STORAGE` | 传统外部存储读写 |
| **Android 10–12L (API 29–32)** | `READ_EXTERNAL_STORAGE` | 分区存储模式，写入公共媒体通过 `MediaStore` 无需写权限 |
| **Android 13 (API 33)** | `READ_MEDIA_IMAGES` | 细粒度媒体权限，过滤不存在的 API 34 权限 |
| **Android 14–16+ (API 34–36+)** | `READ_MEDIA_IMAGES` + `READ_MEDIA_VISUAL_USER_SELECTED` | 自动兼容“选择部分照片和视频”授权模式 |

当 Android 14+ 用户选择“仅允许访问所选照片”时，`PermissionChecker` 与 `PermissionResultEvaluator` 会精准识别为 `PermissionState.PARTIALLY_GRANTED`（`hasUsableAccess == true`），不会误报为拒绝或永久拒绝。

### 4.2 三代 `AppOpsManager` 只读双重校验
原版 `AppOpsManagerCompat` 误用了面向 IPC 代理的 `noteProxyOp`，在 Android 11+ 会触发系统数据访问审计且存在异常风险。重构后的 `AppOpsCompat` 实现三代原生只读检测：
- **API 36+ (Android 16+)**：`appOpsManager.checkOpNoThrow(op, uid, packageName, context.attributionTag)`
- **API 29–35 (Android 10–15)**：`appOpsManager.unsafeCheckOpNoThrow(op, uid, packageName)`
- **API 23–28 (Android 6–9)**：`appOpsManager.checkOpNoThrow(op, uid, packageName)`

并在语义上正确处理 `MODE_ALLOWED` 与 `MODE_DEFAULT` 放行、仅将 `MODE_IGNORED` / `MODE_ERRORED` 归类为 `PermissionState.DENIED_APP_OP`。

### 4.3 消除原版所有线上崩溃隐患
- **中断回调越界崩溃**：原版 `grantResults[0]` 未判空；重构后由 `PermissionResultEvaluator` 显式标记 `isCancelled = true` 且零数组越界风险。
- **未授权调用敏感能力闪退**：拍照（`CAMERA`）与直拨（`CALL_PHONE`）均纳入权限申请闭环；无蜂窝模块设备（如平板）自动降级到无需权限的 `ACTION_DIAL`。
- **Android 7.0+ 拍照 `FileUriExposedException`**：采用 `ActivityResultContracts.TakePicture` + `FileProvider` 写入应用私有 `cacheDir/captures/`，免额外外部存储权限。
- **Android 11+ 包可见性 & Android 12+ `exported` & Android 15/16 Edge-to-Edge**：已在 `AndroidManifest.xml` 与 `MainActivity` 中完整适配 `<queries>`、`<uses-feature android:required="false">`、`android:exported="true"` 以及 `enableEdgeToEdge()` + `WindowInsetsCompat`。

---

## 5. 快速接入示例（Kotlin）

```kotlin
class DemoActivity : AppCompatActivity() {

    private lateinit var permissionManager: PermissionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 需在 onCreate 中初始化以注册 ActivityResultLauncher
        permissionManager = PermissionManager(this)
    }

    // 1. 申请单个权限
    private fun requestCallPermission() {
        permissionManager.request(Manifest.permission.CALL_PHONE) { result ->
            when {
                result.isAllGranted -> { /* 已授权，执行拨号 */ }
                result.requiresSettingsRedirect -> PermissionManager.openAppSettings(this)
                else -> { /* 普通拒绝，提示用户 */ }
            }
        }
    }

    // 2. 申请多个权限（自动适配 Android 6~16+ 媒体权限）
    private fun requestCameraAndMedia() {
        val permissions = listOf(
            Manifest.permission.CAMERA,
            Manifest.permission.WRITE_EXTERNAL_STORAGE, // 在 API 29+/33+/34+ 自动映射
            Manifest.permission.CALL_PHONE,
        )
        permissionManager.request(permissions) { result ->
            if (result.hasUsableAccess) {
                // 包含完整授权与 Android 14+ 部分媒体授权
            }
        }
    }

    // 3. 实时双重校验（PackageManager + AppOps）
    private fun checkMediaState(): PermissionState =
        PermissionChecker.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
}
```

---

## 6. 编译与测试

### 环境要求
- JDK 17 或 JDK 21
- Android SDK Platform 36 (`compileSdk = 36`)

### 常用命令

```bash
# 运行全部跨版本兼容性单元测试
./gradlew testDebugUnitTest

# 构建 Debug 与 Release APK
./gradlew assembleDebug assembleRelease

# 运行 Android Lint 静态检查
./gradlew lintDebug
```
