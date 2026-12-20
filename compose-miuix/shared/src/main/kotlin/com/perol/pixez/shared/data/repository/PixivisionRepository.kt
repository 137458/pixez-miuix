package com.perol.pixez.shared.data.repository

import com.perol.pixez.shared.data.cache.SessionCache
import com.perol.pixez.shared.data.model.SpotlightDetail
import com.perol.pixez.shared.data.model.SpotlightResponse
import com.perol.pixez.shared.data.settings.SettingsRepository
import com.perol.pixez.shared.network.PixivHosts
import com.perol.pixez.shared.network.TrustedUrlPolicy
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText

/**
 * Pixivision 特辑仓库：Spotlight 精选列表与特辑详情的抓取、解析与缓存（架构审查 中-7 拆分）。
 *
 * 缓存语义统一说明：
 * - [getSpotlightArticles]：仅首页响应写入 LRU 缓存（按分类存快照，供分类切换/重进页面恢复）；
 *   首页默认读缓存，[forceRefresh] 强制发起网络请求并覆盖旧快照；翻页原样返回当页响应、
 *   不回写缓存——累积与去重由 UI 层共享列表状态单点负责（架构审查 中-8）。
 * - [getSpotlightArticleDetail]：详情全量缓存（LRU 50），[forceRefresh] 强制重新抓取并覆盖。
 * - [clearMemoryCache]：两类缓存一并失效，账号身份变化（登出/切换账号）时由 AccountRepository 调用。
 *
 * 数据来源分两条链路：all/illust/manga 分类走 app-api（[apiClient]），novel 分类与特辑详情
 * 走 pixivision.net 网页抓取（[webClient]，UA 伪装 + 语言路径拼接）经 [PixivisionParser] 解析。
 */
class PixivisionRepository(
    private val apiClient: HttpClient,
    private val webClient: HttpClient,
    private val settingsRepository: SettingsRepository,
    sessionCache: SessionCache? = null,
) {
    init {
        // 会话缓存接缝：账号身份变化时由 SessionCache 统一失效本仓库全部内存缓存。
        sessionCache?.register { clearMemoryCache() }
    }

    /**
     * 特辑列表缓存。键含语言维度：抓取路径按语言拼接（[getPixivisionLanguagePath]），
     * 切换语言后同一分类必须是另一条快照，否则会命中旧语言内容（架构审查 DN17）。
     */
    private val spotlightArticlesCache = ThreadSafeLruCache<String, SpotlightResponse>(20)

    private fun spotlightCacheKey(category: String, languagePath: String = getPixivisionLanguagePath()): String =
        "$languagePath|${category.lowercase()}"

    /**
     * 清空全部内存缓存：Spotlight 列表与详情 LRU 一并失效。
     * 生产接入点为账号身份变化（AccountRepository.logout / switchAccount）。
     */
    suspend fun clearMemoryCache() {
        spotlightArticlesCache.clear()
        spotlightDetailCache.clear()
    }

    /**
     * 获取指定分类已缓存的 Spotlight 首页快照，若无缓存返回 null。
     */
    fun getCachedSpotlightArticles(category: String = "all"): SpotlightResponse? =
        spotlightArticlesCache.get(spotlightCacheKey(category))

    /**
     * 获取 Spotlight 精选文章列表，支持按分类与分页加载。
     *
     * 仓库只作当页数据源：首页响应写入 LRU 缓存（仅存最近首页快照，供分类切换/重进页面恢复），
     * 翻页原样返回当页响应、不回写缓存——累积与去重由 UI 层共享列表状态单点负责（架构审查 中-8）。
     *
     * @param category 分类，如 all、illust、manga、novel 等。
     * @param nextUrl 分页加载下一页时传入的完整 URL；为空时请求首页数据。
     * @param forceRefresh 是否强制发起网络请求刷新。
     */
    suspend fun getSpotlightArticles(
        category: String = "all",
        nextUrl: String? = null,
        forceRefresh: Boolean = false,
    ): SpotlightResponse {
        val normalizedNextUrl = nextUrl?.takeIf { it.isNotBlank() }
        val languagePath = getPixivisionLanguagePath()
        val cacheKey = spotlightCacheKey(category, languagePath)
        if (normalizedNextUrl == null && !forceRefresh) {
            val cached = spotlightArticlesCache.get(cacheKey)
            if (cached != null) {
                return cached
            }
        }
        val cacheGeneration = spotlightArticlesCache.generation()
        return networkCall("获取 Spotlight 失败 category=$category") {
            val isNovelCategory = category.equals("novel", ignoreCase = true) || category.equals("novels", ignoreCase = true)
            val response: SpotlightResponse = if (isNovelCategory) {
                if (normalizedNextUrl != null) {
                    SpotlightResponse(spotlightArticles = emptyList(), nextUrl = null)
                } else {
                    val targetUrl = "${PixivHosts.PIXIVISION_ORIGIN}/$languagePath/c/novels"
                    val html: String = webClient.get(TrustedUrlPolicy.spotlightUrl(targetUrl)) {
                        headers {
                            append("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                            append("Referer", PixivHosts.REFERER_PIXIVISION)
                        }
                    }.body()
                    val articles = PixivisionParser.parseArticleList(html)
                    SpotlightResponse(
                        spotlightArticles = articles,
                        nextUrl = null,
                    )
                }
            } else {
                apiClient.pagedRequest(normalizedNextUrl) {
                    apiClient.get("/v1/spotlight/articles") {
                        parameter("filter", "for_android")
                        parameter("category", category)
                    }.body()
                }
            }

            if (normalizedNextUrl == null) {
                spotlightArticlesCache.putIfGeneration(cacheGeneration, cacheKey, response)
            }
            response
        }
    }

    private val spotlightDetailCache = ThreadSafeLruCache<String, SpotlightDetail>(50)

    /**
     * 获取缓存的 Spotlight 特辑详情，若无缓存返回 null。
     */
    fun getCachedSpotlightDetail(articleUrl: String): SpotlightDetail? = spotlightDetailCache.get(articleUrl)

    /**
     * 请求并解析 Pixivision 特辑文章详情（包含正文导语与画作列表，支持内存缓存与强制刷新）。
     *
     * @param articleUrl 特辑文章 URL。
     * @param forceRefresh 是否强制发起网络请求刷新。
     */
    suspend fun getSpotlightArticleDetail(
        articleUrl: String,
        forceRefresh: Boolean = false,
    ): SpotlightDetail {
        if (!forceRefresh) {
            val cached = spotlightDetailCache.get(articleUrl)
            if (cached != null) {
                return cached
            }
        }
        val cacheGeneration = spotlightDetailCache.generation()
        return networkCall("获取 Spotlight 特辑详情失败 url=$articleUrl") {
            val response: String = webClient.get(TrustedUrlPolicy.spotlightUrl(articleUrl)) {
                headers {
                    append("Referer", PixivHosts.REFERER_PIXIVISION_ZH)
                    append("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/85.0.564.13")
                    append("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8,ja;q=0.7")
                }
            }.bodyAsText()
            val detail = PixivisionParser.parse(response, articleUrl)
            spotlightDetailCache.putIfGeneration(cacheGeneration, articleUrl, detail)
            detail
        }
    }

    private fun getPixivisionLanguagePath(): String = when (settingsRepository.languageNum) {
        1 -> "zh"
        2 -> "zh-tw"
        3 -> "ja"
        4 -> "ko"
        else -> "en"
    }
}
