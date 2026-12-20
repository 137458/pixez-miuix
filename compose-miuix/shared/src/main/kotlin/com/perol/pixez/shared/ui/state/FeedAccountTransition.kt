package com.perol.pixez.shared.ui.state

/**
 * 推荐/动态列表在登录态变化时的账号身份迁移结果。
 *
 * 页面从二级页返回时组合会被重建：登录态经 rememberSaveable 保留，而账号对象需要重新异步读取。
 * 若在账号尚未读回时把「null -> 当前账号」误判为切号，就会清空并重拉列表。本枚举把该类瞬态
 * 与真正的账号切换区分开。
 */
internal enum class FeedAccountTransition {
    /** 登录态或账号身份尚未就绪，本轮不得改动列表。 */
    Wait,

    /** 首次解析账号身份，仅记录基线，不重置列表。 */
    Initialize,

    /** 账号身份发生变化，需要清空并按新账号重拉。 */
    Switch,

    /** 账号身份与基线一致，保持现有列表。 */
    Keep,
}

/**
 * 解析本轮账号迁移结果。
 *
 * @param isLoggedIn 当前登录态；null 表示静默恢复中，需等待。
 * @param currentAccountId 当前账号 ID；已登录但为 null 表示账号仍在异步读取。
 * @param loadedAccountId 上次处理的账号 ID（跨组合保留）。
 * @param loadedIsLoggedIn 上次加载列表时的登录态（账号行可能仍在但凭证已失效）。
 * @param accountResolved 是否已有可比较的账号基线。
 */
internal fun resolveFeedAccountTransition(
    isLoggedIn: Boolean?,
    currentAccountId: String?,
    loadedAccountId: String?,
    loadedIsLoggedIn: Boolean?,
    accountResolved: Boolean,
): FeedAccountTransition = when {
    // 登录态未决（静默恢复中）：保持现状，避免首帧误判。
    isLoggedIn == null -> FeedAccountTransition.Wait
    // 已登录但账号对象尚未读回：返回页面时的正常瞬态，绝不能当成切号。
    isLoggedIn && currentAccountId == null -> FeedAccountTransition.Wait
    // 首次拿到可比较的账号身份：只建立基线。
    !accountResolved -> FeedAccountTransition.Initialize
    // 同一账号可能从有效凭证变为登出态，或恢复有效凭证，列表内容仍需按登录态重载。
    loadedIsLoggedIn != isLoggedIn -> FeedAccountTransition.Switch
    loadedAccountId != currentAccountId -> FeedAccountTransition.Switch
    else -> FeedAccountTransition.Keep
}
