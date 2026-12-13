<div align="center">

<img src="./compose-miuix/shared/src/main/res/drawable-nodpi/ic_pixez_logo.png" alt="PixEz Logo" width="128" height="128" />

# PixEz MIUIX

**基于 Kotlin 与 Jetpack Compose 的 Pixiv 第三方客户端，采用 Xiaomi HyperOS（MIUIX）与 ColorOS（COUI）双界面设计**

[![License](https://img.shields.io/badge/License-GPL--3.0-orange.svg?style=flat-square)](LICENSE)
[![Active Releases](https://img.shields.io/badge/Active%20Releases-Android%2012%2B-blue.svg?style=flat-square)](#下载与安装)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10-7f52ff.svg?style=flat-square\&logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202026.08.01-4285F4.svg?style=flat-square\&logo=jetpackcompose)](https://developer.android.com/compose)
[![MIUIX](https://img.shields.io/badge/Design-Xiaomi%20HyperOS%20%2F%20MIUIX-ff6900.svg?style=flat-square)](https://github.com/compose-miuix-ui/miuix)

[English](./.github/README_en.md) · [Bahasa Indonesia](./.github/README_id.md) · [使用指南与 FAQ](.github/FAQ.md) · [发布版本](https://github.com/137458/pixez-miuix/releases)

</div>

***

## 目录

- [项目简介](#项目简介)
- [核心特性](#核心特性)
- [下载与安装](#下载与安装)
- [使用说明](#使用说明)
- [工程架构](#工程架构)
- [源码构建](#源码构建)
- [贡献者与鸣谢](#贡献者与鸣谢)
- [社区与反馈](#社区与反馈)
- [免责声明](#免责声明)
- [开源协议](#开源协议)

***

## 项目简介

**PixEz MIUIX** 是 Pixiv 第三方客户端 PixEz 的重制版本。项目使用 Jetpack Compose 与 Kotlin 开发，专注 Android 手机与平板端，支持 Xiaomi HyperOS（MIUIX）与 ColorOS（COUI）双界面皮肤。

应用面向中国大陆网络环境优化直连。DoH 直连，可选图源镜像；兼容档与标准档的差异在域名解析，应用不修改 SNI，也不提供 ECH 开关。配置系统代理时请求经代理转发，目标域名由代理侧解析。

***

## 核心特性

- **双皮肤界面与玻璃导航栏**：
  - 支持 Xiaomi HyperOS（MIUIX）与 ColorOS（COUI）两套视觉皮肤，可在主题设置中实时切换。
  - HyperOS 皮肤使用 MIUIX 玻璃顶栏、悬浮底栏和 Symbol 图标。顶栏随滚动渐变，悬浮底栏支持拖动切换页签。Android 12 上悬浮底栏使用实色背景。
  - 着色器动效在 Android 13（API 33）及以上使用系统 `RuntimeShader`。COUI 在 Android 14（API 34）及以上支持实时背景采样玻璃材质，低版本退回背景模糊或贴底栏。
  - 平板与宽屏启用多列瀑布流；悬浮底栏限宽居中 540 dp，内容区最大宽度 760 dp。
- **系统级卡片转场**：
  - 支持标准 ITGSA 协议、ColorOS 无缝转场、OriginOS OneShot 与 HyperOS 圆角转场四种协议。
  - 可在交互设置切换为自动、指定协议或关闭；边缘卡片同样支持触发。多窗口与捕获失败时回退应用内转场。
  - 覆盖插画、小说、用户主页、特辑、搜索、设置与常用功能列表页。
- **列表浏览与个人主页**：
  - 首页、动态、搜索、排行、画师主页、系列与评论区支持下拉刷新与触底自动加载。
  - 个人主页支持上滑折叠资料区，并将「作品 / 收藏」标签栏吸顶固定。
  - 全屏看图器支持逐页缩放、动图逐帧播放，并在开启期间拦截返回操作，避免误退出作品详情。
- **Pixiv 核心功能**：
  - 排行榜涵盖日榜、周榜、月榜、新人榜、原创榜、R-18 榜与 AI 榜。
  - 插画与漫画支持多页浏览，动图（Ugoira）支持多档倍速播放。
  - 小说支持站内搜索、详情浏览、收藏、阅读进度记忆与内嵌插画阅读器。
  - 关注动态内置漫画系列追更列表，可在系列页一键追更或取消追更。
  - 支持 Pixivision 特辑浏览、多级评论回复与 SauceNAO 以图搜图。
- **内容过滤与设置收敛**：
  - 支持标签屏蔽、画师与作品屏蔽、NSFW 遮罩与 AI 生成作品过滤。
  - 低频设置收敛至「更多设置」，设置主页保留高频入口。
- **收藏与下载联动**：
  - 支持收藏后自动保存、保存后自动收藏、收藏自动加标签与自动关注画师。
  - 收藏标签列表非空时，点收藏弹出多选框随请求提交；列表为空时一点即收藏。详情页长按标签可直接屏蔽或收藏。
- **下载管理**：
  - 支持原图与分页原图下载；单任务上限 256 MB，超限中止并清理临时文件。
  - 队列并发数可在 1～6 之间调节，默认同时运行 2 个任务；失败任务支持重试。
  - 保存方式支持系统相册（MediaStore，图片落 `Pictures/PixEz`、动图包落 `Downloads/PixEz`）与自选目录（SAF，授权持久化并支持多级子目录）。
  - 文件名支持模板（`{illust_id}_p{part}`）与 JavaScript 脚本，脚本可试跑并在返回空值时回落模板；可开启长按保存确认。
- **账号与网络**：
  - 支持 OAuth2 PKCE 登录、多账号切换及令牌过期自动刷新重试。
  - 网络模式分 `compat`（兼容）与 `standard`（标准）两档，账号与图片接口分别配置；历史 `ech` / `sni` 取值自动归一为 `compat`。
  - 兼容档域名解析走 DoH，失败后熔断 5 分钟并在冷却期内回退系统 DNS；标准档走系统 DNS。
  - 图源支持默认 Host、镜像 Host 与自定义 Host；`standard` 档隐藏图源选项 UI 并保留原配置，切回兼容档后继续生效。
  - 分页、图片、特辑与更新请求统一收敛到受信任域名后放行。

***

## 下载与安装

前往 [GitHub Releases](https://github.com/137458/pixez-miuix/releases) 页面下载最新 Android 安装包。

### Android

下载 `PixEz-MIUIX-v*.apk` 并在设备直接安装。支持 Android 12（API 31）及以上系统，适配手机与平板。

***

## 使用说明

1. **登录账号**：启动后进入登录页，完成 Pixiv 网页端授权（OAuth2 PKCE），应用自动换取并保存令牌。
2. **浏览与发现**：底部底栏提供「推荐」「搜索」「排行」「动态」「特辑」五个页签；ColorOS 皮肤把搜索拆为右侧独立圆钮。列表触底自动加载更多，下拉即可刷新。
3. **作品操作**：在详情页可收藏作品、下载原图、查看画师主页、阅读评论与相关推荐。
4. **内容过滤**：在设置中配置标签屏蔽、画师屏蔽、作品屏蔽与 AI 生成作品过滤。

***

## 工程架构

```text
pixez-flutter-MIUIX/
├── compose-miuix/                      # Android 主工程（Kotlin + Compose）
│   ├── composeApp/                     # 应用入口模块（MainActivity、小组件、清单与打包配置）
│   ├── gradle/libs.versions.toml       # 依赖版本目录
│   ├── shared/                         # 共享业务与 UI 模块
│   │   └── src/main/
│   │       ├── res/                    # Android 资源（多语言与图标）
│   │       ├── sqldelight/             # SQLDelight 数据库定义与迁移
│   │       └── kotlin/com/perol/pixez/shared/
│   │           ├── data/               # 数据模型、本地存储与仓库
│   │           ├── navigation/         # 壳层深链解析
│   │           ├── network/            # Ktor 客户端、OAuth 认证与令牌刷新
│   │           ├── platform/           # 平台能力封装
│   │           ├── ui/                 # 页面、MIUIX / COUI 组件与动效
│   │           └── utils/              # 通用工具
│   └── system-animation-stubs/         # 系统卡片转场 API 桩
├── .github/                            # FAQ、多语言 README 与截图
├── AGENTS.md                           # Agent 约束与构建验证命令清单
├── CHANGELOG.md                        # 版本变更记录
├── GEMINI.md                           # 指向 AGENTS.md 的桩文件
├── LICENSE                             # GPL-3.0 许可全文
└── README.md                           # 项目说明
```

`shared/src/main/kotlin` 共 421 个 Kotlin 源文件，包含 89 个 `*Screen.kt`（涵盖 HyperOS 与 ColorOS 双皮肤页面）。

### 技术栈

| 组件 | 版本 |
| :--- | :--- |
| JDK | 17 |
| Gradle | 8.14.4 |
| Kotlin | 2.4.10 |
| Android Gradle Plugin | 8.13.0 |
| Jetpack Compose BOM | 2026.08.01 (`compose-bom-alpha`) |
| MIUIX | 0.9.5-rc06 |
| COUI | 17.0.1-alpha1 |
| Ktor | 3.1.2 |
| Coil | 3.6.3 |
| SQLDelight | 2.0.2 |
| Decompose | 3.3.0 |
| kotlinx-coroutines | 1.10.2 |
| kotlinx-serialization | 1.8.1 |

版本以 `compose-miuix/gradle/libs.versions.toml` 与 `compose-miuix/composeApp/build.gradle.kts` 为准。

***

## 源码构建

### 环境要求

- JDK 17。
- Android SDK：`compileSdk = 36`、`minSdk = 31`、`targetSdk = 35`。
- 构建通过 Gradle Wrapper（Gradle 8.14.4）执行。

### 常用命令

以下命令在 `compose-miuix/` 目录执行。完整验证清单以 `AGENTS.md` 为唯一来源：

```bash
# Android Debug 编译验证
./gradlew :shared:compileDebugKotlin :composeApp:compileDebugKotlin

# 运行单元测试
./gradlew :shared:testDebugUnitTest :composeApp:testDebugUnitTest

# 构建 Android Debug APK
./gradlew :composeApp:assembleDebug
```

Android Release APK 使用 `./gradlew :composeApp:assembleRelease` 构建。未配置 `compose-miuix/keystore.properties` 时回退 debug 签名。此时产物版本名带 `-debug-signed` 后缀，不得上传分发。

***

## 贡献者与鸣谢

感谢所有为 PixEz 与 MIUIX 重制版做出贡献的开发者与社区成员：

<table>
  <tr>
    <td align="center"><a href="https://github.com/137458"><img src="https://avatars.githubusercontent.com/u/138956834?v=4" width="100px;" alt=""/><br /><sub><b>137458 (Rosemary)</b></sub></a><br />代码与界面</td>
    <td align="center"><a href="https://github.com/Notsfsssf"><img src="https://avatars.githubusercontent.com/u/16934707?v=4" width="100px;" alt=""/><br /><sub><b>Perol_Notsfsssf</b></sub></a><br />代码</td>
    <td align="center"><a href="https://xyx.moe"><img src="https://avatars.githubusercontent.com/u/9017470?v=4" width="100px;" alt=""/><br /><sub><b>Skimige</b></sub></a><br />文档</td>
    <td align="center"><a href="https://github.com/TragicLifeHu"><img src="https://avatars.githubusercontent.com/u/16817202?v=4" width="100px;" alt=""/><br /><sub><b>Tragic Life</b></sub></a><br />翻译（zh_TW）</td>
    <td align="center"><a href="http://ivtune.net"><img src="https://avatars.githubusercontent.com/u/54385201?v=4" width="100px;" alt=""/><br /><sub><b>karin722</b></sub></a><br />翻译（ja）</td>
    <td align="center"><a href="http://archman.fun"><img src="https://avatars.githubusercontent.com/u/68731023?v=4" width="100px;" alt=""/><br /><sub><b>Romani-Archman</b></sub></a><br />文档</td>
    <td align="center"><a href="https://github.com/itzXian"><img src="https://avatars.githubusercontent.com/u/34748039?v=4" width="100px;" alt=""/><br /><sub><b>Xian</b></sub></a><br />翻译（en_US）</td>
    <td align="center"><a href="https://github.com/ReikiAigawara"><img src="https://avatars.githubusercontent.com/u/66962815?v=4" width="100px;" alt=""/><br /><sub><b>Reiki Aigawara</b></sub></a><br />翻译（id_ID）</td>
  </tr>
</table>

欢迎通过 Pull Request 参与代码、界面与多语言翻译贡献。

特别鸣谢 [pixez-flutter](https://github.com/Notsfsssf/pixez-flutter)：PixEz 原版 Flutter 客户端。
特别鸣谢 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)：Xiaomi HyperOS 风格的 Compose 组件库。

***

## 社区与反馈

- 使用指南与常见问题：[FAQ](.github/FAQ.md)
- 邮件反馈：[PxezFeedBack@outlook.com](mailto:PxezFeedBack@outlook.com)

***

## 免责声明

1. **非官方客户端声明**：PixEz MIUIX 由开源社区与个人开发者独立开发，目的为学习、研究与技术探索。本项目与 pixiv Inc. 及其关联公司无商业关联、投资关系或官方合作。本项目的名称、标识及内容均不代表 pixiv Inc. 的官方立场。
2. **知识产权与版权归属**：本应用展示的插画、漫画、小说、动图（Ugoira）与 Pixivision 特辑，版权均归原作者及 pixiv Inc. 所有。用户获取或下载的内容，仅供个人非商业性学习、鉴赏与交流使用。严禁用于商业用途、未经授权的二次分发或其他侵权行为。
3. **网络与安全合规**：应用内置 DoH 域名解析与可选图源镜像，仅用于网络通信研究与连通性改善。使用者应遵守所在国家及地区的法律法规，以及 pixiv 平台的服务条款（Terms of Service）。因不当使用引发的纠纷、损失或法律责任，由使用者自行承担。本项目开发者及贡献者不承担任何直接或连带责任。
4. **服务可用性与稳定性**：本项目开源免费，不保证应用及其内置服务持续可用或安全。开发者保留在不另行通知的情况下调整、中断或终止部分或全部功能的权利。
5. **第三方链接与内容**：本应用可能包含指向 pixiv 官方平台或其他第三方网站的链接及引用。外部资源由其各自所有者独立运营与负责。本项目对第三方内容与服务的准确性、合法性或安全性不作保证。

***

## 开源协议

本项目遵循 [GPL-3.0 License](LICENSE) 开源协议。
