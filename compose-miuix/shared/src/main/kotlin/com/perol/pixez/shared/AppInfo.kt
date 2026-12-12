package com.perol.pixez.shared

/**
 * 应用级静态信息，避免版本号、名称等散落在多个屏幕中。
 * 注意：VERSION_NAME 是应用内自报版本（更新检查、关于页、User-Agent 的唯一来源），
 * 发版时必须与 composeApp/build.gradle.kts 的 versionName 同步升级，
 * 守护测试见 shared/src/test 的 AppInfoVersionParityTest。
 */
object AppInfo {
    const val VERSION_NAME = "0.9.112.0-miuix"

    val CURRENT_CHANGELOG = """
        ## 新增

        - 新增了系统级原生窗口卡片展开与返回转场（支持标准 ITGSA、ColorOS 无缝、OriginOS OneShot 与 HyperOS 圆角协议），并可在交互设置中切换或关闭。
        - 新增了「保存模式」切换（系统相册 MediaStore 与存储访问框架自选目录）与「脚本文件名」功能（支持 JavaScript 脚本试跑与校验）。
        - 新增了「长按保存确认」开关、详情页标签长按收藏入口、收藏标签多选弹窗以及「更多设置」二级页面。

        ## 修复

        - 修复了边缘作品卡片与 ColorOS 底栏按钮触发系统转场受限或落点错位、以及高版本设备转场不可用与异常卡死的问题。
        - 修复了 HyperOS 与 ColorOS 双皮肤个人主页顶部模糊缺失、标签首次切换无指示器动画、详情页「更多」菜单及全屏看图器返回误退出的问题。
        - 修复了未登录重复弹窗、二级设置页返回闪色、列表返回后重复刷新、非幂等请求误重试、自定义图源地址拼写及目录显示异常等问题。

        ## 优化

        - 优化了双皮肤的个人主页折叠吸顶头部、玻璃弹窗样式、标签栏与设置页卡片间距，并合并简化单选项设置入口。
        - 优化了系统级卡片转场回弹反馈与安全视口保护，提升了 ColorOS 皮肤浮动底栏与瀑布流的滑动渲染流畅度。
        - 移除了无效的 ECH 网络档位并同步更新小组件「关注用户新作」推荐配置，历史设置自动兼容迁移。
    """.trimIndent()
}
