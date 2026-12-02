package com.perol.pixez.shared.ui.navigation

import com.perol.pixez.shared.data.model.SpotlightArticle
import com.perol.pixez.shared.ui.navigation.animation.TransitionTarget
import com.perol.pixez.shared.ui.navigation.animation.TransitionTargetKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 序列化判别符共用前缀：平移前 [Config] 嵌套于 RootComponent 时的包级 FQN 前缀。 */
private const val LEGACY_CONFIG_SERIAL_PREFIX = "com.perol.pixez.shared.ui.navigation.RootComponent.Config."

/**
 * 应用路由配置（中-6a 自 [RootComponent] 平移为顶层类）：childStack 的 child 实例，
 * 可序列化以支持状态保存。子类声明顺序保持平移前原样（纯移动，不重排）。
 *
 * 兼容性：sealed 子类序列化默认携带 `type` 判别符（值为类 FQN）。平移前判别符为
 * `com.perol.pixez.shared.ui.navigation.RootComponent.Config.X`，为保持 Android
 * savedInstanceState（Essenty StateKeeper）跨版本恢复的 wire format 不变，各子类以
 * `@SerialName` 显式钉住平移前 FQN；后续再调整嵌套位置时同步维护。
 *
 * 按域索引：
 * - 一级页面：[Main]
 * - 作品域：[IllustDetail] [Comments] [RelatedIllusts] [IllustSeries] [SpotlightDetail]
 * - 用户域：[UserDetail] [UserFollowList] [UserFollowerList] [RecomUserList] [AccountEdit] [AccountManage]
 * - 小说域：[Novel] [NovelViewer]
 * - 搜索与历史：[Search] [History] [DownloadHistory] [DownloadTask] [DataExport] [BookTag] [Board]
 * - 设置域：[Settings] [Shield] [AISetting] [ThemeSetting] [NetworkSetting] [DownloadSetting]
 *   [LayoutSetting] [LanguageSetting] [WidgetRecommendSetting] [InteractionSetting] [UpdateSetting]
 *   [QualitySetting] [CopyTextSetting] [WelcomePageSetting]
 * - 其他：[Guide] [About] [Thanks] [Login]
 */
@Serializable
sealed class Config {
    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Main")
    data class Main(val tab: RootComponent.MainTab) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "IllustDetail")
    data class IllustDetail(val illustId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UserDetail")
    data class UserDetail(val userId: Long, val initialTab: Int = 0) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "SpotlightDetail")
    data class SpotlightDetail(val article: SpotlightArticle) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Guide")
    data object Guide : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Settings")
    data object Settings : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "About")
    data object About : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "BookTag")
    data object BookTag : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Thanks")
    data object Thanks : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Login")
    data object Login : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Comments")
    data class Comments(val illustId: Long, val isNovel: Boolean = false) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "RelatedIllusts")
    data class RelatedIllusts(val illustId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "IllustSeries")
    data class IllustSeries(val seriesId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UserFollowList")
    data class UserFollowList(val userId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UserFollowerList")
    data class UserFollowerList(val userId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UserRelatedList")
    data class UserRelatedList(val userId: Long) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UserNovelList")
    data class UserNovelList(val userId: Long, val authorName: String = "") : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "RecomUserList")
    data object RecomUserList : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Search")
    data class Search(val query: String) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "DownloadHistory")
    data object DownloadHistory : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Shield")
    data object Shield : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "AISetting")
    data class AISetting(val showAI: Boolean) : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "ThemeSetting")
    data object ThemeSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "NetworkSetting")
    data object NetworkSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "DownloadSetting")
    data object DownloadSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "LayoutSetting")
    data object LayoutSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "LanguageSetting")
    data object LanguageSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "WidgetRecommendSetting")
    data object WidgetRecommendSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "InteractionSetting")
    data object InteractionSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "UpdateSetting")
    data object UpdateSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "AccountEdit")
    data object AccountEdit : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "History")
    data object History : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "DownloadTask")
    data object DownloadTask : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "DataExport")
    data object DataExport : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Board")
    data object Board : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "QualitySetting")
    data object QualitySetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "CopyTextSetting")
    data object CopyTextSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "WelcomePageSetting")
    data object WelcomePageSetting : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "AccountManage")
    data object AccountManage : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "Novel")
    data object Novel : Config()

    @Serializable
    @SerialName(LEGACY_CONFIG_SERIAL_PREFIX + "NovelViewer")
    data class NovelViewer(val novelId: Long) : Config()
}

/** 将特辑文章映射为稳定的卡片转场数字标识。 */
internal fun SpotlightArticle.transitionTargetId(): Long =
    if (id > 0L) id else (articleUrl.hashCode().toLong() and 0x7FFF_FFFFL).coerceAtLeast(1L)

