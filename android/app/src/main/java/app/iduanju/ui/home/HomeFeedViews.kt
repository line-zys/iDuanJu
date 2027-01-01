package app.iduanju.ui.home

import app.iduanju.ui.components.LocalHomeHeaderInset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.iduanju.ui.components.*
import dev.chrisbanes.haze.hazeSource

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGRankGenre
import app.iduanju.core.hongguo.HGRankSub
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.data.WatchProgress
import app.iduanju.plugin.PluginStore
import app.iduanju.ui.Routes
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Composable
internal fun FeedPage(source: HomeSource, onOpen: (String) -> Unit) {
    val subs = remember(source) { source.subs() }
    if (subs.isEmpty()) { EmptyState("「${source.label}」Android 版尚未移植", Modifier.padding(top = 80.dp)); return }
    val tab = subs.getOrNull(HomeSubSel.map[source.label] ?: 0) ?: subs.first()
    val boards = remember(tab) { (tab as? HomeTab.Hongguo)?.g?.let { g -> g.subs.map { BoardSpec.Hongguo(g, it) } } ?: emptyList() }
    val list = rememberSaveable(tab.subLabel, saver = LazyListState.Saver) { LazyListState() }
    ReportScrolled(list)
    // 修订号参与 key：同步重建了首页缓存后必须重新拉取，否则会一直停在骨架屏。
    LaunchedEffect(tab, HomeCacheRevision.value) { boards.firstOrNull()?.let { BoardCache.load(it) } }

    val subTabs: @Composable (Modifier) -> Unit = { m ->
        ContinuityCapsuleTabs(subs, tab, { it.subLabel }, { HomeSubSel.map[source.label] = subs.indexOf(it) }, m)
    }
    if (tab == HomeTab.ActorRank) {
        app.iduanju.ui.profile.ActorRankList(rootBottomInset() + 16.dp, list) { subTabs(Modifier.padding(bottom = 6.dp)) }
        return
    }
    val metrics = LocalLayoutMetrics.current
    val library = IdjApp.instance.library
    // 常驻「继续观看」：跨片源展示，不跟当前源过滤；key 跟随历史变化，避免切页后拿到旧列表。
    val historySize = library.history.size
    val latestAt = library.history.maxOfOrNull { it.updatedAt } ?: 0L
    val watching by remember(historySize, latestAt) {
        derivedStateOf { library.continueWatching.take(10) }
    }
    val scope = rememberCoroutineScope()
    var refreshing by remember(tab) { mutableStateOf(false) }
    GlassPullToRefresh(refreshing, {
        if (!refreshing) scope.launch {
            refreshing = true
            try { boards.mapNotNull { BoardCache.load(it, force = true) }.joinAll() } finally { refreshing = false }
        }
    }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = LocalHomeHeaderInset.current, bottom = rootBottomInset() + 16.dp)) {
            if (subs.size > 1) item("tabs", "tabs") { subTabs(Modifier.padding(horizontal = metrics.pagePadding).padding(bottom = 16.dp)) }
            item("hero", "hero") { FeedHero(boards.firstOrNull(), onOpen) }
            // 常驻：任何片源下都显示「继续观看」（以前只有红果/首个插件源才显示，换源就消失）。
            if (watching.isNotEmpty()) item("watching", "watching") {
                Box(Modifier.padding(top = 26.dp, bottom = 2.dp)) { ContinueRow(watching, onOpen) }
            }
            itemsIndexed(boards, key = { _, b -> b.id }, contentType = { _, _ -> "shelf" }) { n, b -> BoardShelf(b, n == 0, onOpen) }
        }
    }
}

