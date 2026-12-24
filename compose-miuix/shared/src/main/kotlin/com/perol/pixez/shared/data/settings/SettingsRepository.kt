package com.perol.pixez.shared.data.settings
import com.perol.pixez.shared.network.HttpEngineDefaults
import com.russhwolf.settings.Settings
import com.russhwolf.settings.get
import com.russhwolf.settings.set
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * 用户设置仓库，桥接旧 Flutter 应用的 SharedPreferences / NSUserDefaults。
 *
 * 当前只暴露 M2 阶段最常用的设置项；其余键通过 [Settings] 的泛型 get/set 访问。
 * 读取时兼容旧版 `shared_preferences` 生成的 `flutter.` 前缀键，写入统一使用新键。
 * 默认值与旧版 `lib/store/user_setting.dart` 保持一致。
 */
class SettingsRepository(
    private val settings: Settings,
) {
    private val _changeVersion = MutableStateFlow(0)

    /**
     * 全局设置版本号（[StateFlow]）：任何设置写入（[notifyChanged]）自增，供 UI 订阅全局重组（主题、画质、语言等）。
     * [notifyFilterChanged] 会连带自增本版本号——过滤事件是全局事件子集。
     * UI 消费点经 collectAsState 订阅；非组合环境（过滤状态机、单测）直读 [StateFlow.value]。
     */
    val changeVersion: StateFlow<Int> = _changeVersion.asStateFlow()

    private val _filterChangeVersion = MutableStateFlow(0)

    /**
     * 过滤条件版本号（[StateFlow]）：仅过滤口径变化时经 [notifyFilterChanged] 自增
     * （R-18/AI 过滤开关、长按屏蔽作品/画师、屏蔽标签）。
     * 语义与 [changeVersion] 分层为「全局版 + 过滤版」：列表页（Hello/Ranking 等）监听本版本号，
     * 对已持有的原始列表本地重过滤（FilterableIllustListState.refilterIfChanged），零网络成本。
     */
    val filterChangeVersion: StateFlow<Int> = _filterChangeVersion.asStateFlow()

    fun notifyChanged() {
        _changeVersion.update { it + 1 }
    }

    /** 返回底层设置存储（响应式 UI 通过 [changeVersion] 订阅变更）。 */
    private fun tracked(): Settings = settings

    fun notifyFilterChanged() {
        _filterChangeVersion.update { it + 1 }
        notifyChanged()
    }

    // region 画质与网络
    var zoomQuality: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.ZOOM_QUALITY, 0)
        set(value) { settings[SettingsKeys.ZOOM_QUALITY] = value; notifyChanged() }

    var feedPreviewQuality: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.FEED_PREVIEW_QUALITY, 0)
        set(value) { settings[SettingsKeys.FEED_PREVIEW_QUALITY] = value; notifyChanged() }

    var pictureQuality: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.PICTURE_QUALITY, 0)
        set(value) { settings[SettingsKeys.PICTURE_QUALITY] = value; notifyChanged() }

    var mangaQuality: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.MANGA_QUALITY, 0)
        set(value) { settings[SettingsKeys.MANGA_QUALITY] = value; notifyChanged() }

    var pictureSource: String
        get() = tracked().getStringWithLegacyFallback(
            SettingsKeys.PICTURE_SOURCE,
            DEFAULT_PICTURE_SOURCE,
        )
        set(value) { settings[SettingsKeys.PICTURE_SOURCE] = value; notifyChanged() }

    var apiNetworkMode: String
        get() = normalizeNetworkMode(
            tracked().getStringWithLegacyFallback(
                SettingsKeys.API_NETWORK_MODE,
                DEFAULT_NETWORK_MODE,
            ),
        )
        set(value) { settings[SettingsKeys.API_NETWORK_MODE] = normalizeNetworkMode(value); notifyChanged() }

    var oauthNetworkMode: String
        get() = normalizeNetworkMode(
            tracked().getStringWithLegacyFallback(
                SettingsKeys.OAUTH_NETWORK_MODE,
                DEFAULT_NETWORK_MODE,
            ),
        )
        set(value) { settings[SettingsKeys.OAUTH_NETWORK_MODE] = normalizeNetworkMode(value); notifyChanged() }

    // region 主题与显示
    var themeMode: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.THEME_MODE, 0)
        set(value) { settings[SettingsKeys.THEME_MODE] = value; notifyChanged() }

    /**
     * 界面皮肤索引：0=HyperOS（MIUIX），1=ColorOS（COUI）。
     * COUI 只在 Android 提供，Desktop 读取到该值时由 UI 层强制回退 HyperOS。
     */
    var uiSkinIndex: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.UI_SKIN, 0).coerceIn(0, 1)
        set(value) { settings[SettingsKeys.UI_SKIN] = value.coerceIn(0, 1); notifyChanged() }

    var useDynamicColor: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.USE_DYNAMIC_COLOR, false)
        set(value) { settings[SettingsKeys.USE_DYNAMIC_COLOR] = value; notifyChanged() }

    var seedColor: Int?
        get() = tracked().getIntWithLegacyFallbackOrNull(SettingsKeys.SEED_COLOR)
        set(value) { settings[SettingsKeys.SEED_COLOR] = value; notifyChanged() }

    var isAmoled: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.IS_AMOLED, false)
        set(value) { settings[SettingsKeys.IS_AMOLED] = value; notifyChanged() }

    /**
     * 主题调色板风格存储值（默认 `"tonal_spot"`）。
     * 读写均归一化：未知值与空值回落 `"tonal_spot"`。
     */
    var themePaletteStyle: String
        get() = ThemePalettePreference
            .fromStorageValue(tracked().getStringWithLegacyFallbackOrNull(SettingsKeys.THEME_PALETTE_STYLE))
            .storageValue
        set(value) {
            val normalized = ThemePalettePreference.fromStorageValue(value).storageValue
            settings[SettingsKeys.THEME_PALETTE_STYLE] = normalized
            notifyChanged()
        }

    /** 读取强类型主题调色板风格偏好。 */
    var themePalettePreference: ThemePalettePreference
        get() = ThemePalettePreference.fromStorageValue(themePaletteStyle)
        set(value) {
            themePaletteStyle = value.storageValue
        }

    /**
     * 主题色彩规范版本存储值（默认 `"spec_2021"`）。
     * 读写均归一化：未知值与空值回落 `"spec_2021"`。
     */
    var themeColorSpec: String
        get() = ThemeColorSpecPreference
            .fromStorageValue(tracked().getStringWithLegacyFallbackOrNull(SettingsKeys.THEME_COLOR_SPEC))
            .storageValue
        set(value) {
            val normalized = ThemeColorSpecPreference.fromStorageValue(value).storageValue
            settings[SettingsKeys.THEME_COLOR_SPEC] = normalized
            notifyChanged()
        }

    /** 读取强类型主题色彩规范偏好。 */
    var themeColorSpecPreference: ThemeColorSpecPreference
        get() = ThemeColorSpecPreference.fromStorageValue(themeColorSpec)
        set(value) {
            themeColorSpec = value.storageValue
        }

    // region 保存与下载
    /**
     * 保存方式：0 = MediaStore 系统相册；1 = SAF 自选目录。
     * 历史取值 2（旧 helpless 绝对路径）在 Android 11+ 分区存储下不可用，读写一律归一为 0（MediaStore）。
     * 旧版 is_helplessway 回退逻辑保留：true（旧绝对路径）-> 0（MediaStore），false（旧安全模式）-> 1（SAF）。
     */
    var saveMode: Int
        get() {
            // 旧版首次安装默认 0；若曾经设置过 is_helplessway，则按旧逻辑回退
            val explicit: Int? = settings[SettingsKeys.SAVE_MODE]
            if (explicit != null) return normalizeSaveMode(explicit)
            val isHelplessWay: Boolean? = settings.getBooleanWithLegacyFallbackOrNull(
                SettingsKeys.IS_HELPLESS_WAY,
            )
            return when (isHelplessWay) {
                false -> SAVE_MODE_SAF
                else -> SAVE_MODE_MEDIA_STORE
            }
        }
        set(value) {
            // Multiplatform Settings 各平台底层（SharedPreferences.Editor/NSUserDefaults 等）
            // 对连续写入已做事务或延迟提交，先删旧键再写新键，避免异常路径下旧键残留导致读取歧义。
            settings.remove(SettingsKeys.IS_HELPLESS_WAY)
            settings[SettingsKeys.SAVE_MODE] = normalizeSaveMode(value)
            notifyChanged()
        }

    var storePath: String?
        get() = tracked().getStringWithLegacyFallbackOrNull(SettingsKeys.STORE_PATH)
        set(value) { settings[SettingsKeys.STORE_PATH] = value; notifyChanged() }

    var singleFolder: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.SINGLE_FOLDER, false)
        set(value) { settings[SettingsKeys.SINGLE_FOLDER] = value; notifyChanged() }

    var maxRunningTask: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.MAX_RUNNING_TASK, 2)
        set(value) { settings[SettingsKeys.MAX_RUNNING_TASK] = value; notifyChanged() }

    /**
     * 保存格式模板，用于非脚本文件名模式。
     * 默认与原 Flutter 版一致：{illust_id}_p{part}。
     */
    var format: String
        get() = tracked().getStringWithLegacyFallback(
            SettingsKeys.SAVE_FORMAT,
            DEFAULT_SAVE_FORMAT,
        )
        set(value) { settings[SettingsKeys.SAVE_FORMAT] = value.trim() ; notifyChanged() }

    /**
     * 是否使用脚本文件名（file_name_eval）。
     * 旧版 Flutter 用 int 0/1 存储，读取时兼容转换；新版统一用布尔值存储。
     */
    var fileNameEval: Boolean
        get() = tracked().getBooleanWithIntLegacyFallback(
            SettingsKeys.FILE_NAME_EVAL_LEGACY,
            false,
        )
        set(value) { settings[SettingsKeys.FILE_NAME_EVAL_LEGACY] = value; notifyChanged() }

    /**
     * 脚本文件名代码（name_eval）。开启 fileNameEval 后由该脚本计算文件名。
     */
    var nameEval: String
        get() = tracked().getStringWithLegacyFallback(SettingsKeys.NAME_EVAL, "")
        set(value) { settings[SettingsKeys.NAME_EVAL] = value; notifyChanged() }

    /**
     * R18 作品是否保存到独立文件夹。
     */
    var overSanityLevelFolder: Boolean
        get() = tracked().getBooleanWithLegacyFallback(
            SettingsKeys.IS_OVER_SANITY_LEVEL_FOLDER,
            false,
        )
        set(value) { settings[SettingsKeys.IS_OVER_SANITY_LEVEL_FOLDER] = value; notifyChanged() }

    // region 通用
    var languageNum: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.LANGUAGE_NUM, 0)
        set(value) { settings[SettingsKeys.LANGUAGE_NUM] = value; notifyChanged() }

    /**
     * 是否已完成初次启动向导流程。
     * 旧版 Flutter 中 guide_enable 为 false 时表示向导已完成；null 表示尚未执行向导。
     */
    var hasCompletedGuide: Boolean
        get() {
            val legacy = settings.getBooleanWithLegacyFallbackOrNull(SettingsKeys.GUIDE_ENABLE)
            return legacy != null && !legacy
        }
        set(value) {
            settings[SettingsKeys.GUIDE_ENABLE] = !value
            notifyChanged()
        }

    var welcomePageType: String
        get() = tracked().getStringWithLegacyFallback(
            SettingsKeys.WELCOME_PAGE_TYPE,
            DEFAULT_WELCOME_PAGE_TYPE,
        )
        set(value) { settings[SettingsKeys.WELCOME_PAGE_TYPE] = value; notifyChanged() }

    var nsfwMask: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.NSFW_MASK, false)
        set(value) { settings[SettingsKeys.NSFW_MASK] = value; notifyFilterChanged() }

    /**
     * 是否本地过滤 AI 生成作品（illust_ai_type == 2）。
     * 对应旧 Flutter mute_store 中的 `ban_ai_illust`。
     */
    var banAIIllust: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.BAN_AI_ILLUST, false)
        set(value) { settings[SettingsKeys.BAN_AI_ILLUST] = value; notifyFilterChanged() }

    var defaultPrivateLike: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.DEFAULT_PRIVATE_LIKE, false)
        set(value) { settings[SettingsKeys.DEFAULT_PRIVATE_LIKE] = value; notifyChanged() }

    /**
     * 收藏后自动保存作品。
     */
    var saveAfterStar: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.SAVE_AFTER_STAR, false)
        set(value) { settings[SettingsKeys.SAVE_AFTER_STAR] = value; notifyChanged() }

    /**
     * 保存后自动收藏作品。
     */
    var starAfterSave: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.STAR_AFTER_SAVE, false)
        set(value) { settings[SettingsKeys.STAR_AFTER_SAVE] = value; notifyChanged() }

    /**
     * 长按保存时显示确认。
     */
    var longPressSaveConfirm: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.LONG_PRESS_SAVE_CONFIRM, false)
        set(value) { settings[SettingsKeys.LONG_PRESS_SAVE_CONFIRM] = value; notifyChanged() }

    // region 搜索设置
    var searchSort: String
        get() = tracked().getStringWithLegacyFallback(SettingsKeys.SEARCH_SORT, "date_desc")
        set(value) { settings[SettingsKeys.SEARCH_SORT] = value; notifyChanged() }

    var searchTarget: String
        get() = tracked().getStringWithLegacyFallback(SettingsKeys.SEARCH_TARGET, "partial_match_for_tags")
        set(value) { settings[SettingsKeys.SEARCH_TARGET] = value; notifyChanged() }

    var searchAiType: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.SEARCH_AI_TYPE, 0)
        set(value) { settings[SettingsKeys.SEARCH_AI_TYPE] = value; notifyChanged() }

    var searchBookmarkThreshold: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.SEARCH_BOOKMARK_THRESHOLD, 0)
        set(value) { settings[SettingsKeys.SEARCH_BOOKMARK_THRESHOLD] = value; notifyChanged() }

    var searchUgoiraFilter: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.SEARCH_UGOIRA_FILTER, 0)
        set(value) { settings[SettingsKeys.SEARCH_UGOIRA_FILTER] = value; notifyChanged() }

    var activeUserId: String?
        get() = tracked().getStringWithLegacyFallbackOrNull(SettingsKeys.ACTIVE_USER_ID)
        set(value) {
            if (value != null) {
                settings[SettingsKeys.ACTIVE_USER_ID] = value
            } else {
                settings.remove(SettingsKeys.ACTIVE_USER_ID)
            }
            notifyChanged()
        }


    var searchStartDate: String
        get() = tracked().getStringWithLegacyFallback(SettingsKeys.SEARCH_START_DATE, "")
        set(value) { settings[SettingsKeys.SEARCH_START_DATE] = value; notifyChanged() }

    var searchEndDate: String
        get() = tracked().getStringWithLegacyFallback(SettingsKeys.SEARCH_END_DATE, "")
        set(value) { settings[SettingsKeys.SEARCH_END_DATE] = value; notifyChanged() }

    var searchHistory: List<String>
        get() {
            val raw = settings.getStringWithLegacyFallback(SettingsKeys.SEARCH_HISTORY, "")
            if (raw.isBlank()) return emptyList()
            return try {
                Json.decodeFromString(ListSerializer(String.serializer()), raw)
            } catch (_: Exception) {
                raw.split(",").filter { it.isNotBlank() }
            }
        }
        set(value) {
            val json = Json.encodeToString(ListSerializer(String.serializer()), value)
            settings[SettingsKeys.SEARCH_HISTORY] = json
            notifyChanged()
        }

    /**
     * 收藏作品时自动使用收藏标签。
     */
    var autoTagWhenStar: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.AUTO_TAG_WHEN_STAR, false)
        set(value) { settings[SettingsKeys.AUTO_TAG_WHEN_STAR] = value; notifyChanged() }

    /**
     * 桌面小部件推荐类型：recom / day / week / month / day_male / day_female / follow_illust。
     * 历史取值 news / follow 与 rank 一律经 [normalizeWidgetIllustType] 归一，未知值回落 recom。
     */
    var widgetIllustType: String
        get() = normalizeWidgetIllustType(
            tracked().getStringWithLegacyFallback(
                SettingsKeys.WIDGET_ILLUST_TYPE,
                DEFAULT_WIDGET_ILLUST_TYPE,
            ),
        )
        set(value) {
            settings[SettingsKeys.WIDGET_ILLUST_TYPE] = normalizeWidgetIllustType(value)
            notifyChanged()
        }

    /**
     * 桌面小部件独立图片代理源，为空时表示跟随全局设置。
     */
    var widgetPictureSource: String
        get() = tracked().getStringWithLegacyFallback(
            SettingsKeys.WIDGET_PICTURE_SOURCE,
            "",
        )
        set(value) {
            settings[SettingsKeys.WIDGET_PICTURE_SOURCE] = value
            notifyChanged()
        }

    /**
     * 是否限制 R18 内容展示（H 是不行的）。
     * 沿用旧版键 `h_is_not_allow`。
     */
    var hIsNotAllow: Boolean
        get() = tracked().getBooleanWithLegacyFallback(
            SettingsKeys.H_IS_NOT_ALLOW_LEGACY,
            false,
        )
        set(value) {
            settings[SettingsKeys.H_IS_NOT_ALLOW_LEGACY] = value
            notifyFilterChanged()
        }

    /**
     * 再次返回退出应用。
     */
    var isReturnAgainToExit: Boolean
        get() = tracked().getBooleanWithLegacyFallback(
            SettingsKeys.IS_RETURN_AGAIN_TO_EXIT,
            false,
        )
        set(value) { settings[SettingsKeys.IS_RETURN_AGAIN_TO_EXIT] = value; notifyChanged() }

    /**
     * 插画详情页左右滑动切换作品。
     */
    var swipeChangeArtwork: Boolean
        get() = tracked().getBooleanWithLegacyFallback(
            SettingsKeys.SWIPE_CHANGE_ARTWORK,
            true,
        )
        set(value) { settings[SettingsKeys.SWIPE_CHANGE_ARTWORK] = value; notifyChanged() }

    /**
     * 是否在 Feed 中显示 AI 生成标识。
     */
    var feedAIBadge: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.FEED_AI_BADGE, true)
        set(value) { settings[SettingsKeys.FEED_AI_BADGE] = value; notifyChanged() }

    /**
     * 收藏作品后自动关注画师。
     */
    var followAfterStar: Boolean
        get() = tracked().getBooleanWithLegacyFallback(
            SettingsKeys.IS_FOLLOW_AFTER_STAR,
            false,
        )
        set(value) { settings[SettingsKeys.IS_FOLLOW_AFTER_STAR] = value; notifyChanged() }

    /**
     * 竖屏是否启用按宽度自适应网格列数（默认开启，以实现全尺寸设备开箱自适应）。
     */
    var crossAdapt: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.CROSS_ADAPT, true)
        set(value) { settings[SettingsKeys.CROSS_ADAPT] = value; notifyChanged() }

    /**
     * 竖屏自适应宽度阈值（50-2160，默认 160dp：手机竖屏 2 列，平板/折叠屏 3~4 列，桌面 5~8 列）。
     */
    var crossAdapterWidth: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.CROSS_ADAPT_WIDTH, DEFAULT_CROSS_ADAPTER_WIDTH)
            .coerceIn(CROSS_ADAPTER_WIDTH_MIN, CROSS_ADAPTER_WIDTH_MAX)
        set(value) {
            settings[SettingsKeys.CROSS_ADAPT_WIDTH] = value.coerceIn(
                CROSS_ADAPTER_WIDTH_MIN,
                CROSS_ADAPTER_WIDTH_MAX,
            )
            notifyChanged()
        }

    /**
     * 横屏是否启用按宽度自适应网格列数（默认开启，以实现横屏/桌面自适应）。
     * 若未独立设置则回退读取竖屏/共用设置 CROSS_ADAPT。
     */
    var hCrossAdapt: Boolean
        get() = tracked().getBooleanWithKeyAndLegacyFallback(
            SettingsKeys.H_CROSS_ADAPT,
            SettingsKeys.CROSS_ADAPT,
            true,
        )
        set(value) { settings[SettingsKeys.H_CROSS_ADAPT] = value; notifyChanged() }

    /**
     * 横屏自适应宽度阈值（50-2160，默认 160dp）。
     * 若未独立设置则回退读取竖屏/共用设置 CROSS_ADAPT_WIDTH。
     */
    var hCrossAdapterWidth: Int
        get() = tracked().getIntWithKeyAndLegacyFallback(
            SettingsKeys.H_CROSS_ADAPT_WIDTH,
            SettingsKeys.CROSS_ADAPT_WIDTH,
            DEFAULT_CROSS_ADAPTER_WIDTH,
        ).coerceIn(CROSS_ADAPTER_WIDTH_MIN, CROSS_ADAPTER_WIDTH_MAX)
        set(value) {
            settings[SettingsKeys.H_CROSS_ADAPT_WIDTH] = value.coerceIn(
                CROSS_ADAPTER_WIDTH_MIN,
                CROSS_ADAPTER_WIDTH_MAX,
            )
            notifyChanged()
        }

    /**
     * 竖屏固定网格列数（2-6）。
     */
    var crossCount: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.CROSS_COUNT, 2)
            .coerceIn(CROSS_COUNT_MIN, CROSS_COUNT_MAX)
        set(value) {
            settings[SettingsKeys.CROSS_COUNT] = value.coerceIn(CROSS_COUNT_MIN, CROSS_COUNT_MAX)
            notifyChanged()
        }

    /**
     * 横屏固定网格列数（2-6）。
     */
    var hCrossCount: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.H_CROSS_COUNT, 2)
            .coerceIn(CROSS_COUNT_MIN, CROSS_COUNT_MAX)
        set(value) {
            settings[SettingsKeys.H_CROSS_COUNT] = value.coerceIn(CROSS_COUNT_MIN, CROSS_COUNT_MAX)
            notifyChanged()
        }

    /**
     * 是否启用悬浮底栏模式（Liquid Glass 悬浮胶囊底栏 vs 标准全宽毛玻璃底栏）。
     * 默认 true。
     */
    var useFloatingBottomBar: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.USE_FLOATING_BOTTOM_BAR, true)
        set(value) {
            settings[SettingsKeys.USE_FLOATING_BOTTOM_BAR] = value
            notifyChanged()
        }

    /**
     * MIUIX 皮肤悬浮底栏样式：0 = HyperOS 官方玻璃（默认），1 = iOS 液态玻璃胶囊。
     * 仅在 MIUIX 皮肤且开启悬浮底栏时生效，不影响 ColorOS 皮肤。
     */
    var miuixBottomBarStyle: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.MIUIX_BOTTOM_BAR_STYLE, 0)
        set(value) {
            settings[SettingsKeys.MIUIX_BOTTOM_BAR_STYLE] = value
            notifyChanged()
        }

    /**
     * 小说正文字体大小（sp），基准 16sp，范围 12sp ~ 28sp。
     */
    var novelFontSize: Float
        get() = tracked().getFloatWithLegacyFallback(SettingsKeys.NOVEL_FONT_SIZE, 16f)
        set(value) {
            settings[SettingsKeys.NOVEL_FONT_SIZE] = value
            notifyChanged()
        }

    /**
     * 收藏标签列表，用于作品收藏或搜索时快速选择标签。
     */
    var bookTagList: List<String>
        get() = getStringList(SettingsKeys.BOOK_TAG_LIST).orEmpty()
        set(value) { setStringList(SettingsKeys.BOOK_TAG_LIST, value) }

    var copyInfoText: String
        get() = tracked().getStringWithLegacyFallback(
            SettingsKeys.COPY_INFO_TEXT,
            DEFAULT_COPY_TEXT_FORMAT,
        )
        set(value) { settings[SettingsKeys.COPY_INFO_TEXT] = value; notifyChanged() }

    /**
     * 已忽略的版本号；当存在新版本且版本号与此值相同时跳过更新提醒。
     */
    var ignoreUpdateVersion: String?
        get() = tracked().getStringWithLegacyFallbackOrNull(SettingsKeys.IGNORE_UPDATE_VERSION)
        set(value) { settings[SettingsKeys.IGNORE_UPDATE_VERSION] = value; notifyChanged() }

    /**
     * 是否在应用启动时自动检查新版本。
     * 默认 true。
     */
    var autoCheckUpdate: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.AUTO_CHECK_UPDATE, true)
        set(value) { settings[SettingsKeys.AUTO_CHECK_UPDATE] = value; notifyChanged() }

    /**
     * 更新页面是否开启 HyperOS 3 动态光效背景。
     * 默认 true。
     */
    var hyperOs3Effect: Boolean
        get() = tracked().getBooleanWithLegacyFallback(SettingsKeys.HYPER_OS3_EFFECT, true)
        set(value) { settings[SettingsKeys.HYPER_OS3_EFFECT] = value; notifyChanged() }

    // region Android 平台专属
    /**
     * 屏幕显示模式索引。
     * 旧版 Flutter 用 `display_mode` 键存 int，默认 0 表示跟随系统/第一个模式。
     */
    var displayMode: Int
        get() = tracked().getIntWithLegacyFallback(SettingsKeys.DISPLAY_MODE, 0)
        set(value) { settings[SettingsKeys.DISPLAY_MODE] = value; notifyChanged() }

    // endregion

    // region 低级访问
    /**
     * 读取任意旧键的字符串值，优先读新键，再读带 `flutter.` 前缀的旧键。
     */
    fun getString(key: String, default: String? = null): String? =
        if (default != null) {
            settings.getStringWithLegacyFallback(key, default)
        } else {
            settings.getStringWithLegacyFallbackOrNull(key)
        }

    fun setString(key: String, value: String?) {
        settings[key] = value
        notifyChanged()
    }

    fun getInt(key: String, default: Int = 0): Int =
        settings.getIntWithLegacyFallback(key, default)

    fun setInt(key: String, value: Int) {
        settings[key] = value
        notifyChanged()
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        settings.getBooleanWithLegacyFallback(key, default)

    fun setBoolean(key: String, value: Boolean) {
        settings[key] = value
        notifyChanged()
    }

    /**
     * 系统级原生窗口卡片转场协议模式（`"auto"` / `"official"` / `"oplus_legacy"` / `"vivo_oneshot"` / `"xiaomi_rounded"` / `"off"`）。
     * 读写均归一化：未知值与空值回落 `"auto"`。
     */
    var systemCardTransitionMode: String
        get() = SystemCardTransitionPreference
            .fromStorageValue(settings.getStringWithLegacyFallbackOrNull(SettingsKeys.SYSTEM_CARD_TRANSITION_MODE))
            .storageValue
        set(value) {
            val normalized = SystemCardTransitionPreference.fromStorageValue(value).storageValue
            settings[SettingsKeys.SYSTEM_CARD_TRANSITION_MODE] = normalized
            notifyChanged()
        }

    /** 读取强类型系统级卡片转场偏好。 */
    var systemCardTransitionPreference: SystemCardTransitionPreference
        get() = SystemCardTransitionPreference.fromStorageValue(systemCardTransitionMode)
        set(value) {
            systemCardTransitionMode = value.storageValue
        }

    /**
     * 读取字符串列表。
     * 旧版 shared_preferences 在 Desktop 的 JSON 中直接存 JSON 数组；新存储统一以 JSON 字符串保存，
     * 读取时按 JSON 数组解析，解析失败返回 null。
     */
    fun getStringList(key: String): List<String>? {
        val json = settings.getStringWithLegacyFallbackOrNull(key) ?: return null
        return try {
            Json.decodeFromString(ListSerializer(String.serializer()), json)
        } catch (e: Exception) {
            Napier.w("读取字符串列表失败 key=$key", e)
            null
        }
    }

    fun setStringList(key: String, value: List<String>) {
        settings[key] = Json.encodeToString(ListSerializer(String.serializer()), value)
        notifyChanged()
    }

    companion object {
        // 与旧版 lib/store/user_setting.dart 中 ImageHost 保持一致；网络模式默认走兼容档（历史默认 ech 已归一）
        private const val DEFAULT_PICTURE_SOURCE = "i.pximg.net"
        private const val DEFAULT_NETWORK_MODE = HttpEngineDefaults.MODE_COMPAT
        private const val DEFAULT_WELCOME_PAGE_TYPE = "home"
        private const val DEFAULT_WIDGET_ILLUST_TYPE = "recom"

        /** 复制文案默认模板，与原 Flutter 版保持一致；仓库默认值与设置页共用同一来源。 */
        const val DEFAULT_COPY_TEXT_FORMAT = "title:{title}\npainter:{user_name}\nillust id:{illust_id}"

        // 默认保存格式，与原 Flutter 版 intialFormat 保持一致
        private const val DEFAULT_SAVE_FORMAT = "{illust_id}_p{part}"

        // 保存方式：0 = MediaStore 系统相册；1 = SAF 自选目录
        private const val SAVE_MODE_MEDIA_STORE = 0
        private const val SAVE_MODE_SAF = 1

        /**
         * 保存方式存储值归一：仅 1（SAF）保留，其余（0、历史值 2、负值与未知值）一律回落 MediaStore。
         * 注意不能用 coerceIn(0, 1)：历史值 2 会被夹成 1，等于把已不可用的旧绝对路径用户静默切到 SAF。
         */
        private fun normalizeSaveMode(value: Int): Int =
            if (value == SAVE_MODE_SAF) SAVE_MODE_SAF else SAVE_MODE_MEDIA_STORE

        // 跨适配宽度阈值范围与默认自适应基准宽度（160dp：手机竖屏 2 列，平板/横屏 3~6 列）
        private const val DEFAULT_CROSS_ADAPTER_WIDTH = 160

        /** 跨适配网格宽度阈值上下限（dp）：仓库读写 coerce 与设置页滑杆共用同一来源。 */
        const val CROSS_ADAPTER_WIDTH_MIN = 50
        const val CROSS_ADAPTER_WIDTH_MAX = 2160

        // 固定网格列数范围
        const val CROSS_COUNT_MIN = 2
        const val CROSS_COUNT_MAX = 6

        /** 固定网格列数下拉选项，设置页与仓库夹取范围共用同一来源。 */
        val CROSS_COUNT_OPTIONS: List<String> = (CROSS_COUNT_MIN..CROSS_COUNT_MAX).map(Int::toString)

        /**
         * 小组件推荐类型归一：news / follow 合并为 follow_illust（关注用户新作），rank 归一为 day，
         * 其余未知值回落 recom。
         */
        fun normalizeWidgetIllustType(type: String): String = when (type) {
            "news", "follow", "follow_illust" -> WIDGET_ILLUST_TYPE_FOLLOW
            "rank", "day" -> "day"
            "recom", "week", "month", "day_male", "day_female" -> type
            else -> DEFAULT_WIDGET_ILLUST_TYPE
        }

        /** 小组件「动态」存储值：关注用户新作（与上游 follow_illust 一致）。 */
        const val WIDGET_ILLUST_TYPE_FOLLOW = "follow_illust"

        /** 统一把历史取值（direct / sni / ech）收敛为网络层与设置页约定的契约值。 */
        fun normalizeNetworkMode(mode: String): String = when (mode) {
            "direct" -> HttpEngineDefaults.MODE_STANDARD
            "sni", "ech" -> HttpEngineDefaults.MODE_COMPAT
            else -> mode
        }
    }
}