/** 把路由配置映射为卡片展开转场目标；通用容器页分配稳定唯一 ID，其余页面返回 null。 */
internal fun Config.toTransitionTarget(): TransitionTarget? = when (this) {
    is Config.IllustDetail -> TransitionTarget(TransitionTargetKind.Illust, illustId)
    is Config.NovelViewer -> TransitionTarget(TransitionTargetKind.Novel, novelId)
    is Config.SpotlightDetail -> TransitionTarget(TransitionTargetKind.Spotlight, article.transitionTargetId())
    is Config.UserDetail -> TransitionTarget(TransitionTargetKind.User, userId)
    is Config.Comments -> TransitionTarget(
        if (isNovel) TransitionTargetKind.NovelComments else TransitionTargetKind.Comments,
        illustId,
    )
    is Config.Search -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.SEARCH)
    Config.Settings -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.SETTINGS)
    Config.ThemeSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.THEME_SETTING)
    Config.InteractionSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.INTERACTION_SETTING)
    Config.LayoutSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.LAYOUT_SETTING)
    Config.QualitySetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.QUALITY_SETTING)
    Config.NetworkSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.NETWORK_SETTING)
    Config.DownloadSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.DOWNLOAD_SETTING)
    Config.LanguageSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.LANGUAGE_SETTING)
    Config.WidgetRecommendSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.WIDGET_RECOMMEND_SETTING)
    Config.CopyTextSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.COPY_TEXT_SETTING)
    Config.WelcomePageSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.WELCOME_PAGE_SETTING)
    Config.UpdateSetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.UPDATE_SETTING)
    is Config.AISetting -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.AI_SETTING)
    Config.Shield -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.SHIELD)
    Config.About -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.ABOUT)
    Config.Thanks -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.THANKS)
    Config.Board -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.BOARD)
    Config.History -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.HISTORY)
    Config.DownloadTask -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.DOWNLOAD_TASK)
    Config.DownloadHistory -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.DOWNLOAD_HISTORY)
    Config.BookTag -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.BOOK_TAG)
    Config.DataExport -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.DATA_EXPORT)
    Config.AccountEdit -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.ACCOUNT_EDIT)
    Config.AccountManage -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.ACCOUNT_MANAGE)
    is Config.RelatedIllusts -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.RELATED_ILLUSTS_BASE + (illustId and 0x7FFF_FFFFL))
    is Config.IllustSeries -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.ILLUST_SERIES_BASE + (seriesId and 0x7FFF_FFFFL))
    is Config.UserFollowList -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.USER_FOLLOW_BASE + (userId and 0x7FFF_FFFFL))
    is Config.UserFollowerList -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.USER_FOLLOWER_BASE + (userId and 0x7FFF_FFFFL))
    is Config.UserRelatedList -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.USER_RELATED_BASE + (userId and 0x7FFF_FFFFL))
    is Config.UserNovelList -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.USER_NOVEL_BASE + (userId and 0x7FFF_FFFFL))
    Config.RecomUserList -> TransitionTarget(TransitionTargetKind.Container, ContainerTargetIds.RECOM_USER_LIST)
    else -> null
}

/** 通用容器路由的稳定数字标识空间，互不冲突。 */
internal object ContainerTargetIds {
    const val SEARCH = 1L
    const val SETTINGS = 2L
    const val THEME_SETTING = 3L
    const val INTERACTION_SETTING = 4L
    const val LAYOUT_SETTING = 5L
    const val QUALITY_SETTING = 6L
    const val NETWORK_SETTING = 7L
    const val DOWNLOAD_SETTING = 8L
    const val LANGUAGE_SETTING = 9L
    const val WIDGET_RECOMMEND_SETTING = 10L
    const val COPY_TEXT_SETTING = 11L
    const val WELCOME_PAGE_SETTING = 12L
    const val UPDATE_SETTING = 13L
    const val AI_SETTING = 14L
    const val SHIELD = 15L
    const val ABOUT = 16L
    const val THANKS = 17L
    const val BOARD = 18L
    const val HISTORY = 19L
    const val DOWNLOAD_TASK = 20L
    const val DOWNLOAD_HISTORY = 21L
    const val BOOK_TAG = 22L
    const val DATA_EXPORT = 23L
    const val ACCOUNT_EDIT = 24L
    const val ACCOUNT_MANAGE = 25L
    const val RECOM_USER_LIST = 26L
    const val RELATED_ILLUSTS_BASE = 1_000_000_000L
    const val ILLUST_SERIES_BASE = 2_000_000_000L
    const val USER_FOLLOW_BASE = 3_000_000_000L
    const val USER_FOLLOWER_BASE = 4_000_000_000L
    const val USER_RELATED_BASE = 5_000_000_000L
    const val USER_NOVEL_BASE = 6_000_000_000L
}

/** 是否采用自底向上模态弹出及下拉跟手关闭转场。 */
internal fun Config.isModalRoute(): Boolean = false

/** 判断该路由是否使用主内容窗口（IllustDetailActivity）；其余通用容器使用 NavigationCardActivity。 */
fun Config.isPrimaryContentWindow(): Boolean =
    this is Config.IllustDetail || this is Config.NovelViewer

private val windowConfigJson = Json { ignoreUnknownKeys = true }

/** 将 [Config] 编码为独立窗口 Intent 可传输的字符串。 */
fun encodeWindowConfig(config: Config): String =
    windowConfigJson.encodeToString(Config.serializer(), config)

/** 从独立窗口 Intent 字符串解码 [Config]，解析失败返回 null。 */
fun decodeWindowConfig(raw: String?): Config? =
    raw?.let { runCatching { windowConfigJson.decodeFromString(Config.serializer(), it) }.getOrNull() }