/** Native editorial home layout for plugins: SegmentedTabs + PosterHero + ContinueRow + BoardShelf + optional 剧星榜. */
@Composable
internal fun PluginEditorialPage(p: PluginStore.Installed, isPrimary: Boolean, onOpen: (String) -> Unit) {
    val feed: HomeFeedState = viewModel()
    val cats = PluginEditorialCache.categories[p.id]
    var bootstrapped by remember(p.id) { mutableStateOf(cats != null) }
    var bootErr by remember(p.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun bootstrap(force: Boolean = false) {
        if (!force && PluginEditorialCache.categories[p.id] != null) {
            bootstrapped = true
            return
        }
        bootErr = null
        bootErr = feed.bootstrap(p, force)
        bootstrapped = true
    }

    LaunchedEffect(p.id, p.version, cats == null) { bootstrap(cats == null) }

    val tabs = remember(p.id, cats) { buildPluginSubTabs(p, cats.orEmpty()) }
    if (!bootstrapped && cats == null) {
        val metrics = LocalLayoutMetrics.current
        Column(Modifier.fillMaxSize().padding(top = LocalHomeHeaderInset.current + 12.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            // 与真 Hero 同高同圆角，避免加载完成时高度跳变。
            // 用 aspectRatio 表达同样的 宽:高 ≈ 1:0.56，不必为了拿 maxWidth 引入 BoxWithConstraints。
            SkeletonBlock(
                Modifier.fillMaxWidth().padding(horizontal = metrics.pagePadding).aspectRatio(1f / 0.56f),
                GLASS_CONTROL_RADIUS,
            )
            Row(Modifier.padding(horizontal = metrics.pagePadding), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(if (metrics.tier == SizeTier.Compact) 3 else 5) { PosterSkeleton(Modifier.weight(1f)) }
            }
        }
        return
    }
    if (bootErr != null && cats == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ErrorState("加载失败", note = bootErr) { scope.launch { bootstrap(true) } }
        }
        return
    }
    if (tabs.isEmpty()) {
        PluginFeedPage(p, onOpen, isPrimary = isPrimary)
        return
    }

    val selIdx = (PluginEditorialCache.selectedTab[p.id] ?: 0).coerceIn(0, tabs.lastIndex)
    val active = tabs[selIdx]
    val list = rememberSaveable("pl:${p.id}:${active.id}", saver = LazyListState.Saver) { LazyListState() }
    ReportScrolled(list)

    val subTabs: @Composable (Modifier) -> Unit = { m ->
        if (tabs.size > 4) {
            LazyRow(m.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tabs, key = { it.id }) { t ->
                    OptionChip(t.label, t == active, minHeight = 36.dp) {
                        PluginEditorialCache.selectedTab[p.id] = tabs.indexOf(t).coerceAtLeast(0)
                    }
                }
            }
        } else {
            ContinuityCapsuleTabs(tabs, active, { it.label }, { PluginEditorialCache.selectedTab[p.id] = tabs.indexOf(it).coerceAtLeast(0) }, m)
        }
    }

    if (active is PluginSubTab.ActorRank) {
        app.iduanju.ui.profile.ActorRankList(rootBottomInset() + 16.dp, list, preferredPluginId = p.id) {
            if (tabs.size > 1) subTabs(Modifier.padding(bottom = 6.dp))
        }
        return
    }

    val boards = (active as PluginSubTab.Group).boards
    LaunchedEffect(p.id, active.id, HomeCacheRevision.value) { boards.firstOrNull()?.let { BoardCache.load(it) } }
    val metrics = LocalLayoutMetrics.current
    val library = IdjApp.instance.library
    // 常驻「继续观看」：跨片源展示，不跟当前源过滤；key 跟随历史变化，避免切页后拿到旧列表。
    val historySize = library.history.size
    val latestAt = library.history.maxOfOrNull { it.updatedAt } ?: 0L
    val watching by remember(historySize, latestAt) {
        derivedStateOf { library.continueWatching.take(10) }
    }
    var refreshing by remember(p.id, active.id) { mutableStateOf(false) }

    GlassPullToRefresh(refreshing, {
        if (!refreshing) scope.launch {
            refreshing = true
            // 刷新是用户「要最新数据」的明确意图：同时重建分类，否则插件更换榜单后永远看不到。
            try { feed.refreshAll(p, boards) } finally { refreshing = false }
        }
    }, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = LocalHomeHeaderInset.current, bottom = rootBottomInset() + 16.dp)) {
            if (tabs.size > 1) item("tabs", "tabs") { subTabs(Modifier.padding(horizontal = metrics.pagePadding).padding(bottom = 16.dp)) }
            item("hero", "hero") { FeedHero(boards.firstOrNull(), onOpen) }
            // 常驻：换到任何插件源都保留「继续观看」，不再依赖 isPrimary。
            if (watching.isNotEmpty()) item("watching", "watching") {
                Box(Modifier.padding(top = 26.dp, bottom = 2.dp)) { ContinueRow(watching, onOpen) }
            }
            itemsIndexed(boards, key = { _, b -> b.id }, contentType = { _, _ -> "shelf" }) { n, b -> BoardShelf(b, n == 0, onOpen) }
        }
    }
}

