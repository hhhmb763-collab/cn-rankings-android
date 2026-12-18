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
import androidx.compose.animation.core.rememberSplineBasedDecay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateDecay
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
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
import kotlinx.coroutines.launch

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

@Composable
private fun RankingsApp(themeMode: Int, onThemeModeChange: (Int) -> Unit) {
    val context = LocalContext.current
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

    val detail = selected
    if (detail != null) {
        BackHandler { selected = null }
        DetailPage(item = detail, aggregate = platform.id == "all", onBack = { selected = null })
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
            )
        } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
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

@Composable
private fun SelectorRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val colors = CouiTheme.colorScheme
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()
    LaunchedEffect(selected, labels.size) {
        if (selected in labels.indices) rowState.animateScrollToItem(selected)
    }
    LazyRow(
        state = rowState,
        // 关掉 LazyRow 自带滚动，改用 draggable 统一处理触摸与鼠标拖拽
        // （远程控制的鼠标拖拽在自带滚动下无反应），带惯性甩动；滚轮单独处理
        userScrollEnabled = false,
        modifier = Modifier.fillMaxWidth()
            .draggable(
                state = rememberDraggableState { delta ->
                    scope.launch { rowState.scrollBy(-delta) }
                },
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    scope.launch { rowState.animateDecay(-velocity, decay) }
                },
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val delta = event.changes.firstOrNull()?.scrollDelta
                            if (delta != null && (delta.x != 0f || delta.y != 0f)) {
                                scope.launch { rowState.scrollBy((delta.x + delta.y) * 40f) }
                                event.changes.forEach { it.consume() }
                            }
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
private fun RankRow(item: RankItem, displayRank: Int, aggregate: Boolean, showPoster: Boolean, onClick: () -> Unit) {
    val colors = CouiTheme.colorScheme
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
                        model = item.poster,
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


@Composable
private fun SettingsPage(
    padding: PaddingValues,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    defaultPlatform: Int,
    onDefaultPlatformChange: (Int) -> Unit,
    showPoster: Boolean,
    onShowPosterChange: (Boolean) -> Unit,
) {
    var defaultIdx by remember { mutableIntStateOf(defaultPlatform) }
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
            Group(title = "关于") {
                Item(
                    title = { Text(text = "国内影视排行榜", kind = CouiTextKind.ItemTitle) },
                    summary = {
                        Text(
                            text = "版本 0.2.1 · 腾讯/爱奇艺/优酷/芒果/B站/豆瓣与全平台聚合榜，数据直连各平台公开接口",
                            kind = CouiTextKind.ItemSummary,
                        )
                    },
                )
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
            val hero = item.backdrop.ifEmpty { item.poster }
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
