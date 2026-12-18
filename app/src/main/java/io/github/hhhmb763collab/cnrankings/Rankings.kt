package io.github.hhhmb763collab.cnrankings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class RankItem(
    val platform: String,
    val platformLabel: String,
    val category: String,
    val categoryLabel: String,
    var rank: Int,
    val rawId: String,
    val title: String,
    val poster: String,
    val backdrop: String,
    val description: String,
    var extra: String,
    val rating: Double?,
    val year: Int?,
    val link: String,
    val sourceRank: Int = 0,
    val actors: String = "",
    val directors: String = "",
    val genres: String = "",
    val area: String = "",
) {
    val key: String get() = "$platform:$rawId"
}

data class PageResult(val items: List<RankItem>, val hasMore: Boolean)

data class Category(val id: String, val label: String)
data class SortOption(val id: String, val label: String)
data class Platform(
    val id: String,
    val label: String,
    val boardTitle: String,
    val categories: List<Category>,
    val sorts: List<SortOption> = emptyList(),
    val paged: Boolean = true,
)

object Catalog {
    val platforms: List<Platform> = listOf(
        Platform(
            "all", "全平台聚合", "全平台热播聚合榜",
            listOf(
                Category("tv", "电视剧"), Category("movie", "电影"),
                Category("variety", "综艺"), Category("anime", "动漫"),
                Category("documentary", "纪录片"),
            ),
            paged = false,
        ),
        Platform(
            "tencent", "腾讯视频", "腾讯视频热播榜",
            listOf(
                Category("tv", "电视剧"), Category("movie", "电影"),
                Category("variety", "综艺"), Category("anime", "动漫"),
                Category("documentary", "纪录片"), Category("kids", "少儿"),
                Category("short", "短剧"),
            ),
        ),
        Platform(
            "iqiyi", "爱奇艺", "爱奇艺热播榜",
            listOf(
                Category("tv", "电视剧"), Category("movie", "电影"),
                Category("variety", "综艺"), Category("anime", "动漫"),
                Category("documentary", "纪录片"), Category("kids", "少儿"),
                Category("short", "短剧·漫剧"),
            ),
            sorts = listOf(SortOption("hot", "热门"), SortOption("new", "最新更新")),
        ),
        Platform(
            "youku", "优酷", "优酷热度榜",
            listOf(
                Category("tv", "电视剧"), Category("movie", "电影"),
                Category("variety", "综艺"), Category("anime", "动漫"),
                Category("documentary", "纪录片"), Category("kids", "少儿"),
                Category("culture", "人文"),
            ),
            sorts = listOf(
                SortOption("hot", "热度最高"), SortOption("play", "最多播放"),
                SortOption("new", "最新上线"), SortOption("score", "最好评"),
            ),
            paged = false,
        ),
        Platform(
            "mango", "芒果TV", "芒果TV热播榜",
            listOf(
                Category("tv", "电视剧"), Category("variety", "综艺"),
                Category("movie", "电影"), Category("anime", "动漫"),
                Category("documentary", "纪录片"), Category("kids", "少儿"),
            ),
            sorts = listOf(
                SortOption("hot", "最热"), SortOption("new", "最新"),
                SortOption("score", "知乎高分"),
            ),
        ),
        Platform(
            "bilibili", "哔哩哔哩", "哔哩哔哩排行榜",
            listOf(
                Category("bangumi", "番剧"), Category("guochuang", "国创"),
                Category("movie", "电影"), Category("tv", "电视剧"),
                Category("variety", "综艺"), Category("documentary", "纪录片"),
            ),
            sorts = listOf(SortOption("3", "三日榜"), SortOption("7", "周榜")),
        ),
        Platform(
            "douban", "豆瓣", "豆瓣热门榜",
            listOf(
                Category("movie_hot", "热门电影"), Category("movie_top", "豆瓣高分"),
                Category("movie_cn", "华语电影"), Category("tv_hot", "热门电视剧"),
                Category("tv_cn", "国产剧"), Category("tv_us", "美剧"),
                Category("tv_kr", "韩剧"), Category("tv_jp", "日剧"),
                Category("variety", "综艺"), Category("anime", "日本动画"),
                Category("documentary", "纪录片"),
            ),
            sorts = listOf(
                SortOption("recommend", "热门推荐"), SortOption("time", "最新"),
                SortOption("rank", "评分最高"),
            ),
        ),
    )
}