private const val HERO_PICKS = 5

/** Hero of the first board: its top picks, a skeleton while they load, or a retry block. */
@Composable
private fun FeedHero(board: BoardSpec?, onOpen: (String) -> Unit) {
    val items = board?.let { BoardCache.items[it.id] }
    // 每日推荐轮换：dateKey 变化（跨 0 点 / 回前台）会触发 BoardCache 重建 → items 变 → 这里重洗。
    val picks = remember(items, DailyHero.dateKey) { items?.let { DailyHero.pick(it) }.orEmpty() }
    val failed = board?.let { BoardCache.failed[it.id] }
    when {
        picks.isNotEmpty() -> PosterHero(board!!.title, picks, onOpen)
        items == null && failed != null -> ErrorState("加载失败", note = failed) { BoardCache.load(board, force = true) }
        // 骨架高度必须与真 Hero 一致（Hero ≈ 宽 × 0.56），否则加载完会跳一下。
        items == null -> SkeletonBlock(
            Modifier.fillMaxWidth().padding(horizontal = LocalLayoutMetrics.current.pagePadding).aspectRatio(1f / 0.56f),
            GLASS_CONTROL_RADIUS,
        )
    }
}

private val HeroShape = RoundedCornerShape(GLASS_CONTROL_RADIUS)
private val HeroGold: Color @Composable get() = IdjThemeColors.accentWarm
private val NoFontPadding = PlatformTextStyle(includeFontPadding = false)
private val HeroTitle = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, platformStyle = NoFontPadding)
private val HeroMeta = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, platformStyle = NoFontPadding)
private val HeroSideScrim = Brush.linearGradient(listOf(Color.Black.copy(0.42f), Color.Black.copy(0.70f)))

private fun heroKicker(board: String, i: Int) = if (board.isEmpty()) "TOP ${i + 1}" else "$board · TOP ${i + 1}"
private fun heroMeta(s: HGSeries) = listOf(
    // 副标题去重：tags 里互相包含的题材（"都市"+"都市玄幻"）只留最长的一个。
    s.tags.filter { t -> s.tags.none { it != t && it.contains(t) } }.take(1).ifEmpty { s.tags.take(1) }
        .joinToString("") + (if (s.episodeCount > 0) (if (s.tags.isNotEmpty()) " · " else "") + "${s.episodeCount}集" else "")
).filter { it.isNotBlank() }

/** Duanjuzhijia-skin hero: blurred ambience layer + sharp face-centered subject on a dark ground. */
@Composable
internal fun PosterHero(board: String, picks: List<HGSeries>, onOpen: (String) -> Unit, horizontalPadding: Dp = LocalLayoutMetrics.current.pagePadding) {
    val pager = rememberPagerState { picks.size }
    // Follows settledPage: currentPage flips halfway through the animation, which would restart the wait
    // and cancel the scroll, leaving the hero stuck between two pages.
    LaunchedEffect(pager, picks.size) {
        if (picks.size > 1) snapshotFlow { pager.settledPage }.collectLatest { page ->
            // 3 秒一轮播（原来 6 秒，配合下面的柔和过渡才不显突兀）。
            delay(3000)
            // 先等用户彻底停下（含惯性滑动）再自动翻页：
            // 原来只做一次 isScrollInProgress 瞬时判断，手指刚离屏、惯性未停时会与自动翻页抢方向。
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            // 等停稳这段时间里用户可能已经手动翻页，页码变了就不要替他翻。
            if (pager.settledPage != page) return@collectLatest
            heroScrollTo(pager, (page + 1) % picks.size)
        }
    }
    val metrics = LocalLayoutMetrics.current
    val scope = rememberCoroutineScope()
    // Tablet: keep the side stack companion (non-compact tiers).
    val withSide = metrics.tier != SizeTier.Compact && picks.size > 1
    // 圆角卡片式 Hero：与下方「继续观看 / 热播榜」等卡片统一（同样的页边距 + 圆角 + 投影）。
    // 原来是满宽、直角、顶到状态栏的纯黑容器，和周围圆角卡片断裂，视觉上很突兀。
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .shadow(18.dp, HeroShape, ambientColor = Color.Black.copy(0.30f), spotColor = Color.Black.copy(0.30f))
            .clip(HeroShape),
    ) {
        val fullW = maxWidth
        val heroHeight = (fullW * 0.56f).coerceIn(210.dp, 268.dp)
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f).height(heroHeight).clipToBounds()) {
                HeroBackdrop(picks, pager)
                HorizontalPager(pager, Modifier.fillMaxSize().testTag("home.hero.pager")) { i ->
                    picks.getOrNull(i)?.let { HeroPage(i, it, board, picks.size, pager, onOpen) }
                }
            }
            if (withSide) HeroSideStack(board, picks, pager, Modifier.width(fullW * 0.36f).height(heroHeight), onOpen) { i ->
                scope.launch { heroScrollTo(pager, i) }
            }
        }
    }
}

