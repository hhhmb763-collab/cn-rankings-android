package io.github.hhhmb763collab.cnrankings

import android.content.Intent
import android.net.Uri
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.MutatePriority
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.compose.LocalImageLoader
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Scaffold
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.switch.Switch
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.TopAppBar
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs
import kotlin.math.exp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        setContent {
            var themeMode by remember { mutableIntStateOf(prefs.getInt("themeMode", 0)) }
            val dark = when (themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            CouiTheme(darkTheme = dark) {
                RankingsApp(
                    themeMode = themeMode,
                    onThemeModeChange = {
                        themeMode = it
                        prefs.edit().putInt("themeMode", it).apply()
                    },
                )
            }
        }
    }
}

// 豆瓣图片域名 img*.doubanio.com 有防盗链：无 Referer 返回 418，带豆瓣 Referer 才 200。
// 给 Coil 的 OkHttp 加拦截器，只对 doubanio.com 补 Referer/UA，其他平台请求原样放行。
@Composable
private fun rememberPosterImageLoader(): ImageLoader {
    val context = LocalContext.current
    return remember {
        ImageLoader.Builder(context)
            .okHttpClient {
                OkHttpClient.Builder()
                    .addInterceptor(Interceptor { chain ->
                        val req = chain.request()
                        if (req.url.host.endsWith("doubanio.com")) {
                            chain.proceed(
                                req.newBuilder()
                                    .header("Referer", "https://movie.douban.com/")
                                    .header(
                                        "User-Agent",
                                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                                            "AppleWebKit/537.36 (KHTML, like Gecko) " +
                                            "Chrome/120.0 Safari/537.36",
                                    )
                                    .build()
                            )
                        } else {
                            chain.proceed(req)
                        }
                    })
                    .build()
            }
            .build()
    }
}