/**
 * 读取单个设置键的原值；类型失配按缺失处理。
 *
 * Android 的 SharedPreferences 对类型失配的键抛 ClassCastException，桌面 Preferences 后端则静默返回 null。
 * 这里统一收敛成 null，让调用方继续走 `flutter.` 旧键与默认值分支；下面的多类型探测兼容函数
 * （先 int 再 bool、先 float 再 double 再 int）都以此为基础，不再各写一份 try/catch。
 */
private inline fun <reified T : Any> Settings.readOrNull(key: String): T? =
    try { this[key] } catch (_: Exception) { null }

/**
 * 带旧版 `flutter.` 前缀回退的读取辅助函数。
 * 优先读取新键；若不存在则读取带 `flutter.` 前缀的旧键；仍不存在则返回默认值。
 */
private fun Settings.getStringWithLegacyFallback(key: String, default: String): String =
    readOrNull<String>(key) ?: readOrNull<String>(SettingsRepository_LegacyPrefix + key) ?: default

private fun Settings.getStringWithLegacyFallbackOrNull(key: String): String? =
    readOrNull<String>(key) ?: readOrNull<String>(SettingsRepository_LegacyPrefix + key)

private fun Settings.getIntWithLegacyFallback(key: String, default: Int): Int =
    readOrNull<Int>(key) ?: readOrNull<Int>(SettingsRepository_LegacyPrefix + key) ?: default