/**
 * 自动轮播的翻页动画。原来用 DS.panel()（面板弹出用的短缓动），配合 3 秒节奏显得很急；
 * 这里换成 620ms 的强缓出，起步快、收尾长，观感更接近"滑过去停稳"而不是"弹一下"。
 */
private suspend fun heroScrollTo(pager: PagerState, page: Int) = pager.animateScrollToPage(
    page,
    animationSpec = tween(620, easing = Motion.Emphasized),
)

/** 深蓝黑地色已弃用：容器改纯黑 + clipToBounds，图片铺满到边。 */


/**
 * 轮播底：封面模糊作为环境色，但**不再压 0.62 的黑**——
 * 原来那层重遮罩让整块发灰发闷。现在只在底部保留一条渐隐，用来托住标题。
 */
@Composable
private fun HeroBackdrop(picks: List<HGSeries>, pager: PagerState) {
    val cover by remember(picks, pager) { derivedStateOf { picks.getOrNull(pager.currentPage)?.cover } }
    Crossfade(cover, animationSpec = Motion.fade(Motion.LONG), label = "heroBg") { url ->
        BlurredCover(url, Modifier.fillMaxSize().scale(1.35f), 1f)
    }
    // 轻压暗（0.62 → 0.16）：既保留通透感，又不至于让浅色海报把标题吃掉；
    // 真正保护标题的是下方那段更长的底部渐变。
    Box(Modifier.fillMaxSize().background(Color.Black.copy(0.16f)))
}

/** Sharp subject page: face-biased crop (center 22%), bottom+left scrim, title bottom-left, dots bottom-right. */
@Composable
private fun HeroPage(i: Int, s: HGSeries, board: String, count: Int, pager: PagerState, onOpen: (String) -> Unit) {
    // 原来系数 1.6：滑到半程 alpha 就归零，肉眼是「闪一下再出现」，这是突兀感的主因。
    // 改为轻微淡出且保底 0.45，翻页过程始终有画面。
    Box(Modifier.fillMaxSize().testTag("home.hero.page.$i").graphicsLayer {
        val off = kotlin.math.abs(pager.getOffsetDistanceInPages(i)).coerceIn(0f, 1f)
        alpha = 1f - off * 0.55f
    }
        .pressClick(0.98f, label = "${heroKicker(board, i)}，${s.title}") {
            app.iduanju.data.Catalog.rememberPreview(s.seriesId, s.title, s.cover)
            onOpen(s.seriesId)
        }) {
        // 清晰主体层：人脸在上 1/3（object-position: center 22% 等价——垂直偏上裁切）。
        AsyncImage(s.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.28f))
        // 底部渐隐托字：过渡更长更柔，且最后 18% 加深到 0.82，
        // 保证浅色 / 高亮海报上的白色标题也满足 4.5:1 对比。
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0.22f to Color.Transparent,
                0.50f to Color.Black.copy(0.06f),
                0.72f to Color.Black.copy(0.38f),
                0.88f to Color.Black.copy(0.66f),
                1f to Color.Black.copy(0.84f),
            )))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Text(s.title, Modifier.testTag("home.hero.title.$i"), color = Color.White, style = HeroTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = heroMeta(s).firstOrNull().orEmpty()
            if (meta.isNotEmpty()) Text(meta, Modifier.padding(top = 5.dp).testTag("home.hero.meta.$i.0"),
                color = Color.White.copy(0.86f), style = HeroMeta, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // 指示器在右下角安全区，不压人物。
        // 指示器放在右下角、与标题基线对齐，不再和标题抢同一行。
        HeroDots(pager, count, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 22.dp))
    }
}

