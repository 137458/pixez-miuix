# PixEz MIUIX Agent 约束

PixEz MIUIX 是 Android 原生 Pixiv 第三方客户端，使用 Jetpack Compose，提供 MIUIX 与 COUI 双皮肤。本文维护工程约束与构建命令；接口、版本和行为以实际源码及配置为准。

## 工程基线

| 项目 | 当前配置与依据 |
| :--- | :--- |
| 平台 | 仅 Android；`minSdk 31`、`compileSdk 37.2`（SDK Extension 0）、`targetSdk 35` |
| 应用标识 | `com.perol.pixez.miuix`，见 `compose-miuix/composeApp/build.gradle.kts` |
| JDK | 工程基线 17；Java/Kotlin 字节码目标为 17，Gradle 运行 JDK 需单独确认 |
| Gradle | Wrapper 9.6.0，见 `compose-miuix/gradle/wrapper/gradle-wrapper.properties` |
| Kotlin / AGP | 2.5.0 / 9.4.1；AGP 内置 Kotlin，不应用 `org.jetbrains.kotlin.android` |
| Compose | `compose-bom-alpha 2026.08.01` |
| 组件与图片 | MIUIX 0.9.5-rc06、COUI 17.0.3-alpha2、Coil 3.6.3 |
| 数据与系统转场 | SQLDelight 2.4.1、sharedview-kit 1.0.0.5 |
| 版本依据 | 依赖在 `gradle/libs.versions.toml`；应用版本在 `composeApp/build.gradle.kts` |
| 自动化 | 无远程 CI；编译、单测与打包在本地执行 |

表中的相对配置路径位于 `compose-miuix/`。`AppInfo.VERSION_NAME` 必须与应用 `versionName` 一致，由 `AppInfoVersionParityTest` 校验。修改版本时同时核对 `versionCode`，文档不重复维护应用版本快照。

<a id="repo-layout"></a>

## 目录职责

| 路径 | 职责 |
| :--- | :--- |
| `compose-miuix/composeApp/` | Android 应用入口、清单、系统资源、小组件与 APK 打包 |
| `compose-miuix/shared/` | Android library；业务、网络、SQLDelight、双皮肤 UI 与单测 |
| `compose-miuix/system-animation-stubs/` | `java-library` 系统转场编译期桩；由 `shared` 以 `compileOnly` 引用 |
| `compose-miuix/gradle/` | Wrapper、依赖版本目录与依赖校验元数据 |
| `.github/` | 公开 FAQ、翻译 README、截图与运行时公告资源 |
| `docs/` | 被忽略的本地维护文档与历史调研 |
| `release/archive/` | 被忽略的历史安装包，按 `android/`、`windows/` 分类 |

应用源集为 `src/main` 和 `src/test`，没有 KMP、Desktop 或 Flutter 工程。`.github/board/` 被运行时代码引用，不能当文档附件搬移。构建输出保留在各模块的 `build/` 下。

<a id="build-and-test"></a>

## 构建与验证

从仓库根目录进入 `compose-miuix/`。先确认宿主 shell、可用 JDK 和 Android SDK，执行 Wrapper 的 `--version` 核对实际运行 JDK。PATH 中的 Java 版本不能代替此检查。

- Windows PowerShell 使用 `.\gradlew.bat`。
- Linux/macOS shell 使用 `./gradlew`。
- 安装 Android SDK Platform 37.2，通过本地 `local.properties` 的 `sdk.dir` 或 Android SDK 环境变量定位 SDK。
- 不安装全局 Gradle，不提交 `local.properties`、签名配置或密钥。

以下是任务唯一清单；执行目录均为 `compose-miuix/`。

| 目标 | Windows PowerShell 命令 |
| :--- | :--- |
| 共享模块编译 | `.\gradlew.bat :shared:compileDebugKotlin` |
| 应用模块编译 | `.\gradlew.bat :composeApp:compileDebugKotlin` |
| 共享模块单测 | `.\gradlew.bat :shared:testDebugUnitTest` |
| 应用模块单测 | `.\gradlew.bat :composeApp:testDebugUnitTest` |
| Debug APK | `.\gradlew.bat :composeApp:assembleDebug` |
| Release APK | `.\gradlew.bat :composeApp:assembleRelease` |

完整本地验证：

```powershell
.\gradlew.bat :shared:compileDebugKotlin :shared:testDebugUnitTest :composeApp:compileDebugKotlin :composeApp:testDebugUnitTest :composeApp:assembleDebug --console=plain
```

在 POSIX shell 中仅把 `.\gradlew.bat` 换成 `./gradlew`，任务保持一致。需要重新执行已有任务时加 `--rerun-tasks`，报告时区分 `UP-TO-DATE`、实际执行与 `SKIPPED`。