private fun Settings.getIntWithLegacyFallbackOrNull(key: String): Int? =
    readOrNull<Int>(key) ?: readOrNull<Int>(SettingsRepository_LegacyPrefix + key)

private fun Settings.getIntWithKeyAndLegacyFallback(key: String, fallbackKey: String, default: Int): Int =
    getIntWithLegacyFallbackOrNull(key) ?: getIntWithLegacyFallback(fallbackKey, default)

private fun Settings.getBooleanWithLegacyFallback(key: String, default: Boolean): Boolean =
    readOrNull<Boolean>(key) ?: readOrNull<Boolean>(SettingsRepository_LegacyPrefix + key) ?: default

private fun Settings.getBooleanWithKeyAndLegacyFallback(key: String, fallbackKey: String, default: Boolean): Boolean =
    getBooleanWithLegacyFallbackOrNull(key) ?: getBooleanWithLegacyFallback(fallbackKey, default)

/**
 * 兼容旧版将 boolean 存为 int 0/1 的键。
 * 旧版 file_name_eval 在 Android/iOS 用 int 0/1 存储，直接按布尔读取会因类型不匹配失败，
 * 因此先尝试 int 再尝试 bool；新版统一用 bool 存储。
 * 对带 `flutter.` 前缀的旧键做同样回退。
 */