private const val UA_PC =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
private const val UA_MOBILE =
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"

private fun str(v: Any?): String {
    if (v == null || v === JSONObject.NULL) return ""
    val s = v.toString().trim()
    return if (s == "null") "" else s
}

private fun JSONObject.s(key: String): String = str(opt(key))
private fun JSONObject.o(key: String): JSONObject? = optJSONObject(key)
private fun JSONObject.a(key: String): JSONArray? = optJSONArray(key)

private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
    return out
}

private fun fixUrl(u: String): String = when {
    u.isEmpty() -> ""
    u.startsWith("//") -> "https:$u"
    u.startsWith("http://") -> "https://" + u.removePrefix("http://")
    else -> u
}

private fun flexText(v: Any?): String = when (v) {
    null, JSONObject.NULL -> ""
    is JSONArray -> (0 until v.length()).map { str(v.opt(it)) }
        .filter { it.isNotEmpty() }.joinToString(" / ")
    else -> str(v)
}

private fun cleanTitle(t: String): String =
    t.trim().replace(Regex("·更新$"), "").replace(Regex("\\s*第\\d+集$"), "")
        .replace(Regex("\\s+"), " ").trim()

private fun searchTitleOf(t: String): String {
    var s = cleanTitle(t)
    s = s.replace(Regex("\\[[^\\]]*\\]"), " ").replace(Regex("\\([^)]*\\)"), " ")
    s = s.replace(Regex("\\s*第[一二三四五六七八九十百\\d]+[季期部章].*$"), "")
    s = s.replace(Regex("\\s*(特别篇|特别版|TV版|普通话版|年番|全集|速看版)$"), "")
    s = s.replace(Regex("\\s+"), " ").trim()
    return s.ifEmpty { cleanTitle(t) }
}

private fun normTitle(t: String): String =
    t.lowercase().replace(Regex("[\\s·・:：,，.。!！?？'\"“”‘’\\-—_~～/\\\\|()（）\\[\\]]"), "")

private data class Resp(val code: Int, val body: String, val headers: Map<String, List<String>>)

private fun request(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
): Resp {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.requestMethod = method
    conn.connectTimeout = 15000
    conn.readTimeout = 25000
    conn.instanceFollowRedirects = true
    headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
    if (body != null) {
        conn.doOutput = true
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
    }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
    val hdrs = conn.headerFields.filterKeys { it != null }
        .mapKeys { it.key.lowercase() }
    conn.disconnect()
    return Resp(code, text, hdrs)
}

private fun getJson(
    url: String,
    headers: Map<String, String> = emptyMap(),
    params: Map<String, Any> = emptyMap(),
): JSONObject {
    val full = if (params.isEmpty()) url else url + (if (url.contains("?")) "&" else "?") +
        params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value.toString(), "UTF-8")
        }
    val resp = request(full, headers = headers)
    if (resp.code !in 200..299) throw IllegalStateException("HTTP ${resp.code}")
    return JSONObject(resp.body)
}

data class DetailInfo(
    val intro: String = "",
    val actors: String = "",
    val directors: String = "",
    val staff: String = "",
    val genres: String = "",
    val area: String = "",
    val year: Int? = null,
    val extraLine: String = "",
)

object Rankings {

    /** 详情补充：豆瓣/B站有公开详情接口；其余平台用榜单接口已有字段，不额外请求。 */
    suspend fun fetchDetail(item: RankItem): DetailInfo? = withContext(Dispatchers.IO) {
        when (item.platform) {
            "bilibili" -> runCatching { fetchBilibiliDetail(item.rawId) }.getOrNull()
            "douban" -> runCatching { fetchDoubanDetail(item) }.getOrNull()
            else -> null
        }
    }

