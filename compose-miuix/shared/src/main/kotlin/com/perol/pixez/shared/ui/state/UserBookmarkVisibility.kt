package com.perol.pixez.shared.ui.state

/**
 * 用户详情页收藏可见性判断。
 *
 * Pixiv 只对本人账号返回真实私密收藏；查看他人主页时接口会忽略 restrict=private 并回落到公开收藏，
 * 因此私密收藏入口必须只对本人展示，避免出现「可切换私密但内容仍是公开」的误导。
 */
internal fun visibleBookmarkRestrictCount(isCurrentUser: Boolean): Int =
    if (isCurrentUser) 2 else 1

/** 将收藏可见性下标收敛到当前用户可选的范围内。 */
internal fun sanitizeBookmarkRestrictIndex(isCurrentUser: Boolean, index: Int): Int =
    index.coerceIn(0, visibleBookmarkRestrictCount(isCurrentUser) - 1)