@Composable
private fun RankingsApp(themeMode: Int, onThemeModeChange: (Int) -> Unit) {
    val context = LocalContext.current
    val imageLoader = rememberPosterImageLoader()
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var tabIdx by remember { mutableIntStateOf(0) }
    var showPoster by remember { mutableStateOf(prefs.getBoolean("showPoster", true)) }
    var platformIdx by remember {
        mutableIntStateOf(prefs.getInt("defaultPlatform", 0).coerceIn(0, Catalog.platforms.lastIndex))
    }
    var categoryIdx by remember { mutableIntStateOf(0) }
    var sortIdx by remember { mutableIntStateOf(0) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<RankItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<RankItem?>(null) }
    val scope = rememberCoroutineScope()
    // 列表状态提升到详情页判断之前：进详情再返回时不销毁，滚动位置和已加载分页都保留
    val listState = rememberSaveable(saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
        androidx.compose.foundation.lazy.LazyListState()
    }

    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var autoCheckUpdate by remember { mutableStateOf(prefs.getBoolean("autoCheckUpdate", true)) }
    LaunchedEffect(Unit) {
        if (autoCheckUpdate) {
            // 启动自动检查：静默进行，有新版才在首页/设置小提示，失败不打扰
            runCatching { Updater.check(Updater.currentVersion(context)) }
                .onSuccess { updateInfo = it }
        }
    }

    val platform = Catalog.platforms[platformIdx]
    val category = platform.categories[categoryIdx.coerceIn(0, platform.categories.lastIndex)]
    val sort = platform.sorts.getOrNull(sortIdx)?.id

    // 评分排序在客户端对全部已加载条目全局重排（稳定排序，无评分排最后），
    // 避免接口分页顺序不严格时加载更多后评分回升
    fun sortedForSort(list: List<RankItem>): List<RankItem> =
        if (sort == "rank" || sort == "score")
            list.sortedWith(compareByDescending { it.rating ?: -1.0 })
        else list

    LaunchedEffect(platformIdx, categoryIdx, sortIdx, refreshKey) {
        loading = true
        error = null
        page = 1
        try {
            val result = Rankings.fetch(platform, category, sort, 1)
            items = sortedForSort(result.items)
            hasMore = result.hasMore && platform.paged
            if (result.items.isEmpty()) error = "榜单为空，接口可能暂时不可用"
        } catch (e: Exception) {
            items = emptyList()
            hasMore = false
            error = "加载失败：${e.message ?: e.javaClass.simpleName}"
        } finally {
            loading = false
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        val nextPage = page + 1
        scope.launch {
            try {
                val result = Rankings.fetch(platform, category, sort, nextPage)
                val seen = items.map { it.key }.toSet()
                items = sortedForSort(items + result.items.filter { it.key !in seen })
                page = nextPage
                hasMore = result.hasMore && result.items.isNotEmpty()
            } catch (e: Exception) {
                error = "加载更多失败：${e.message ?: e.javaClass.simpleName}"
                hasMore = false
            } finally {
                loadingMore = false
            }
        }
    }

    // 行在窗口中的位置（惯性滚动中点击时按落点找行用）
    val rowBounds = remember { mutableMapOf<String, Rect>() }
    var listOrigin by remember { mutableStateOf(Offset.Zero) }

    val detail = selected
    if (detail != null) {
        BackHandler { selected = null }
        CompositionLocalProvider(LocalImageLoader provides imageLoader) {
            DetailPage(item = detail, aggregate = platform.id == "all", onBack = { selected = null })
        }
        return
    }

    LaunchedEffect(listState, hasMore, items.size) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
        }.collect { (last, total) ->
            if (hasMore && items.isNotEmpty() && total > 0 && last >= total - 2) loadMore()
        }
    }

    CompositionLocalProvider(LocalImageLoader provides imageLoader) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    BasicText(
                        if (tabIdx == 0) "${platform.boardTitle}-${category.label}" else "设置",
                        style = LocalCouiTextStyle.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (tabIdx == 0) Button(
                        onClick = { refreshKey++ },
                        style = CouiButtonStyle.Secondary,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    ) {
                        Text(text = "刷新", kind = CouiTextKind.Button)
                    }
                },
            )
        },
        bottomBar = {
            if (Build.VERSION.SDK_INT >= 34) {
                NavigationBar(
                    items = listOf(
                        CouiNavigationItem(
                            title = "首页",
                            icon = CouiIcons.Filled.Grid,
                            selectedIcon = CouiIcons.Filled.Grid,
                        ),
                        CouiNavigationItem(
                            title = "设置",
                            icon = CouiIcons.Outlined.Setting,
                            selectedIcon = CouiIcons.Filled.Setting,
                        ),
                    ),
                    selectedIndex = tabIdx,
                    visible = true,
                    onSelection = { tabIdx = it },
                )
            } else {
                SelectorRow(
                    labels = listOf("首页", "设置"),
                    selected = tabIdx,
                    onSelect = { tabIdx = it },
                )
            }
        },
    ) { padding ->
        if (tabIdx == 1) {
            SettingsPage(
                padding = padding,
                themeMode = themeMode,
                onThemeModeChange = onThemeModeChange,
                defaultPlatform = prefs.getInt("defaultPlatform", 0)
                    .coerceIn(0, Catalog.platforms.lastIndex),
                onDefaultPlatformChange = {
                    prefs.edit().putInt("defaultPlatform", it).apply()
                },
                showPoster = showPoster,
                onShowPosterChange = {
                    showPoster = it
                    prefs.edit().putBoolean("showPoster", it).apply()
                },
                updateInfo = updateInfo,
                onUpdateInfoChange = { updateInfo = it },
                autoCheckUpdate = autoCheckUpdate,
                onAutoCheckUpdateChange = {
                    autoCheckUpdate = it
                    prefs.edit().putBoolean("autoCheckUpdate", it).apply()
                },
            )
        } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().consumeWindowInsets(padding)
                .onGloballyPositioned { listOrigin = it.boundsInRoot().topLeft }
                // 惯性滚动中点击：按下立即停滚，抬起时若是轻点（位移小、时间短）
                // 直接打开落点所在行，不让这次点击被滚动吞掉；拖动则不干预、正常滚动。
                .pointerInput(items) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val down = event.changes.firstOrNull { it.changedToDown() }
                                ?: continue
                            if (!listState.isScrollInProgress) continue
                            scope.launch {
                                listState.scroll(MutatePriority.PreventUserInput) { }
                            }
                            val downPos = down.position
                            var moved = false
                            var upPos: Offset? = null
                            var upTime = 0L
                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if ((ch.position - downPos).getDistance() >
                                    viewConfiguration.touchSlop
                                ) moved = true
                                if (ch.changedToUp()) {
                                    upPos = ch.position
                                    upTime = ch.uptimeMillis
                                    if (!moved) ch.consume()
                                    break
                                }
                                if (!ch.pressed) break
                            }
                            val up = upPos
                            if (!moved && up != null && upTime - down.uptimeMillis < 500) {
                                val rootPos = listOrigin + up
                                val hit = items.firstOrNull {
                                    rowBounds[it.key]?.contains(rootPos) == true
                                }
                                if (hit != null) selected = hit
                            }
                        }
                    }
                },
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            updateInfo?.let { info ->
                item(key = "update-banner") {
                    Group {
                        Item(
                            onClick = { tabIdx = 1 },
                            title = {
                                Text(
                                    text = "发现新版 v${info.version}，点这里去设置更新",
                                    kind = CouiTextKind.ItemTitle,
                                )
                            },
                        )
                    }
                }
            }
            item(key = "platforms") {
                SelectorRow(
                    labels = Catalog.platforms.map { it.label },
                    selected = platformIdx,
                    onSelect = {
                        platformIdx = it
                        categoryIdx = 0
                        sortIdx = 0
                    },
                )
            }
            item(key = "categories") {
                SelectorRow(
                    labels = platform.categories.map { it.label },
                    selected = categoryIdx,
                    onSelect = { categoryIdx = it },
                )
            }
            if (platform.sorts.isNotEmpty()) {
                item(key = "sorts") {
                    Group {
                        SegmentedControl(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            labels = platform.sorts.map { it.label },
                            selectedIndex = sortIdx.coerceIn(0, platform.sorts.lastIndex),
                            onSelected = { sortIdx = it },
                            small = true,
                        )
                    }
                }
            }
            when {
                loading -> item(key = "loading") {
                    Group {
                        Item(title = {
                            Text(text = "正在加载${platform.label}榜单…", kind = CouiTextKind.ItemTitle)
                        })
                    }
                }
                error != null && items.isEmpty() -> item(key = "error") {
                    Group(title = "出错了") {
                        Item(
                            summary = {
                                Text(text = error ?: "", kind = CouiTextKind.ItemSummary)
                            },
                            title = {
                                Text(text = "榜单加载失败", kind = CouiTextKind.ItemTitle)
                            },
                        )
                        Item(title = {
                            Button(
                                onClick = { refreshKey++ },
                                style = CouiButtonStyle.Primary,
                                modifier = Modifier.width(120.dp),
                            ) {
                                Text(text = "重试", kind = CouiTextKind.Button)
                            }
                        })
                    }
                }
                else -> {
                    item(key = "list") {
                        Group(title = "${platform.boardTitle}-${category.label}") {
                            items.forEachIndexed { index, item ->
                                if (index > 0) Divider()
                                RankRow(
                                    item = item,
                                    displayRank = index + 1,
                                    aggregate = platform.id == "all",
                                    showPoster = showPoster,
                                    onClick = { selected = item },
                                    onBounds = { rowBounds[item.key] = it },
                                )
                            }
                        }
                    }
                    if (error != null) {
                        item(key = "more-error") {
                            Group {
                                Item(title = {
                                    Text(text = error ?: "", kind = CouiTextKind.ItemSummary)
                                })
                            }
                        }
                    }
                    if (loadingMore) {
                        item(key = "loading-more") {
                            Group {
                                Item(title = {
                                    Text(text = "正在加载更多…", kind = CouiTextKind.ItemSummary)
                                })
                            }
                        }
                    } else if (hasMore) {
                        item(key = "load-more") {
                            Group {
                                Item(onClick = { loadMore() }, title = {
                                    Text(text = "加载更多", kind = CouiTextKind.ItemTitle)
                                })
                            }
                        }
                    }
                }
            }
        }
        }
    }
    }
}