    private fun fetchBilibiliDetail(seasonId: String): DetailInfo {
        val data = getJson(
            "https://api.bilibili.com/pgc/view/web/season",
            headers = mapOf("Referer" to "https://www.bilibili.com/", "User-Agent" to UA_PC),
            params = mapOf("season_id" to seasonId),
        )
        val r = data.o("result") ?: throw IllegalStateException("B站详情为空")
        val areas = r.a("areas").objects().map { it.s("name") }.filter { it.isNotEmpty() }
        val styles = r.a("styles")?.let { arr ->
            (0 until arr.length()).map { str(arr.opt(it)) }.filter { it.isNotEmpty() }
        } ?: emptyList()
        val pubTime = r.o("publish")?.s("pub_time") ?: ""
        return DetailInfo(
            intro = r.s("evaluate"),
            actors = r.s("actors"),
            staff = r.s("staff"),
            genres = styles.joinToString(" / "),
            area = areas.joinToString(" / "),
            year = pubTime.take(4).toIntOrNull(),
        )
    }

    private fun fetchDoubanDetail(item: RankItem): DetailInfo {
        val kind = if (item.category == "movie") "movie" else "tv"
        val data = getJson(
            "https://m.douban.com/rexxar/api/v2/$kind/${item.rawId}",
            headers = mapOf("Referer" to "https://m.douban.com/", "User-Agent" to UA_PC),
        )
        fun names(key: String) = data.a(key).objects()
            .map { it.s("name") }.filter { it.isNotEmpty() }.joinToString(" / ")
        fun strs(key: String) = data.a(key)?.let { arr ->
            (0 until arr.length()).map { str(arr.opt(it)) }.filter { it.isNotEmpty() }
        } ?: emptyList()
        val extra = listOf(
            strs("durations").joinToString(" / "),
            strs("languages").joinToString(" / "),
            strs("pubdate").firstOrNull() ?: "",
        ).filter { it.isNotEmpty() }.joinToString(" · ")
        return DetailInfo(
            intro = data.s("intro"),
            actors = names("actors"),
            directors = names("directors"),
            genres = strs("genres").joinToString(" / "),
            area = strs("countries").joinToString(" / "),
            year = data.s("year").take(4).toIntOrNull(),
            extraLine = extra,
        )
    }

    suspend fun fetch(
        platform: Platform,
        category: Category,
        sort: String?,
        page: Int,
    ): PageResult = withContext(Dispatchers.IO) {
        when (platform.id) {
            "all" -> fetchAll(category)
            "tencent" -> fetchTencent(category, page)
            "iqiyi" -> fetchIqiyi(category, page, sort ?: "hot")
            "youku" -> PageResult(fetchYouku(category, sort ?: "hot"), false)
            "mango" -> fetchMango(category, page, sort ?: "hot")
            "bilibili" -> fetchBilibili(category, page, sort ?: "3")
            "douban" -> fetchDouban(category, page, sort ?: "recommend")
            else -> PageResult(emptyList(), false)
        }
    }

    // ------------------------------------------------------------ 腾讯视频
    private val tencentChannels = mapOf(
        "tv" to "100113", "movie" to "100173", "variety" to "100109",
        "anime" to "100119", "documentary" to "100105", "kids" to "100150",
        "short" to "110755",
    )

