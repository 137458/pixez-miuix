package com.perol.pixez.android

import android.content.Context
import android.content.Intent
import com.perol.pixez.shared.ui.navigation.Config
import com.perol.pixez.shared.ui.navigation.encodeWindowConfig

/**
 * 通用导航容器独立窗口：承接非主内容（搜索、设置、用户主页、特辑、历史、下载等）的系统级卡片转场。
 * 继承 [IllustDetailActivity] 复用同一套 Decompose 根栈、返回落点刷新与 onExitRoot 关闭生命周期，
 * 启动时附带 [Intent.FLAG_ACTIVITY_NO_USER_ACTION] 避免误触发父窗口用户离开回调。
 */
class NavigationCardActivity : IllustDetailActivity() {
    companion object {
        fun createIntent(context: Context, config: Config): Intent =
            Intent(context, NavigationCardActivity::class.java)
                .putExtra(EXTRA_CONFIG_JSON, encodeWindowConfig(config))
                .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}