单测为 JVM 测试，分别位于 `shared/src/test` 与 `composeApp/src/test`，不启动模拟器。报告位于对应模块的 `build/reports/tests/testDebugUnitTest/`。APK 位于 `composeApp/build/outputs/apk/debug/` 或 `release/`。

### 签名与设备安装

Release 开启代码与资源压缩。配置 `compose-miuix/keystore.properties` 的 `storeFile`、`storePassword`、`keyAlias`、`keyPassword` 才使用正式签名。`storeFile` 的相对路径以 `compose-miuix/` 为基准解析。

缺少该配置时，Release 会回退 debug 签名，版本名追加 `-debug-signed`；此类包不得公开分发。向实机或穿戴设备安装时只使用优化后的 Release 包。

### 校验边界

- SQLDelight 定义与迁移位于 `shared/src/main/sqldelight/`。任务为 `verify<Variant><Db>Migration`，聚合任务为 `verifySqlDelightMigration`。
- `shared/build.gradle.kts` 在 Windows 或 `-PskipVerifyMigrations=true` 时跳过迁移校验。Windows 上的 `SKIPPED` 不证明 schema 与迁移一致，需另在 Linux/WSL 执行迁移校验。
- JVM SQLDelight 单测验证所覆盖的数据库行为，不能替代迁移校验。
- `shared` 的 lint 不阻断构建，Release lint 检查关闭；AAR Metadata 检查保持启用。编译与打包成功不代表 lint 问题已清零。
- JVM 测试不能证明实机转场、RTL 布局、屏幕阅读器或设备签名安装正常，交付时注明实际验证范围。

<a id="development-rules"></a>

## 开发约束

1. 先定位并读取真实源码，再修改接口或行为。沿用现有分层、命名和组件，未经许可不新增依赖或修改全局环境。
2. 业务、数据处理和缺陷修复先写测试。红灯必须来自具体业务断言，再最小实现转绿；不得削弱断言或用跳过伪造通过。纯文档、配置和样式修改可免测试先行。
3. MIUIX 页面使用 `top.yukonga.miuix.kmp`。COUI 页面位于 `ui/coui/`，使用 `com.itos.coui` 与 `CouiIcons`，不得残留 MIUIX 引用。两套皮肤均禁止引入 Material 3 控件。
4. 两套皮肤共用仓库、状态和本地数据，通过 `ui/skin/` 接口分派页面与导航。新增功能同时检查两套皮肤的入口、成功、失败、取消和空状态。
5. UI 文案统一使用 `LocalStrings.current`，新增词条同步 13 种语言，包含波斯语 `fa` 与 RTL。Android 系统资源还需同步对应的 `values-*`。
6. 网络与主机常量归 `network/`，凭据常量归 `platform/TokenCipherDefaults`，下载平台常量归 `platform/DownloadPlatformDefaults`；`ui/AppConstants.kt` 仅放 UI 常量与布局断点。
7. 保持账号、缓存世代、分页、下载和取消边界。不得把启动任务对账描述为自动续传，不得吞掉取消或把失败当作合法空结果。
8. 报错先定位原因或最小复现；同一问题连续三次尝试仍未定位时停止试错并报告。验证按测试、静态检查、构建、最小复现逐级落实。
9. 执行 shell 前确认平台。源码先 `rg -n` 定位，按需分段读取，单次最多 150 行。并行任务预先划分互不重叠的写作用域。

## 文档与交付

公开文档包括根目录 `README.md`、`AGENTS.md`、`GEMINI.md`、`CHANGELOG.md`、`LICENSE`，以及 `.github/FAQ.md`、`.github/README_en.md`、`.github/README_id.md`。三份 README 保持内容范围一致，操作细节集中于 FAQ，构建命令集中于本文。

本地维护文档集中于 `docs/local/`：`Code_Wiki.md`、`MIUIX_Spec.md`、`CONTEXT.md`、`Global_TODO.md`、`RELEASE_NOTES_GUIDE.md`。它们被忽略，其他检出可能不存在。`docs/research/` 与 `docs/coui-research/` 为历史快照，不能替代源码或成为当前需求。

`docs/`、`release/`、`.agents/`、`.goal/` 和 IDE 私有目录均不入库。公开 README 不索引内部规划、草稿或过程材料。`LICENSE` 保留原文，已发布的 CHANGELOG 区块保持冻结。

交付前完成适用验证，将用户可见变化写入 `CHANGELOG.md` 顶部 `## [未发布]`。逐项暂存相关公开文件，以 `git diff --cached --name-only` 核对范围，禁止 `git add -A`。

按 Conventional Commits 自动提交，通过 SSH 执行 `git push origin <branch>`。非快进先同步远端，只可对未推送提交执行 rebase；发生实质冲突时暂停。不得改写已推送历史。仅发版时创建并推送对应标签；无远端或网络不可用时保留本地提交并报告。
