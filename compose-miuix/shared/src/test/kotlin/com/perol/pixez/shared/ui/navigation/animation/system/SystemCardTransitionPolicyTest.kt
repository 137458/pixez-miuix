package com.perol.pixez.shared.ui.navigation.animation.system

import com.itgsa.animation.sharedview.ViewAnimationType
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.testutil.InMemorySettings
import com.perol.pixez.shared.ui.i18n.AppStrings
import com.perol.pixez.shared.ui.state.StateSourceReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SystemCardTransitionPolicyTest {

    @Test
    fun `officialBoundsUseWindowCoordinates 按第二段协议声明解析坐标系`() {
        assertTrue(officialBoundsUseWindowCoordinates("desc|WINDOW"))
        assertFalse(officialBoundsUseWindowCoordinates("desc|SCREEN"))
        assertFalse(officialBoundsUseWindowCoordinates(null))
        assertTrue(officialBoundsUseWindowCoordinates("window coordinates"))
    }

    @Test
    fun `supportsOfficialBackType 遵循设备声明列表`() {
        assertFalse(supportsOfficialBackType(null, "VIEW_ANIM_FADE_OUT"))
        assertTrue(supportsOfficialBackType("1|VIEW_ANIM_DEFAULT,VIEW_ANIM_FADE_OUT", "VIEW_ANIM_FADE_OUT"))
        assertFalse(supportsOfficialBackType("1|VIEW_ANIM_DEFAULT", "VIEW_ANIM_FADE_OUT"))
        assertTrue(supportsOfficialBackType("1|legacy", "VIEW_ANIM_FADE_OUT"))
    }

    @Test
    fun `resolveOfficialReturnAnimType 在来源失效时退化为非锚点退场`() {
        assertEquals(
            ViewAnimationType.VIEW_ANIM_FADE_OUT,
            resolveOfficialReturnAnimType(
                metadata = "1|VIEW_ANIM_DEFAULT,VIEW_ANIM_FADE_OUT",
                motionEnabled = true,
                sourceAvailable = false,
            ),
        )
        assertEquals(
            ViewAnimationType.VIEW_ANIM_DEFAULT,
            resolveOfficialReturnAnimType(
                metadata = "1|VIEW_ANIM_DEFAULT,VIEW_ANIM_FADE_OUT",
                motionEnabled = true,
                sourceAvailable = true,
            ),
        )
        assertEquals(
            ViewAnimationType.VIEW_ANIM_NONE,
            resolveOfficialReturnAnimType(
                metadata = "1|VIEW_ANIM_NONE,VIEW_ANIM_DEFAULT",
                motionEnabled = false,
                sourceAvailable = true,
            ),
        )
    }

    @Test
    fun `标准协议来源失效时优先使用设备支持的淡出`() {
        val plan = resolveOfficialCardReturnPlan(
            metadata = "int|VIEW_ANIM_DEFAULT,VIEW_ANIM_FOLLOW_SYSTEM,VIEW_ANIM_FADE_OUT",
            oplusSdkWindow = false,
            preparingToFinish = true,
            motionEnabled = true,
            sourceAvailable = false,
        )
        assertEquals(ViewAnimationType.VIEW_ANIM_FADE_OUT, plan?.backAnimType)
        assertEquals(false, plan?.useSourceBounds)
        assertEquals(
            ViewAnimationType.VIEW_ANIM_FOLLOW_SYSTEM,
            resolveOfficialReturnAnimType(
                metadata = "int|VIEW_ANIM_DEFAULT,VIEW_ANIM_FOLLOW_SYSTEM",
                motionEnabled = true,
                sourceAvailable = false,
            ),
        )
    }

    @Test
    fun `resolveOfficialCardReturnPlan 仅在准备关闭时提交返回计划`() {
        assertNull(
            resolveOfficialCardReturnPlan(
                metadata = "1|VIEW_ANIM_DEFAULT",
                oplusSdkWindow = false,
                preparingToFinish = false,
                motionEnabled = true,
                sourceAvailable = true,
            ),
        )
        val oplusPlan = resolveOfficialCardReturnPlan(
            metadata = "1|VIEW_ANIM_DEFAULT,VIEW_ANIM_FADE_OUT",
            oplusSdkWindow = true,
            preparingToFinish = true,
            motionEnabled = true,
            sourceAvailable = true,
        )
        assertEquals(
            OfficialCardReturnPlan(
                backAnimType = ViewAnimationType.VIEW_ANIM_DEFAULT,
                useSourceBounds = true,
                updateRadius = false,
                updateEffects = false,
            ),
            oplusPlan,
        )
    }

    @Test
    fun `shouldAttemptSystemCardTransition 在分屏或缺少锚点时回退应用内转场`() {
        assertFalse(shouldAttemptSystemCardTransition(isMultiWindowOrFloating = true, hasSourceAnchor = true, capabilityAvailable = true))
        assertFalse(shouldAttemptSystemCardTransition(isMultiWindowOrFloating = false, hasSourceAnchor = false, capabilityAvailable = true))
        assertFalse(shouldAttemptSystemCardTransition(isMultiWindowOrFloating = false, hasSourceAnchor = true, capabilityAvailable = false))
        assertTrue(shouldAttemptSystemCardTransition(isMultiWindowOrFloating = false, hasSourceAnchor = true, capabilityAvailable = true))
    }

    @Test
    fun `shouldUseSourceReturnLanding 在详情页横滑切换作品后禁止飞回原卡片`() {
        assertTrue(
            shouldUseSourceReturnLanding(
                originIllustId = 100L,
                displayedIllustId = 100L,
                sameWindow = true,
                anchorMatchesGeometry = true,
            ),
        )
        assertFalse(
            shouldUseSourceReturnLanding(
                originIllustId = 100L,
                displayedIllustId = 200L,
                sameWindow = true,
                anchorMatchesGeometry = true,
            ),
        )
        assertFalse(
            shouldUseSourceReturnLanding(
                originIllustId = 100L,
                displayedIllustId = 100L,
                sameWindow = false,
                anchorMatchesGeometry = true,
            ),
        )
        assertFalse(
            shouldUseSourceReturnLanding(
                originIllustId = 100L,
                displayedIllustId = 100L,
                sameWindow = true,
                anchorMatchesGeometry = false,
            ),
        )
    }

    @Test
    fun `SystemCardTransitionPreference 从持久化值解析并兼容未知值`() {
        assertEquals(SystemCardTransitionPreference.AUTO, SystemCardTransitionPreference.fromStorageValue("auto"))
        assertEquals(SystemCardTransitionPreference.OFFICIAL, SystemCardTransitionPreference.fromStorageValue("official"))
        assertEquals(SystemCardTransitionPreference.OPLUS_LEGACY, SystemCardTransitionPreference.fromStorageValue("oplus_legacy"))
        assertEquals(SystemCardTransitionPreference.VIVO_ONESHOT, SystemCardTransitionPreference.fromStorageValue("vivo_oneshot"))
        assertEquals(SystemCardTransitionPreference.XIAOMI_ROUNDED, SystemCardTransitionPreference.fromStorageValue("xiaomi_rounded"))
        assertEquals(SystemCardTransitionPreference.OFF, SystemCardTransitionPreference.fromStorageValue("off"))
        assertEquals(SystemCardTransitionPreference.AUTO, SystemCardTransitionPreference.fromStorageValue(null))
        assertEquals(SystemCardTransitionPreference.AUTO, SystemCardTransitionPreference.fromStorageValue("unknown_value"))
    }

    @Test
    fun `resolvePreferredSystemMethod 按偏好优先级与 Oplus 阻断策略解析协议`() {
        assertEquals(
            SystemCardTransitionMethod.NONE,
            resolvePreferredSystemMethod(
                preference = SystemCardTransitionPreference.OFF,
                officialAvailable = true,
                oplusAvailable = true,
                vivoAvailable = true,
                xiaomiAvailable = true,
            ),
        )
        assertEquals(
            SystemCardTransitionMethod.OFFICIAL,
            resolvePreferredSystemMethod(
                preference = SystemCardTransitionPreference.AUTO,
                officialAvailable = true,
                oplusAvailable = true,
                vivoAvailable = true,
                xiaomiAvailable = true,
            ),
        )
        assertEquals(
            SystemCardTransitionMethod.VIVO_ONESHOT,
            resolvePreferredSystemMethod(
                preference = SystemCardTransitionPreference.AUTO,
                officialAvailable = true,
                oplusAvailable = true,
                vivoAvailable = true,
                xiaomiAvailable = true,
                oplusBlocked = true,
            ),
        )
        assertEquals(
            SystemCardTransitionMethod.XIAOMI_ROUNDED,
            resolvePreferredSystemMethod(
                preference = SystemCardTransitionPreference.XIAOMI_ROUNDED,
                officialAvailable = true,
                oplusAvailable = true,
                vivoAvailable = true,
                xiaomiAvailable = true,
            ),
        )
        assertEquals(
            SystemCardTransitionMethod.NONE,
            resolvePreferredSystemMethod(
                preference = SystemCardTransitionPreference.VIVO_ONESHOT,
                officialAvailable = true,
                oplusAvailable = true,
                vivoAvailable = false,
                xiaomiAvailable = true,
            ),
        )
    }

    @Test
    fun `isReturnBoundsCompatibleWithOpeningGeometry 拒绝非法尺寸与超过 1_35x 的纵横比漂移`() {
        assertTrue(isReturnBoundsCompatibleWithOpeningGeometry(300, 400, 300, 400))
        assertTrue(isReturnBoundsCompatibleWithOpeningGeometry(300, 400, 360, 400))
        assertFalse(isReturnBoundsCompatibleWithOpeningGeometry(300, 400, 500, 400))
        assertFalse(isReturnBoundsCompatibleWithOpeningGeometry(300, 400, 300, 600))
        assertFalse(isReturnBoundsCompatibleWithOpeningGeometry(0, 400, 300, 400))
        assertFalse(isReturnBoundsCompatibleWithOpeningGeometry(300, 400, 300, 1))
    }

    @Test
    fun `SystemWindowMotionPhaseTracker 严格防乱序与防重复派发`() {
        val tracker = SystemWindowMotionPhaseTracker()
        assertTrue(tracker.accept(SystemWindowMotionPhase.OPENING))
        assertFalse(tracker.accept(SystemWindowMotionPhase.OPENING))
        assertTrue(tracker.accept(SystemWindowMotionPhase.OPENED))
        // 未开启返回开关时拒绝 returning 事件
        assertFalse(tracker.accept(SystemWindowMotionPhase.RETURNING))

        tracker.returnMotionEnabled = true
        assertTrue(tracker.accept(SystemWindowMotionPhase.RETURNING))
        // 进入返回后禁止倒退回开场阶段
        assertFalse(tracker.accept(SystemWindowMotionPhase.OPENED))
        assertTrue(tracker.accept(SystemWindowMotionPhase.RETURNED))
        // 达到 RETURNED 终态后忽略所有后续事件
        assertFalse(tracker.accept(SystemWindowMotionPhase.RETURNED))
        assertFalse(tracker.accept(SystemWindowMotionPhase.RETURN_CANCELLED))

        // RETURN_CANCELLED 后应忽略迟到的 RETURNED
        val cancelledTracker = SystemWindowMotionPhaseTracker().apply {
            returnMotionEnabled = true
        }
        assertTrue(cancelledTracker.accept(SystemWindowMotionPhase.RETURNING))
        assertTrue(cancelledTracker.accept(SystemWindowMotionPhase.RETURN_CANCELLED))
        assertFalse(cancelledTracker.accept(SystemWindowMotionPhase.RETURNED))
    }

    @Test
    fun `SettingsRepository 持久化系统级卡片转场偏好并归一化非法值`() {
        val repo = SettingsRepository(InMemorySettings())
        assertEquals(SystemCardTransitionPreference.AUTO, repo.systemCardTransitionPreference)
        assertEquals("auto", repo.systemCardTransitionMode)

        repo.systemCardTransitionPreference = SystemCardTransitionPreference.VIVO_ONESHOT
        assertEquals("vivo_oneshot", repo.systemCardTransitionMode)
        assertEquals(SystemCardTransitionPreference.VIVO_ONESHOT, repo.systemCardTransitionPreference)

        repo.systemCardTransitionMode = "invalid_mode"
        assertEquals("auto", repo.systemCardTransitionMode)
        assertEquals(SystemCardTransitionPreference.AUTO, repo.systemCardTransitionPreference)

        repo.systemCardTransitionPreference = SystemCardTransitionPreference.OFF
        assertEquals("off", repo.systemCardTransitionMode)
    }

    @Test
    fun `resolveSystemCardTransitionSummary 正确反馈关闭、生效协议与回退状态`() {
        val strings = AppStrings.fromLanguageNum(1)
        assertEquals(
            strings.systemCardTransitionSummary,
            resolveSystemCardTransitionSummary(
                preference = SystemCardTransitionPreference.OFF,
                probedMethod = SystemCardTransitionMethod.OFFICIAL,
                lastOpenedMethod = SystemCardTransitionMethod.OFFICIAL,
                strings = strings,
            ),
        )
        assertEquals(
            strings.systemCardTransitionStatusActive.replace("%s", strings.systemCardTransitionModeOfficial),
            resolveSystemCardTransitionSummary(
                preference = SystemCardTransitionPreference.AUTO,
                probedMethod = SystemCardTransitionMethod.OFFICIAL,
                lastOpenedMethod = null,
                strings = strings,
            ),
        )
        assertEquals(
            strings.systemCardTransitionStatusFallback,
            resolveSystemCardTransitionSummary(
                preference = SystemCardTransitionPreference.XIAOMI_ROUNDED,
                probedMethod = SystemCardTransitionMethod.NONE,
                lastOpenedMethod = SystemCardTransitionMethod.OFFICIAL,
                strings = strings,
            ),
        )
    }

    @Test
    fun `OplusCardTransition 选项校验识别系统注入转场键并剥离仅作入参的键值`() {
        assertTrue(
            OplusCardTransition.hasSystemTransitionKeys(
                listOf("view_seamless_bitmap", "android:activity.remoteTransition"),
            ),
            "setSeamlessView 写入 android:activity.remoteTransition 时应判定转场选项有效",
        )
        assertTrue(
            OplusCardTransition.hasSystemTransitionKeys(
                listOf("android:activity.animType", "android:activity.animRemoteAdapter"),
            ),
            "兼容旧版本系统写入 android:activity.* 键的场景",
        )
        assertFalse(
            OplusCardTransition.hasSystemTransitionKeys(
                listOf("view_seamless_bitmap", "view_seamless_rect", "view_seamless_radius"),
            ),
            "仅保留入参键而未注入任何系统转场键时必须判定失败",
        )
        assertFalse(
            OplusCardTransition.hasSystemTransitionKeys(emptyList()),
            "空键集合必须判定失败",
        )

        val expectedInputOnly = setOf(
            "view_seamless_bitmap",
            "view_seamless_rect",
            "view_seamless_radius",
            "view_seamless_color",
            "view_seamless_view_visible",
        )
        assertEquals(expectedInputOnly, OplusCardTransition.INPUT_OPTION_KEYS)
        assertFalse("view_seamless_open" in OplusCardTransition.INPUT_OPTION_KEYS)
    }

    @Test
    fun `OplusCardTransition 不得反射被隐藏 API 封禁的 ActivityOptions fromBundle 与 getRemoteTransition`() {
        val source = StateSourceReader.readUi("navigation/animation/system/OplusCardTransition.kt")
        assertFalse(
            source.contains("\"fromBundle\""),
            "Android targetSdk>=28 会拦截 ActivityOptions.fromBundle (MAX-TARGET-O)，禁止反射依赖以免误判设备不支持 ColorOS 无缝转场",
        )
        assertFalse(
            source.contains("\"getRemoteTransition\""),
            "Android 会拦截 ActivityOptions.getRemoteTransition (BLOCKED)，禁止反射依赖以免误判设备不支持 ColorOS 无缝转场",
        )
    }

    @Test
    fun `isSystemCardBoundsEligible 在支持离屏捕获时允许部分被顶底栏或屏幕边缘遮挡的卡片`() {
        // 顶部第一排卡片上缘滑入顶栏或超出顶部屏幕边缘（visible.top = 0f, full.top = -80f），允许离屏图捕获
        assertTrue(
            isSystemCardBoundsEligible(
                fullLeft = 24f,
                fullTop = -80f,
                fullRight = 524f,
                fullBottom = 520f,
                visibleLeft = 24f,
                visibleTop = 0f,
                visibleRight = 524f,
                visibleBottom = 520f,
                rootWidth = 1080f,
                rootHeight = 2400f,
                allowPartial = true,
            ),
        )
        // 底部最后一排卡片下缘超出屏幕底部（visible.bottom = 2400f, full.bottom = 2550f），允许离屏图捕获
        assertTrue(
            isSystemCardBoundsEligible(
                fullLeft = 556f,
                fullTop = 1850f,
                fullRight = 1056f,
                fullBottom = 2550f,
                visibleLeft = 556f,
                visibleTop = 1850f,
                visibleRight = 1056f,
                visibleBottom = 2400f,
                rootWidth = 1080f,
                rootHeight = 2400f,
                allowPartial = true,
            ),
        )
        // 无离屏图层捕获（PixelCopy 模式）时仍要求完整可见
        assertFalse(
            isSystemCardBoundsEligible(
                fullLeft = 24f,
                fullTop = -80f,
                fullRight = 524f,
                fullBottom = 520f,
                visibleLeft = 24f,
                visibleTop = 0f,
                visibleRight = 524f,
                visibleBottom = 520f,
                rootWidth = 1080f,
                rootHeight = 2400f,
                allowPartial = false,
            ),
        )
        // HorizontalPager 离屏缓存页不可见卡片必须继续排除
        assertFalse(
            isSystemCardBoundsEligible(
                fullLeft = 1080f,
                fullTop = 200f,
                fullRight = 1580f,
                fullBottom = 800f,
                visibleLeft = 1080f,
                visibleTop = 200f,
                visibleRight = 1080f,
                visibleBottom = 800f,
                rootWidth = 1080f,
                rootHeight = 2400f,
                allowPartial = true,
            ),
        )
    }

    @Test
    fun `系统卡片转场不因安全视口或部分遮挡拦截作品列表首尾排卡片`() {
        val anchorSource = StateSourceReader.readUi("navigation/animation/system/SystemIllustCardAnchor.kt")
        val transitionSource = StateSourceReader.readUi("navigation/animation/system/SystemIllustCardTransition.kt")

        assertFalse(
            anchorSource.contains("isRectContainedInViewport"),
            "SystemIllustCardAnchor 不得用安全视口拦截顶部/底部排卡片的系统级转场",
        )
        assertTrue(
            anchorSource.contains("allowPartial = source.captureLayer() != null") ||
                anchorSource.contains("allowPartial = it.captureLayer() != null"),
            "SystemIllustCardAnchorRegistry.peekAnchor 必须允许持有离屏图层的卡片部分可见触发系统转场",
        )
        assertTrue(
            transitionSource.contains("allowPartial = capturedImage != null"),
            "SystemIllustCardTransition.tryOpen 必须在成功捕获离屏图层后允许部分被遮挡卡片触发系统转场",
        )
    }
}