    private fun fetchTencent(category: Category, page: Int): PageResult {
        val channelId = tencentChannels[category.id] ?: "100113"
        val url = "https://pbaccess.video.qq.com/trpc.universal_backend_service.page_server_rpc" +
            ".PageServer/GetPageData?video_appid=1000005&vplatform=2&vversion_name=8.9.10&new_mark_label_enabled=1"
        var context: Any? = null
        var prms: List<JSONObject> = emptyList()
        var hasNext = false
        val target = page.coerceIn(1, 10)
        for (p in 1..target) {
            val body = JSONObject().put(
                "page_params", JSONObject()
                    .put("channel_id", channelId)
                    .put("filter_params", "sort=75&attr=-1&itype=-1&ipay=-1&iarea=-1&iyear=-1")
                    .put("page_type", "channel_operation")
                    .put("page_id", "channel_list_second_page")
            )
            if (context != null) body.put("page_context", context)
            val resp = request(
                url, method = "POST",
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Origin" to "https://v.qq.com",
                    "Referer" to "https://v.qq.com/",
                    "User-Agent" to UA_PC,
                ),
                body = body.toString(),
            )
            if (resp.code !in 200..299) throw IllegalStateException("腾讯视频 HTTP ${resp.code}")
            val nd = JSONObject(resp.body).o("data") ?: JSONObject()
            val found = mutableListOf<JSONObject>()
            nd.a("module_list_datas").objects().forEach { mod ->
                mod.a("module_datas").objects().forEach { md ->
                    md.o("item_data_lists")?.a("item_datas").objects().forEach { entry ->
                        val prm = entry.o("item_params") ?: return@forEach
                        if (prm.s("cid").isNotEmpty() &&
                            (prm.s("title").isNotEmpty() || prm.s("mz_title").isNotEmpty())
                        ) found.add(prm)
                    }
                }
            }
            prms = found
            hasNext = nd.optBoolean("has_next_page", false)
            if (!hasNext || p == target) break
            context = nd.opt("next_page_context")
        }
        val rankBase = (target - 1) * 21
        val items = prms.mapIndexed { idx, prm ->
            var rating: Double? = null
            try {
                val tag = JSONObject(prm.s("uni_imgtag").ifEmpty { "{}" })
                val t4 = tag.o("tag_4")?.s("text") ?: ""
                if (t4.matches(Regex("\\d+(\\.\\d+)?"))) rating = t4.toDouble()
            } catch (_: Exception) {
            }
            val extra = listOf(prm.s("timelong"), prm.s("main_genre"), prm.s("area_name"))
                .filter { it.isNotEmpty() }.joinToString(" · ")
            RankItem(
                platform = "tencent", platformLabel = "腾讯视频",
                category = category.id, categoryLabel = category.label,
                rank = rankBase + idx + 1, rawId = prm.s("cid"),
                title = cleanTitle(prm.s("title").ifEmpty { prm.s("mz_title") }),
                poster = fixUrl(prm.s("new_pic_vt")), backdrop = fixUrl(prm.s("new_pic_hz")),
                description = prm.s("second_title"), extra = extra, rating = rating,
                year = prm.s("year").takeIf { it.matches(Regex("\\d{4}")) }?.toInt(),
                link = "https://v.qq.com/x/cover/${prm.s("cid")}.html",
                actors = prm.s("leading_actor").trim('[', ']').replace(Regex("\\s+"), " / "),
                genres = prm.s("main_genre"),
                area = prm.s("area_name"),
            )
        }
        return PageResult(items, hasNext)
    }

    // ------------------------------------------------------------ 爱奇艺
    private val iqiyiChannels = mapOf(
        "movie" to 1, "tv" to 2, "documentary" to 3, "anime" to 4,
        "variety" to 6, "kids" to 15, "short" to 37,
    )

    private fun fetchIqiyi(category: Category, page: Int, sort: String): PageResult {
        val data = getJson(
            "https://pub.m.iqiyi.com/h5/main/recVideos/lib/",
            headers = mapOf("Referer" to "https://m.iqiyi.com/", "User-Agent" to UA_MOBILE),
            params = mapOf(
                "page_id" to page, "mode" to if (sort == "new") 4 else 11,
                "channel_id" to (iqiyiChannels[category.id] ?: 2), "ret_num" to 30,
                "pos" to 1, "type" to "list", "post" to "list",
                "from" to "mobile_videolib", "is_unified_interface" to 1,
                "version" to "1.0.1", "play_platform" to "H5_QIYI",
            ),
        )
        val videos = data.o("data")?.a("videos").objects()
        val rankBase = (page - 1) * 30
        val items = videos.mapIndexed { idx, v ->
            val corner = v.s("lowerRightCorner")
            val sns = v.optDouble("snsScore", 0.0)
            val rating = if (corner.matches(Regex("\\d+(\\.\\d+)?"))) corner.toDouble()
                else sns.takeIf { it > 0 }
            val extraParts = mutableListOf<String>()
            if (corner.isNotEmpty() && rating == null) extraParts.add(corner)
            if (v.optBoolean("exclusive", false)) extraParts.add("爱奇艺独播")
            if (str(v.opt("payMark")).isNotEmpty() && str(v.opt("payMark")) != "0") extraParts.add("VIP")
            val period = v.s("period")
            RankItem(
                platform = "iqiyi", platformLabel = "爱奇艺",
                category = category.id, categoryLabel = category.label,
                rank = rankBase + idx + 1,
                rawId = v.s("albumId").ifEmpty { v.s("qipuId").ifEmpty { v.s("id") } },
                title = cleanTitle(v.s("albumName").ifEmpty { v.s("shortTitle") }),
                poster = fixUrl(v.s("albumImageUrl").ifEmpty { v.s("qualityImageUrl").ifEmpty { v.s("imageUrl") } }),
                backdrop = fixUrl(v.s("qualityImageUrl").ifEmpty { v.s("imageUrl") }),
                description = v.s("desc").ifEmpty { v.o("kvs")?.s("featureSubTitle") ?: "" },
                extra = extraParts.joinToString(" · "), rating = rating,
                year = v.optInt("year", 0).takeIf { it in 1900..2100 }
                    ?: if (category.id == "movie" && period.length >= 4)
                        period.take(4).toIntOrNull() else null,
                link = fixUrl(v.o("kvs")?.s("featurePageUrl")?.ifEmpty { null } ?: v.s("pageUrl")),
                actors = flexText(v.opt("mainActors")),
                genres = flexText(v.opt("tags")),
            )
        }
        return PageResult(items, items.size >= 30)
    }

    // ------------------------------------------------------------ 优酷
    private val youkuCategories = mapOf(
        "tv" to "电视剧", "movie" to "电影", "variety" to "综艺", "anime" to "动漫",
        "documentary" to "纪录片", "kids" to "少儿", "culture" to "文化",
    )
    private val youkuSorts = mapOf("hot" to "7", "play" to "2", "new" to "1", "score" to "3")
    private const val YOUKU_APP = "24679788"
    private const val YOUKU_API = "mtop.youku.columbus.home.query"
    private var youkuTk = ""
    private var youkuCk = ""

    private fun md5(input: String): String =
        MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun youkuRaw(dataStr: String): JSONObject {
        val ts = System.currentTimeMillis().toString()
        val sign = md5("$youkuTk&$ts&$YOUKU_APP&$dataStr")
        val url = "https://acs.youku.com/h5/$YOUKU_API/1.0/?jsv=2.6.1&appKey=$YOUKU_APP" +
            "&t=$ts&sign=$sign&api=$YOUKU_API&v=1.0&dataType=json&type=originaljson&data=" +
            URLEncoder.encode(dataStr, "UTF-8")
        val resp = request(
            url,
            headers = mapOf(
                "User-Agent" to UA_PC, "Referer" to "https://www.youku.com/ku/webtv",
                "Cookie" to youkuCk,
            ),
        )
        val setCookie = resp.headers["set-cookie"]?.joinToString(", ") ?: ""
        Regex("_m_h5_tk=([^;,]+)").find(setCookie)?.let { m ->
            val enc = Regex("_m_h5_tk_enc=([^;,]+)").find(setCookie)?.groupValues?.get(1) ?: ""
            youkuTk = m.groupValues[1].substringBefore("_")
            youkuCk = "_m_h5_tk=${m.groupValues[1]}; _m_h5_tk_enc=$enc"
        }
        if (resp.code !in 200..299) throw IllegalStateException("优酷 HTTP ${resp.code}")
        return JSONObject(resp.body)
    }

    private fun youkuCall(categoryLabel: String, sortValue: String): JSONObject {
        val sysInfo = JSONObject()
            .put("device", "pcweb").put("os", "pcweb").put("ver", "1.0.0.0")
            .put("userAgent", UA_PC).put("guid", "1590141704165YXe")
            .put("appPackageKey", "com.youku.pcweb").put("young", 0)
            .put("brand", "").put("network", "").put("ouid", "").put("idfa", "")
            .put("scale", "").put("operator", "").put("resolution", "")
            .put("pid", "36370125020498").put("appkey", YOUKU_APP)
            .put("childGender", 0).put("disableUserRec", "0")
        val inner = JSONObject()
            .put("utdid", "FE1oI9Z/92QCAWeOjJcxfUHN").put("gray", "0")
            .put("pageNo", 1).put("debug", 0).put("bizKey", "kuflix_pc_home")
            .put("appPackageKey", "com.youku.pcweb").put("showNodeList", 1)
            .put("reqSubNode", 1).put("nodeKey", "ALL").put("ip", "127.0.0.1")
            .put(
                "bizContext", JSONObject()
                    .put("filterParam", "type:$categoryLabel|sort:$sortValue")
                    .put("category", categoryLabel).put("optionRefresh", 1).toString()
            )
        val payload = JSONObject()
            .put("ms_codes", "2019061000").put("params", inner.toString())
            .put("system_info", sysInfo.toString()).toString()
        if (youkuTk.isEmpty()) {
            try { youkuRaw(payload) } catch (_: Exception) { }
        }
        var body = youkuRaw(payload)
        val ret = body.a("ret")
        if (ret != null && ret.length() > 0 && ret.optString(0).contains("TOKEN")) {
            body = youkuRaw(payload)
        }
        return body
    }

    private fun youkuCollect(node: Any?, out: MutableList<JSONObject>) {
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) youkuCollect(node.opt(i), out)
            is JSONObject -> {
                val d = node.o("data")
                if (d != null && d.s("title").isNotEmpty() &&
                    (d.s("img").isNotEmpty() || d.s("hImg").isNotEmpty())
                ) out.add(d)
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "action" || k == "trackShow" || k == "report") continue
                    youkuCollect(node.opt(k), out)
                }
            }
        }
    }

    private fun fetchYouku(category: Category, sort: String): List<RankItem> {
        val label = youkuCategories[category.id] ?: "电视剧"
        val sortValues = if (sort == "hot")
            listOf(youkuSorts.getValue("hot"), youkuSorts.getValue("play"))
        else listOf(youkuSorts[sort] ?: "7")
        val seen = mutableSetOf<String>()
        val items = mutableListOf<RankItem>()
        for (sv in sortValues) {
            val nodes = mutableListOf<JSONObject>()
            youkuCollect(youkuCall(label, sv), nodes)
            for (d in nodes) {
                val title = cleanTitle(d.s("title"))
                val key = normTitle(title)
                if (title.isEmpty() || !seen.add(key)) continue
                val tags = d.a("tags").objects()
                    .mapNotNull { it.o("text")?.s("title")?.takeIf { t -> t.isNotEmpty() } }
                val reason = d.o("reason")?.o("text")?.s("title") ?: ""
                val extraParts = mutableListOf<String>()
                if (reason.isNotEmpty()) extraParts.add(reason)
                tags.forEach { if (it !in extraParts) extraParts.add(it) }
                val videoId = d.o("preview")?.s("videoId") ?: ""
                items.add(
                    RankItem(
                        platform = "youku", platformLabel = "优酷",
                        category = category.id, categoryLabel = category.label,
                        rank = items.size + 1, rawId = videoId.ifEmpty { key },
                        title = title,
                        poster = fixUrl(d.s("img").ifEmpty { d.s("hImg") }),
                        backdrop = fixUrl(d.s("hImg").ifEmpty { d.s("img") }),
                        description = d.s("desc"), extra = extraParts.joinToString(" · "),
                        rating = null, year = null,
                        link = if (videoId.isNotEmpty())
                            "https://v.youku.com/v_show/id_$videoId.html"
                        else "https://so.youku.com/search/q_" + URLEncoder.encode(title, "UTF-8"),
                    )
                )
            }
            if (items.size >= 30) break
        }
        return items.take(30)
    }

    // ------------------------------------------------------------ 芒果TV
    private val mangoChannels = mapOf(
        "variety" to 1, "tv" to 2, "movie" to 3, "kids" to 10,
        "anime" to 50, "documentary" to 51,
    )
    private val mangoSorts = mapOf("hot" to "c2", "new" to "c1", "score" to "c4")

    private fun fetchMango(category: Category, page: Int, sort: String): PageResult {
        val channelId = mangoChannels[category.id] ?: 2
        val data = getJson(
            "https://pianku.api.mgtv.com/rider/list/pcweb/v3",
            headers = mapOf("Referer" to "https://www.mgtv.com/", "User-Agent" to UA_PC),
            params = mapOf(
                "platform" to "pcweb", "channelId" to channelId, "pn" to page,
                "pc" to 30, "sort" to (mangoSorts[sort] ?: "c2"), "kind" to "a1",
                "area" to "a1", "year" to "all", "chargeInfo" to "a1",
            ),
        )
        val docs = data.o("data")?.a("hitDocs").objects()
        val rankBase = (page - 1) * 30
        val items = docs.mapIndexed { idx, doc ->
            val extraParts = mutableListOf<String>()
            if (doc.s("updateInfo").isNotEmpty()) extraParts.add(doc.s("updateInfo"))
            doc.a("kind")?.let { arr ->
                for (i in 0 until arr.length()) str(arr.opt(i)).takeIf { it.isNotEmpty() }
                    ?.let { extraParts.add(it) }
            }
            doc.o("rightCorner")?.s("text")?.takeIf { it.isNotEmpty() }
                ?.let { extraParts.add(it) }
            val score = doc.s("zhihuScore").toDoubleOrNull()
            RankItem(
                platform = "mango", platformLabel = "芒果TV",
                category = category.id, categoryLabel = category.label,
                rank = rankBase + idx + 1, rawId = doc.s("clipId"),
                title = cleanTitle(doc.s("title")),
                poster = fixUrl(doc.s("imgV").ifEmpty { doc.s("img") }),
                backdrop = fixUrl(doc.s("imgUrlH").ifEmpty { doc.s("img") }),
                description = doc.s("story").ifEmpty { doc.s("subtitle") },
                extra = extraParts.joinToString(" · "),
                rating = score?.takeIf { it > 0 },
                year = doc.s("year").takeIf { it.matches(Regex("\\d{4}")) }?.toInt(),
                genres = doc.a("kind")?.let { arr ->
                    (0 until arr.length()).map { str(arr.opt(it)) }
                        .filter { it.isNotEmpty() }.joinToString(" / ")
                } ?: "",
                link = if (doc.s("playPartId").isNotEmpty())
                    "https://www.mgtv.com/b/${doc.s("clipId")}/${doc.s("playPartId")}.html"
                else "https://www.mgtv.com/lib/$channelId",
            )
        }
        return PageResult(items, items.size >= 30)
    }

    // ------------------------------------------------------------ 哔哩哔哩
    private val biliTypes = mapOf(
        "bangumi" to 1, "movie" to 2, "documentary" to 3,
        "guochuang" to 4, "tv" to 5, "variety" to 7,
    )

    private fun fetchBilibili(category: Category, page: Int, period: String): PageResult {
        val seasonType = biliTypes[category.id] ?: 1
        val api = if (seasonType == 1) "https://api.bilibili.com/pgc/web/rank/list"
        else "https://api.bilibili.com/pgc/season/rank/web/list"
        val data = getJson(
            api,
            headers = mapOf("Referer" to "https://www.bilibili.com/", "User-Agent" to UA_PC),
            params = mapOf("day" to if (period == "7") 7 else 3, "season_type" to seasonType),
        )
        val list = (data.o("result")?.a("list") ?: data.o("data")?.a("list")).objects()
        val pageSize = 30
        val start = (page - 1) * pageSize
        val items = list.drop(start).take(pageSize).mapIndexed { idx, v ->
            val rating = Regex("([\\d.]+)").find(v.s("rating"))?.groupValues?.get(1)?.toDoubleOrNull()
            val extraParts = mutableListOf<String>()
            val update = v.o("new_ep")?.s("index_show")?.ifEmpty { null } ?: v.s("desc")
            if (update.isNotEmpty()) extraParts.add(update)
            if (v.s("badge").isNotEmpty()) extraParts.add(v.s("badge"))
            val view = v.o("stat")?.optLong("view", 0) ?: 0
            if (view > 0) {
                extraParts.add(
                    "播放 " + when {
                        view >= 100_000_000 -> "%.1f亿".format(view / 100_000_000.0)
                        view >= 10_000 -> "%.1f万".format(view / 10_000.0)
                        else -> view.toString()
                    }
                )
            }
            RankItem(
                platform = "bilibili", platformLabel = "哔哩哔哩",
                category = category.id, categoryLabel = category.label,
                rank = v.optInt("rank", 0).takeIf { it > 0 } ?: (start + idx + 1),
                rawId = v.s("season_id"), title = cleanTitle(v.s("title")),
                poster = fixUrl(v.s("cover")),
                backdrop = fixUrl(v.s("ss_horizontal_cover").ifEmpty { v.s("cover") }),
                description = "", extra = extraParts.joinToString(" · "),
                rating = rating, year = null,
                link = fixUrl(v.s("url")).ifEmpty {
                    "https://www.bilibili.com/bangumi/play/ss${v.s("season_id")}"
                },
            )
        }
        return PageResult(items, start + pageSize < list.size)
    }

    // ------------------------------------------------------------ 豆瓣
    private data class DoubanConf(val type: String, val tag: String, val category: String)

    private val doubanTags = mapOf(
        "movie_hot" to DoubanConf("movie", "热门", "movie"),
        "movie_top" to DoubanConf("movie", "豆瓣高分", "movie"),
        "movie_cn" to DoubanConf("movie", "华语", "movie"),
        "tv_hot" to DoubanConf("tv", "热门", "tv"),
        "tv_cn" to DoubanConf("tv", "国产剧", "tv"),
        "tv_us" to DoubanConf("tv", "美剧", "tv"),
        "tv_kr" to DoubanConf("tv", "韩剧", "tv"),
        "tv_jp" to DoubanConf("tv", "日剧", "tv"),
        "variety" to DoubanConf("tv", "综艺", "variety"),
        "anime" to DoubanConf("tv", "日本动画", "anime"),
        "documentary" to DoubanConf("tv", "纪录片", "documentary"),
    )

    private fun fetchDouban(category: Category, page: Int, sort: String): PageResult {
        val conf = doubanTags[category.id] ?: doubanTags.getValue("movie_hot")
        val pageSize = 30
        val data = getJson(
            "https://movie.douban.com/j/search_subjects",
            headers = mapOf("Referer" to "https://movie.douban.com/", "User-Agent" to UA_PC),
            params = mapOf(
                "type" to conf.type, "tag" to conf.tag, "sort" to sort,
                "page_limit" to pageSize, "page_start" to (page - 1) * pageSize,
            ),
        )
        val subjects = data.a("subjects").objects()
        val rankBase = (page - 1) * pageSize
        val items = subjects.mapIndexed { idx, v ->
            val rating = v.s("rate").toDoubleOrNull()
            val extraParts = mutableListOf<String>()
            if (rating != null && rating > 0) extraParts.add("豆瓣 %.1f".format(rating))
            if (v.s("episodes_info").isNotEmpty()) extraParts.add(v.s("episodes_info"))
            if (v.optBoolean("is_new", false)) extraParts.add("新上榜")
            if (v.optBoolean("playable", false)) extraParts.add("可播放")
            RankItem(
                platform = "douban", platformLabel = "豆瓣",
                category = conf.category, categoryLabel = category.label,
                rank = rankBase + idx + 1, rawId = v.s("id"),
                title = cleanTitle(v.s("title")),
                poster = fixUrl(v.s("cover")), backdrop = "",
                description = "", extra = extraParts.joinToString(" · "),
                rating = rating?.takeIf { it > 0 }, year = null,
                link = fixUrl(v.s("url")),
            )
        }
        return PageResult(items, items.size >= pageSize)
    }

    // ------------------------------------------------------------ 全平台聚合
    private suspend fun fetchAll(category: Category): PageResult = coroutineScope {
        val biliCat = if (category.id == "anime") Category("bangumi", "番剧") else category
        val jobs = listOf(
            async { runCatching { fetchTencent(category, 1).items }.getOrDefault(emptyList()) },
            async { runCatching { fetchIqiyi(category, 1, "hot").items }.getOrDefault(emptyList()) },
            async { runCatching { fetchYouku(category, "hot") }.getOrDefault(emptyList()) },
            async { runCatching { fetchMango(category, 1, "hot").items }.getOrDefault(emptyList()) },
            async { runCatching { fetchBilibili(biliCat, 1, "3").items }.getOrDefault(emptyList()) },
        )
        val results = jobs.awaitAll()
        if (results.all { it.isEmpty() }) throw IllegalStateException("各平台接口均请求失败")
        val merged = mutableListOf<RankItem>()
        val byTitle = mutableMapOf<String, RankItem>()
        val maxLen = results.maxOfOrNull { it.size } ?: 0
        outer@ for (rank in 0 until maxLen) {
            for (list in results) {
                if (merged.size >= 50) break@outer
                val item = list.getOrNull(rank) ?: continue
                val key = normTitle(searchTitleOf(item.title))
                val kept = byTitle[key]
                if (kept != null) {
                    if (!kept.extra.contains(item.platformLabel)) {
                        kept.extra += " · 同上${item.platformLabel}第${item.rank}名"
                    }
                    continue
                }
                byTitle[key] = item
                merged.add(item)
            }
        }
        PageResult(
            merged.take(40).mapIndexed { idx, item ->
                item.copy(rank = idx + 1, sourceRank = item.rank)
            },
            false,
        )
    }
}
