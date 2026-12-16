# PixEz MIUIX

<img src="compose-miuix/shared/src/main/res/drawable-nodpi/ic_pixez_logo.png" alt="PixEz MIUIX" width="96" height="96" />

基于 Kotlin 与 Jetpack Compose 的 Pixiv 第三方客户端，支持 HyperOS（MIUIX）与 ColorOS（COUI）两套界面。面向 Android 12（API 31）及以上的手机与平板。

[English](.github/README_en.md) · [Bahasa Indonesia](.github/README_id.md) · [使用指南与 FAQ](.github/FAQ.md) · [更新日志](CHANGELOG.md)

## 下载与安装

1. 打开 [GitHub Releases](https://github.com/137458/pixez-miuix/releases)，查看对应版本说明并下载 Android APK。
2. 在 Android 设备上打开 APK，按系统提示允许安装并完成安装。
3. 启动应用，完成引导并登录 Pixiv 账号。

当前维护平台为 Android。历史版本中的桌面安装包不代表当前平台支持。应用内版本、源码版本与已发布版本可能不同，下载时以 Release 页面为准。

## 主要功能

| 功能 | 说明 |
| :--- | :--- |
| 插画与漫画 | 推荐、搜索、排行榜、关注新作、多页作品、画师主页、系列与评论 |
| 收藏与追更 | 收藏标签、多账号切换、漫画系列追更及保存与收藏联动 |
| 看图与动图 | 全屏缩放、多页浏览、Ugoira 播放与倍速调整；动图保存为 ZIP |
| 小说 | 搜索、收藏、正文阅读、插画查看与阅读进度记忆 |
| 发现 | Pixivision 特辑与 SauceNAO 以图搜图 |
| 内容过滤 | 标签、画师、作品屏蔽，AI 作品过滤与分级内容遮罩 |
| 下载 | 原图保存、任务历史、失败重试，1～6 个并发任务，默认 2 个 |
| 保存设置 | 系统相册或自选目录、文件名模板与 JavaScript 命名脚本 |
| 外观 | 双皮肤、明暗主题、动态取色、平板布局与 13 种语言，含波斯语 RTL |
| 系统集成 | 桌面小组件、快捷设置搜索、应用内更新与设备支持时的系统级卡片转场 |

兼容网络模式使用 DoH，标准模式使用系统 DNS；另可配置图片源。可用性取决于实际网络环境，具体设置见 [网络说明](.github/FAQ.md#网络连接)。

## 界面预览

| 浏览界面 | 作品详情 |
| :---: | :---: |
| ![浏览界面预览](.github/preview/2.jpg) | ![作品详情预览](.github/preview/1.jpg) |

预览图仅展示界面示例。材质、导航栏和系统转场会随皮肤、Android 版本及设备能力变化。

## 使用入口

- 登录：通过浏览器完成 Pixiv 授权，也可使用 Refresh Token 或授权回调链接登录。
- 切换皮肤：设置 → 外观与显示 → 主题设置 → 界面皮肤。
- 保存作品：在详情页或长按菜单保存；路径、命名和并发数在下载设置中调整。
- 管理数据：通过更多设置导入或导出搜索历史、收藏标签、浏览历史和屏蔽数据。

操作路径、网络排错、下载限制和备份范围统一见 [FAQ](.github/FAQ.md)。

## 源码与开发

仓库只维护 Android 原生工程。目录名 `compose-miuix/` 保留为 Gradle 根目录，工程已不包含 Flutter 或桌面源集。

```text
.
|-- compose-miuix/
|   |-- composeApp/             Android 入口、资源、小组件与 APK 配置
|   |-- shared/                 业务、持久化、网络、双皮肤 UI 与 JVM 单测
|   |-- system-animation-stubs/ 系统转场编译期 Java 桩
|   `-- gradle/                 Wrapper、依赖目录与校验元数据
|-- .github/                    FAQ、翻译 README、预览与公告资源
|-- AGENTS.md                   工程约束与构建验证命令
|-- CHANGELOG.md                未发布变更与历史版本
|-- GEMINI.md                   Agent 入口转发
|-- LICENSE                     GPL-3.0 许可正文
`-- README.md
```

构建环境、PowerShell 与 POSIX 命令、APK 路径及签名要求统一见 [构建与验证](AGENTS.md#build-and-test)。依赖版本以 [版本目录](compose-miuix/gradle/libs.versions.toml) 为准，应用版本以 [打包配置](compose-miuix/composeApp/build.gradle.kts) 为准。

提交代码前遵循 [开发约束](AGENTS.md#development-rules)。业务修改应先添加有效测试，双皮肤复用业务逻辑，新增文案同步所有语言。项目目前使用本地构建与测试。

## 贡献与鸣谢

欢迎通过 Pull Request 参与代码、文档与翻译维护。

| 贡献者 | 贡献 |
| :--- | :--- |
| [137458（Rosemary）](https://github.com/137458) | 重制版代码与界面 |
| [Perol_Notsfsssf](https://github.com/Notsfsssf) | 原版 PixEz |
| [Skimige](https://xyx.moe) | 文档 |
| [Tragic Life](https://github.com/TragicLifeHu) | 繁体中文翻译 |
| [karin722](http://ivtune.net) | 日语翻译 |
| [Romani-Archman](http://archman.fun) | 文档 |
| [Xian](https://github.com/itzXian) | 英语翻译 |
| [Reiki Aigawara](https://github.com/ReikiAigawara) | 印尼语翻译 |

感谢 [pixez-flutter](https://github.com/Notsfsssf/pixez-flutter)、[MIUIX](https://github.com/compose-miuix-ui/miuix) 与 [COUI](https://github.com/itoseo/coui-kit) 提供原版参考和组件支持。

## 反馈

使用问题先查阅 [FAQ](.github/FAQ.md)。反馈缺陷时附上应用版本、Android 版本、设备型号、所用皮肤和复现步骤，并移除账号凭据。

- [GitHub Issues](https://github.com/137458/pixez-miuix/issues)
- [反馈邮箱](mailto:PxezFeedBack@outlook.com)

## 声明与许可

本项目是社区维护的非官方客户端，与 pixiv Inc. 无官方关联。作品版权归各自权利人所有，下载和使用时请尊重作者授权及平台规则。

项目按 [GPL-3.0](LICENSE) 开源。应用依赖的外部服务可能变化，功能可用性以实际运行情况为准。