private fun Settings.getBooleanWithIntLegacyFallback(key: String, default: Boolean): Boolean {
    readOrNull<Int>(key)?.let { return it == 1 }
    readOrNull<Boolean>(key)?.let { return it }
    val legacyKey = SettingsRepository_LegacyPrefix + key
    readOrNull<Int>(legacyKey)?.let { return it == 1 }
    readOrNull<Boolean>(legacyKey)?.let { return it }
    return default
}

private fun Settings.getBooleanWithLegacyFallbackOrNull(key: String): Boolean? =
    readOrNull<Boolean>(key) ?: readOrNull<Boolean>(SettingsRepository_LegacyPrefix + key)

/**
 * 兼容旧版把字号存为 double / int 的键；新版统一用 float。
 * 相同键在多后端下的历史类型都试一遍，全部缺失时返回 [default]。
 */
private fun Settings.getFloatWithLegacyFallback(key: String, default: Float): Float {
    readOrNull<Float>(key)?.let { return it }
    readOrNull<Double>(key)?.let { return it.toFloat() }
    readOrNull<Int>(key)?.let { return it.toFloat() }
    val legacyKey = SettingsRepository_LegacyPrefix + key
    readOrNull<Float>(legacyKey)?.let { return it }
    readOrNull<Double>(legacyKey)?.let { return it.toFloat() }
    readOrNull<Int>(legacyKey)?.let { return it.toFloat() }
    return default
}

private const val SettingsRepository_LegacyPrefix = "flutter."