@Composable
private fun SelectorRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = CouiTheme.colorScheme
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(selected, labels.size) {
        if (selected in labels.indices) rowState.animateScrollToItem(selected)
    }
    // 自定义横向拖拽：Initial 阶段观察、超过 4dp 小阈值才接管并消费，
    // 慢拖跟手（远程鼠标慢拖也有效），未超阈值不消费、chip 点选正常；
    // 松手按速度惯性甩动；滚轮横滚一并处理。
    var pendingScroll = 0f
    var scrollJob: Job? = null
    fun queueScroll(delta: Float) {
        pendingScroll += delta
        if (scrollJob?.isActive == true) return
        scrollJob = scope.launch {
            while (pendingScroll != 0f) {
                val d = pendingScroll
                pendingScroll = 0f
                rowState.scrollBy(d)
            }
        }
    }
    fun fling(velocity: Float) {
        scope.launch {
            var v = velocity
            var last = withFrameMillis { it }
            while (abs(v) > 60f) {
                val now = withFrameMillis { it }
                val dt = (now - last) / 1000f
                last = now
                if (dt <= 0f) continue
                val want = v * dt
                val consumed = rowState.scrollBy(want)
                if (abs(consumed) < abs(want) * 0.5f) break
                v *= exp(-dt * 4f)
            }
        }
    }
    LazyRow(
        state = rowState,
        userScrollEnabled = false,
        modifier = Modifier.fillMaxWidth()
            .pointerInput(Unit) {
                val threshold = 4.dp.toPx()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Scroll) {
                            val delta = event.changes.firstOrNull()?.scrollDelta
                            if (delta != null && (delta.x != 0f || delta.y != 0f)) {
                                queueScroll((delta.x + delta.y) * 40f)
                                event.changes.forEach { it.consume() }
                            }
                            continue
                        }
                        val down = event.changes.firstOrNull { it.changedToDown() } ?: continue
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var lastX = down.position.x
                        var cumX = 0f
                        var dragging = false
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Initial)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            tracker.addPosition(ch.uptimeMillis, ch.position)
                            val dx = ch.position.x - lastX
                            lastX = ch.position.x
                            cumX += dx
                            if (!dragging && abs(cumX) > threshold) {
                                dragging = true
                                queueScroll(-cumX)
                            } else if (dragging) {
                                queueScroll(-dx)
                            }
                            if (dragging) ch.consume()
                            if (ch.changedToUp()) {
                                if (dragging) fling(-tracker.calculateVelocity().x)
                                break
                            }
                            if (!ch.pressed) break
                        }
                    }
                }
            },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(labels) { index, label ->
            val isSelected = index == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isSelected) colors.accent else colors.container)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = label,
                    style = TextStyle(
                        color = if (isSelected) Color.White else colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
@Composable
private fun RankRow(
    item: RankItem,
    displayRank: Int,
    aggregate: Boolean,
    showPoster: Boolean,
    onClick: () -> Unit,
    onBounds: (Rect) -> Unit = {},
) {
    val colors = CouiTheme.colorScheme
    Box(Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) }) {
    Item(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = displayRank.toString(),
                    style = TextStyle(
                        color = if (displayRank <= 3) colors.accent else colors.onSurfaceVariant,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.width(36.dp),
                )
                if (showPoster && item.poster.isNotEmpty()) {
                    AsyncImage(
                        model = bigPoster(item.poster),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 52.dp, height = 74.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.container),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        kind = CouiTextKind.ItemTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = if (aggregate) {
                        listOfNotNull(
                            item.rating?.let { "评分 %.1f".format(it) },
                            item.year?.toString(),
                            "${item.platformLabel} · 原榜第 ${item.sourceRank}",
                        ).joinToString(" · ")
                    } else {
                        listOfNotNull(
                            item.rating?.let { "评分 %.1f".format(it) },
                            item.year?.toString(),
                            item.platformLabel.takeIf { item.platform != "douban" },
                        ).joinToString(" · ")
                    }
                    if (meta.isNotEmpty()) {
                        Text(text = meta, kind = CouiTextKind.ItemSummary, color = colors.accent)
                    }
                    if (item.extra.isNotEmpty()) {
                        Text(
                            text = item.extra,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.description.isNotEmpty()) {
                        Text(
                            text = item.description,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
    )
    }
}


@Composable
private fun SettingsPage(
    padding: PaddingValues,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    defaultPlatform: Int,
    onDefaultPlatformChange: (Int) -> Unit,
    showPoster: Boolean,
    onShowPosterChange: (Boolean) -> Unit,
    updateInfo: UpdateInfo?,
    onUpdateInfoChange: (UpdateInfo?) -> Unit,
    autoCheckUpdate: Boolean,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
) {
    var defaultIdx by remember { mutableIntStateOf(defaultPlatform) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }

    fun installApk(file: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            updateStatus = "需要先允许本应用安装未知应用，授权后回来再点下载更新"
            runCatching {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.packageName),
                    )
                )
            }
            return
        }
        val uri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", file,
        )
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure { updateStatus = "打开安装器失败：${it.message ?: it.javaClass.simpleName}" }
    }

    fun startDownload(info: UpdateInfo) {
        downloadProgress = 0f
        updateStatus = "正在下载 v${info.version}…"
        downloadJob = scope.launch {
            try {
                val file = Updater.download(context, info) { done, total ->
                    downloadProgress = if (total > 0) done.toFloat() / total else null
                }
                updateStatus = "下载完成，正在打开安装器…"
                installApk(file)
            } catch (e: CancellationException) {
                updateStatus = "已取消下载"
            } catch (e: Exception) {
                updateStatus = "下载失败：${e.message ?: e.javaClass.simpleName}，可重试"
            } finally {
                downloadJob = null
                downloadProgress = null
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
        contentPadding = PaddingValues(
            top = padding.calculateTopPadding(),
            bottom = padding.calculateBottomPadding() + 24.dp,
        ),
    ) {
        item(key = "appearance") {
            Group(title = "外观") {
                Item(title = {
                    Text(text = "深浅色模式", kind = CouiTextKind.ItemTitle)
                })
                SegmentedControl(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    labels = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = themeMode.coerceIn(0, 2),
                    onSelected = onThemeModeChange,
                    small = true,
                )
                Divider()
                Item(
                    title = { Text(text = "显示海报", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(text = "关闭后榜单只显示文字，加载更快", kind = CouiTextKind.ItemSummary)
                    },
                    trailing = {
                        Switch(checked = showPoster, onCheckedChange = onShowPosterChange)
                    },
                )
            }
        }
        item(key = "default-platform") {
            Group(title = "默认平台") {
                Item(summary = {
                    Text(text = "下次打开 App 时默认显示的平台", kind = CouiTextKind.ItemSummary)
                }, title = {
                    Text(text = "启动平台", kind = CouiTextKind.ItemTitle)
                })
            }
            SelectorRow(
                labels = Catalog.platforms.map { it.label },
                selected = defaultIdx,
                onSelect = {
                    defaultIdx = it
                    onDefaultPlatformChange(it)
                },
            )
        }
        item(key = "about") {
            Group(title = "关于与更新") {
                Item(
                    title = { Text(text = "国内影视排行榜", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(
                            text = "版本 " + Updater.currentVersion(context) +
                                " · 腾讯/爱奇艺/优酷/芒果/B站/豆瓣与全平台聚合榜，数据直连各平台公开接口",
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                )
                Divider()
                Item(
                    title = { Text(text = "启动时自动检查更新", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(text = "有新版时只在首页和这里小提示，不弹窗", kind = CouiTextKind.ItemSummary)
                    },
                    trailing = {
                        Switch(checked = autoCheckUpdate, onCheckedChange = onAutoCheckUpdateChange)
                    },
                )
                Divider()
                Item(title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (checking) return@Button
                                checking = true
                                updateStatus = "正在检查更新…"
                                scope.launch {
                                    try {
                                        val info = Updater.check(Updater.currentVersion(context))
                                        onUpdateInfoChange(info)
                                        updateStatus = if (info == null)
                                            "已是最新版 v" + Updater.currentVersion(context)
                                        else "发现新版 v${info.version}"
                                    } catch (e: Exception) {
                                        updateStatus =
                                            "检查更新失败：${e.message ?: e.javaClass.simpleName}"
                                    } finally {
                                        checking = false
                                    }
                                }
                            },
                            style = CouiButtonStyle.Secondary,
                            modifier = Modifier.width(120.dp),
                        ) {
                            Text(text = if (checking) "检查中…" else "检查更新", kind = CouiTextKind.Button)
                        }
                        if (updateInfo != null && downloadJob == null) {
                            Button(
                                onClick = { startDownload(updateInfo) },
                                style = CouiButtonStyle.Primary,
                                modifier = Modifier.width(120.dp),
                            ) {
                                Text(text = "下载更新", kind = CouiTextKind.Button)
                            }
                        }
                        if (downloadJob != null) {
                            Button(
                                onClick = { downloadJob?.cancel() },
                                style = CouiButtonStyle.Secondary,
                                modifier = Modifier.width(120.dp),
                            ) {
                                Text(text = "取消下载", kind = CouiTextKind.Button)
                            }
                        }
                    }
                })
                updateInfo?.let { info ->
                    Divider()
                    Item(
                        title = {
                            Text(
                                text = "新版 v${info.version}" +
                                    if (info.sizeBytes > 0)
                                        " · %.1f MB".format(info.sizeBytes / 1024.0 / 1024.0)
                                    else "",
                                kind = CouiTextKind.ItemTitle,
                            )
                        },
                        summary = {
                            Text(
                                text = info.notes.ifEmpty { "暂无更新说明" },
                                kind = CouiTextKind.ItemSummary,
                            )
                        },
                    )
                }
                downloadProgress?.let { progress ->
                    Divider()
                    Item(
                        title = {
                            Text(
                                text = "下载进度 ${(progress * 100).toInt()}%",
                                kind = CouiTextKind.ItemTitle,
                            )
                        },
                        summary = {
                            Box(
                                Modifier.fillMaxWidth().height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(CouiTheme.colorScheme.container)
                            ) {
                                Box(
                                    Modifier.fillMaxWidth(progress.coerceIn(0f, 1f))
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(CouiTheme.colorScheme.accent)
                                )
                            }
                        },
                    )
                }
                updateStatus?.let { status ->
                    Divider()
                    Item(title = {
                        Text(text = status, kind = CouiTextKind.ItemSummary)
                    })
                }
            }
        }
    }
}

@Composable
private fun DetailPage(item: RankItem, aggregate: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = CouiTheme.colorScheme
    var info by remember(item.key) { mutableStateOf<DetailInfo?>(null) }
    var infoLoading by remember(item.key) { mutableStateOf(false) }
    LaunchedEffect(item.key) {
        infoLoading = true
        info = Rankings.fetchDetail(item)
        infoLoading = false
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    BasicText(
                        "${item.platformLabel}-${item.categoryLabel}",
                        style = LocalCouiTextStyle.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    Button(
                        onClick = onBack,
                        style = CouiButtonStyle.Secondary,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    ) {
                        Text(text = "返回", kind = CouiTextKind.Button)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            // 豆瓣列表图是 s_ratio 小图，详情页换 m_ratio 中图更清晰（同域名同路径规则）
            fun bigPoster(u: String) =
                if (u.contains("doubanio.com")) u.replace("s_ratio_poster", "m_ratio_poster") else u
            val hero = bigPoster(item.backdrop.ifEmpty { item.poster })
            if (hero.isNotEmpty()) {
                AsyncImage(
                    model = hero,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.container),
                )
                Spacer(Modifier.height(16.dp))
            }
            Row(verticalAlignment = Alignment.Top) {
                if (item.poster.isNotEmpty()) {
                    AsyncImage(
                        model = item.poster,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 84.dp, height = 120.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.container),
                    )
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    BasicText(
                        text = item.title,
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Spacer(Modifier.height(6.dp))
                    val meta = listOfNotNull(
                        if (aggregate)
                            "聚合第${item.rank} · ${item.platformLabel}原榜第${item.sourceRank}名"
                        else "${item.platformLabel}第${item.rank}名",
                        item.rating?.let { "评分 %.1f".format(it) },
                        (info?.year ?: item.year)?.toString(),
                    ).joinToString(" · ")
                    Text(text = meta, kind = CouiTextKind.ItemSummary, color = colors.accent)
                    if (item.extra.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.extra,
                            kind = CouiTextKind.ItemSummary,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            val genres = info?.genres?.ifEmpty { item.genres } ?: item.genres
            val area = info?.area?.ifEmpty { item.area } ?: item.area
            val directors = info?.directors?.ifEmpty { item.directors } ?: item.directors
            val actors = info?.actors?.ifEmpty { item.actors } ?: item.actors
            val intro = info?.intro?.ifEmpty { item.description } ?: item.description
            val infoLines = listOfNotNull(
                genres.takeIf { it.isNotEmpty() }?.let { "类型：$it" },
                area.takeIf { it.isNotEmpty() }?.let { "地区：$it" },
                info?.extraLine?.takeIf { it.isNotEmpty() },
                directors.takeIf { it.isNotEmpty() }?.let { "导演：$it" },
                actors.takeIf { it.isNotEmpty() }?.let { "主演：$it" },
                info?.staff?.takeIf { it.isNotEmpty() }?.let { "制作：$it" },
            )
            if (infoLines.isNotEmpty() || infoLoading) {
                Spacer(Modifier.height(18.dp))
                Group(title = "详情") {
                    infoLines.forEachIndexed { index, line ->
                        if (index > 0) Divider()
                        Item(title = {
                            Text(text = line, kind = CouiTextKind.ItemSummary)
                        })
                    }
                    if (infoLoading) {
                        if (infoLines.isNotEmpty()) Divider()
                        Item(title = {
                            Text(text = "正在加载详情…", kind = CouiTextKind.ItemSummary)
                        })
                    }
                }
            }
            if (intro.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Group(title = "简介") {
                    Item(title = {
                        Text(text = intro, kind = CouiTextKind.ItemSummary)
                    })
                }
            }
            Spacer(Modifier.height(20.dp))
            if (item.link.isNotEmpty()) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.link)))
                        }
                    },
                    style = CouiButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "打开${item.platformLabel}链接", kind = CouiTextKind.Button)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