/**
 * 指示器：AVBox 风格——当前页是一根细长亮条，其余是小圆点，不再套深色胶囊底。
 * 用投影而不是底色来保证亮封面上也能看见。
 */
@Composable
private fun HeroDots(pager: PagerState, count: Int, modifier: Modifier = Modifier) {
    if (count <= 1) return
    val current = pager.currentPage
    Row(
        modifier
            .testTag("home.hero.dots")
            .semantics { contentDescription = "第 ${current + 1} 部，共 $count 部" },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { n ->
            val on = n == current
            val w by animateDpAsState(if (on) 20.dp else 6.dp, DS.select(), label = "dot")
            Box(
                Modifier
                    .size(w, 6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(if (on) 0.28f else 0.18f))
                    .padding(0.8.dp)
                    .clip(CircleShape)
                    .background(if (on) Color.White else Color.White.copy(0.55f)),
            )
        }
    }
}

/**
 * Tablet-only 「热播速览」 companion to the hero: the other picks of the same board as compact rows on the same
 * blurred-cover material, so the hero row is balanced edge to edge. Tapping a row focuses it in the hero; the
 * round arrow opens its detail page.
 */
@Composable
private fun HeroSideStack(board: String, picks: List<HGSeries>, pager: PagerState, modifier: Modifier, onOpen: (String) -> Unit, onFocus: (Int) -> Unit) {
    val others by remember(picks, pager) { derivedStateOf { picks.indices.filter { it != pager.currentPage }.take(3) } }
    Box(modifier
        .shadow(15.dp, HeroShape, ambientColor = Color.Black.copy(0.22f), spotColor = Color.Black.copy(0.22f))
        .clip(HeroShape).background(if (IdjThemeColors.dark) IdjThemeColors.elevated else Color(0xFF1B1D24))) {
        Crossfade(picks.getOrNull(others.firstOrNull() ?: 0)?.cover, animationSpec = Motion.fade(Motion.LONG), label = "heroSideBg") { url ->
            BlurredCover(url, Modifier.fillMaxSize().scale(1.6f), 0.7f)
        }
        Box(Modifier.fillMaxSize().background(HeroSideScrim))
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("热播速览", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                if (board.isNotEmpty()) Text(board, color = Color.White.copy(0.55f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) {
                others.forEach { i ->
                    val s = picks[i]
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .testTag("home.hero.side.$i").pressClick(0.98f, label = s.title) { onFocus(i) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp, 48.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(0.1f))) {
                            AsyncImage(s.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("${i + 1}", color = HeroGold, fontSize = 16.sp, fontWeight = FontWeight.Black,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val meta = homeShelfMeta(s)
                            if (meta.isNotEmpty()) Text(meta, color = Color.White.copy(0.62f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box(Modifier.size(44.dp).pressClick(label = "打开 ${s.title}") { onOpen(s.seriesId) }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(0.14f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HomeBadge(text: String, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = 17.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(0.62f)).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** ui-redesign 10/11 `.hs`: one board as section header + horizontal row of 112 dp cells; loads when it is about to show. */
@Composable
private fun BoardShelf(b: BoardSpec, first: Boolean, onOpen: (String) -> Unit) {
    val go = app.iduanju.ui.LocalNavigate.current
    val metrics = LocalLayoutMetrics.current
    LaunchedEffect(b.id, HomeCacheRevision.value) { BoardCache.load(b) }
    val items = BoardCache.items[b.id]
    val failed = items == null && BoardCache.failed.containsKey(b.id)
    val useTabletMatrix = first && metrics.tier != SizeTier.Compact
    val cols = metrics.posterCols
    // 第一个榜单一律跳过 hero 里已展示的剧；平板端首榜按列数整行截断为无框海报矩阵，消除第二行大面积空位。
    val list = remember(items, first, useTabletMatrix, cols, metrics.shelfItemCount) {
        val rem = items?.drop(if (first) HERO_PICKS else 0)
        if (rem == null) null
        else if (useTabletMatrix) {
            val fullRows = (rem.size / cols) * cols
            val count = if (fullRows > 0) minOf(fullRows, cols * 2) else cols
            rem.take(count)
        } else {
            rem.take(metrics.shelfItemCount)
        }
    }
    val cell = metrics.shelfCardWidth
    val gap = if (metrics.tier == SizeTier.Compact) 10.dp else 14.dp
    Column(Modifier.padding(top = 30.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader2(b.title, if (failed) "加载失败，下拉重试" else null, inset = metrics.pagePadding) { MoreLink { go(b.route) } }
        if (!failed) {
            if (useTabletMatrix) {
                val cols = metrics.posterCols
                val rows = (list ?: emptyList()).chunked(cols)
                Column(Modifier.padding(horizontal = metrics.pagePadding), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (list == null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            repeat(cols) { PosterSkeleton(Modifier.weight(1f)) }
                        }
                    } else {
                        rows.forEach { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                rowItems.forEach { s ->
                                    app.iduanju.ui.category.PosterCell(s, null, homeShelfMeta(s), onOpen, Modifier.weight(1f))
                                }
                                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            } else {
                LazyRow(contentPadding = PaddingValues(horizontal = metrics.pagePadding), horizontalArrangement = Arrangement.spacedBy(gap), userScrollEnabled = list != null) {
                    if (list == null) items(if (metrics.tier == SizeTier.Compact) 4 else 9, key = { "skeleton$it" }, contentType = { "skeleton" }) { PosterSkeleton(Modifier.width(cell)) }
                    else items(list, key = { it.seriesId }, contentType = { "poster" }) { s ->
                        app.iduanju.ui.category.PosterCell(s, null, homeShelfMeta(s), onOpen, Modifier.width(cell))
                    }
                }
            }
        }
    }
}

/** "悬疑 · 96 集". */
private fun homeShelfMeta(s: HGSeries): String {
    val parts = listOfNotNull(s.tags.firstOrNull(), if (s.episodeCount > 0) "${s.episodeCount} 集" else null)
    return if (parts.isEmpty()) (if (s.playCount > 0) DS.count(s.playCount) + "热度" else HomeFmt.meta(s)) else parts.joinToString(" · ")
}

private object HomeSharedCardGate {
    var activeKey by mutableStateOf<String?>(null)
}

/** iOS HomePosterCard: 3:4 poster r10 + 0.6 border, 13 semibold 2 lines, 11 meta. */
@Composable
fun HomePosterCard(s: HGSeries, onOpen: (String) -> Unit) {
    val c = IdjThemeColors
    val slotHash = androidx.compose.runtime.currentCompositeKeyHash
    val cardKey = remember(slotHash, s.seriesId) { "$slotHash:${s.seriesId}" }
    val shareActive by remember(cardKey) { derivedStateOf { HomeSharedCardGate.activeKey == cardKey } }
    Column(Modifier.pressClick(0.97f, label = s.title) {
        HomeSharedCardGate.activeKey = cardKey
        app.iduanju.data.Catalog.rememberPreview(s.seriesId, s.title, s.cover)
        onOpen(s.seriesId)
    }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .then(if (shareActive) Modifier.continuitySharedElement("poster-${s.seriesId}") else Modifier)
                .clip(RoundedCornerShape(10.dp))
                .background(c.glass)
                .border(0.6.dp, c.text.copy(0.12f), RoundedCornerShape(10.dp)),
        ) {
            AsyncImage(s.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            HomeFmt.progress(s)?.let { HomeBadge(it, Modifier.align(Alignment.BottomEnd).padding(5.dp)) }
        }
        Text(
            s.title,
            color = c.text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 7.dp).then(if (shareActive) Modifier.continuitySharedElement("title-${s.seriesId}") else Modifier),
        )
        val meta = HomeFmt.meta(s)
        if (meta.isNotEmpty()) Text(meta, color = c.secondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun PosterCard(s: HGSeries, onOpen: (String) -> Unit) = HomePosterCard(s, onOpen)

/** ui-redesign 10 `.cw`: 296 dp cards on phones; equal-width 4-col (Expanded) / 2-col (Medium) cinema grid on tablets. */
@Composable
internal fun ContinueRow(list: List<WatchProgress>, onOpen: (String) -> Unit, onPlay: ((WatchProgress) -> Unit)? = null) {
    val go = app.iduanju.ui.LocalNavigate.current
    val metrics = LocalLayoutMetrics.current
    val play: (WatchProgress) -> Unit = onPlay ?: { p -> go(Routes.resume(p)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader2("继续观看", inset = metrics.pagePadding) { MoreLink { go("library/history") } }
        if (metrics.continueGridCols > 0) {
            val cols = metrics.continueGridCols
            val visible = list.take(cols)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = metrics.pagePadding),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                visible.forEach { p ->
                    TabletContinueCard(p, onOpen, play, Modifier.weight(1f))
                }
                repeat(cols - visible.size) { Spacer(Modifier.weight(1f)) }
            }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list.take(10), key = { it.seriesId }, contentType = { "watching" }) { p ->
                    ContinueCard(p, onOpen, play, Modifier.animateItem().width(metrics.continueCardWidth))
                }
            }
        }
    }
}

@Composable
private fun TabletContinueCard(p: WatchProgress, onOpen: (String) -> Unit, onPlay: (WatchProgress) -> Unit, modifier: Modifier) {
    val c = IdjThemeColors
    var menu by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                // 封面缺失时的兜底底：其上是白色播放图标与深色 scrim，所以必须保持深底，
                // 不能让浅色主题的 elevated/surface（浅灰）透出来变成白字白底。
                .background(Brush.linearGradient(listOf(Color(0xFF2A2D36), Color(0xFF15171C))))
                .pressLongClick(0.98f, label = p.title, longLabel = "删除观看记录", onLongClick = { menu = true }) { onOpen(p.seriesId) },
        ) {
            if (p.cover.isNotBlank()) {
                AsyncImage(p.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            } else {
                Icon(Icons.Filled.PlayArrow, null, Modifier.align(Alignment.Center).size(30.dp), tint = Color.White.copy(0.22f))
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(0.04f),
                        0.54f to Color.Black.copy(0.20f),
                        1f to Color.Black.copy(0.68f),
                    ),
                ),
            )
            Box(
                Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 11.dp).size(36.dp)
                    .glassSurface(CircleShape, dark = true, shadowRadius = 6.dp, fallbackAlpha = 0.65f, activeOverlay = Color.White.copy(0.10f))
                    .pressClick(label = "继续播放 ${p.title}") { onPlay(p) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp).offset(x = 1.dp), tint = Color.White)
            }
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(0.22f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(p.fraction.coerceIn(0.04f, 1f)).background(c.accent))
            }
            GlassMenu(menu, { menu = false }) {
                GlassMenuItem("删除观看记录", icon = Icons.Outlined.Delete, destructive = true) { menu = false; IdjApp.instance.library.removeProgress(p.seriesId) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(remember(p.resumeLabel) { DS.spaced(p.resumeLabel) }, color = c.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ContinueCard(p: WatchProgress, onOpen: (String) -> Unit, onPlay: (WatchProgress) -> Unit, modifier: Modifier) {
    val c = IdjThemeColors
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().pressLongClick(0.98f, label = p.title, longLabel = "删除观看记录", onLongClick = { menu = true }) { onOpen(p.seriesId) }
            .clearGlassSurface(RoundedCornerShape(18.dp), liveLiquid = false, shadowElevation = 10.dp)
            .padding(start = 10.dp, end = 9.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(52.dp, 69.dp).clip(RoundedCornerShape(8.dp)).background(c.glass)) {
                AsyncImage(p.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f)) {
                Text(p.title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(remember(p.resumeLabel) { DS.spaced(p.resumeLabel) }, color = c.secondary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                DSProgressBar(p.fraction, Modifier.padding(top = 9.dp))
            }
            Box(Modifier.size(44.dp).pressClick(label = "继续播放 ${p.title}") { onPlay(p) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(c.text), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp).offset(x = 1.dp), tint = c.bg)
                }
            }
        }
        GlassMenu(menu, { menu = false }) {
            GlassMenuItem("删除观看记录", icon = Icons.Outlined.Delete, destructive = true) { menu = false; IdjApp.instance.library.removeProgress(p.seriesId) }
        }
    }
}
