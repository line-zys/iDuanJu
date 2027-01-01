package app.iduanju.ui.category

import app.iduanju.ui.components.rememberGlassBackdrop
import app.iduanju.ui.components.glassBackdropSource
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.ui.components.CoverGlassNavBar
import app.iduanju.ui.components.CoverHeaderBackdrop
import app.iduanju.ui.components.ErrorState
import app.iduanju.ui.components.GlassSpinner
import app.iduanju.ui.components.GlassTextButton
import app.iduanju.ui.components.LocalLayoutMetrics
import app.iduanju.ui.components.LocalReduceMotion
import app.iduanju.ui.components.Motion
import app.iduanju.ui.components.PosterSkeleton
import app.iduanju.ui.components.continuitySharedElement
import app.iduanju.ui.home.BoardSpec
import app.iduanju.ui.theme.IdjThemeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Survives opening a drama from the board: list, paging cursor and scroll position stay when coming back. */
class BoardState : ViewModel() {
    val items = mutableStateListOf<HGSeries>()
    val page = mutableIntStateOf(1)
    val nextOffset = mutableIntStateOf(0)
    val sessionId = mutableStateOf<String?>(null)
    val hasMore = mutableStateOf(true)
    val loading = mutableStateOf(false)
    val err = mutableStateOf<String?>(null)
    val grid = LazyGridState()
}

/**
 * Full board behind a home section's 「全部」 (numbered grid, paged) with Mode a scroll-driven
 * large-title collapse into the top bar (transform-only, zero relayout) and Predictive Back.
 */
@Composable
fun BoardScreen(board: BoardSpec, onBack: () -> Unit, onOpenDetail: (String) -> Unit) {
    val c = IdjThemeColors
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val vm: BoardState = viewModel(key = board.id)
    val items = vm.items
    var page by vm.page
    var nextOffset by vm.nextOffset
    var sessionId by vm.sessionId
    var hasMore by vm.hasMore
    var loading by vm.loading
    var err by vm.err

    fun load() {
        if (loading) return
        loading = true; err = null
        vm.viewModelScope.launch {
            try {
                val p = withContext(Dispatchers.IO) { board.fetch(page = page, offset = nextOffset, sessionId = sessionId, seenIds = items.map { it.seriesId }) }
                val seen = items.mapTo(HashSet()) { it.seriesId }
                val fresh = p.items.filter { seen.add(it.seriesId) }
                items.addAll(fresh)
                page += 1
                nextOffset = p.nextOffset ?: (nextOffset + fresh.size)
                if (!p.sessionId.isNullOrEmpty()) sessionId = p.sessionId
                hasMore = p.hasMore && fresh.isNotEmpty()
            } catch (e: Exception) { err = (e as? app.iduanju.core.plugin.PluginException)?.friendly ?: (e.message ?: "加载失败") }
            loading = false
        }
    }
    LaunchedEffect(board.id) { if (items.isEmpty()) load() }
    val grid = vm.grid
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last -> if (hasMore && !loading && err == null && last >= items.size - 3) load() }
    }

    val predictiveBackProgress = remember { Animatable(0f) }
    PredictiveBackHandler { progressFlow ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            // Keep final gesture progress through pop exit so the board does not snap back before leaving.
            onBack()
        } catch (_: kotlinx.coroutines.CancellationException) {
            predictiveBackProgress.animateTo(0f, tween(Motion.SHORT, easing = Motion.ContinuityEase))
        }
    }

    val collapseRangePx = with(density) { 64.dp.toPx() }.coerceAtLeast(1f)
    val collapseProgress by remember(collapseRangePx) {
        derivedStateOf {
            if (grid.firstVisibleItemIndex > 0) 1f
            else (grid.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
        }
    }
    val pinned by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 8 } }

    val cols = LocalLayoutMetrics.current.posterCols
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    val backCorner = if (reduceMotion) 0.dp else (24.dp * predictiveBackProgress.value)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val backP = predictiveBackProgress.value
                if (!reduceMotion && backP > 0.001f) {
                    val s = 1f - 0.14f * backP
                    scaleX = s
                    scaleY = s
                    translationX = size.width * 0.06f * backP
                    shape = RoundedCornerShape(backCorner)
                    clip = true
                }
            }
            .background(c.bg),
    ) {
        // 榜单头部：用榜首封面做模糊背景，顶部圆形玻璃返回按钮 + 白色大标题（对标参考图）。
        val heroCover = items.firstOrNull()?.cover
        // 页面自己的 backdrop：只录制「封面背景 + 榜单网格」，不包含吸顶导航栏，
        // 否则标题胶囊会采样到自己（之前回退到根 backdrop 永远走 fallback）。
        val pageBackdrop = rememberGlassBackdrop(c.bg)
        Box(Modifier.fillMaxSize().glassBackdropSource(pageBackdrop, c.bg)) {
        CoverHeaderBackdrop(
            coverUrl = heroCover,
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(230.dp),
            alpha = (1f - collapseProgress * 0.9f).coerceIn(0f, 1f),
        )
        LazyVerticalGrid(
            GridCells.Fixed(cols),
            Modifier
                .fillMaxSize(),
            state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 68.dp, bottom = bottom + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            itemsIndexed(items, key = { _, s -> s.seriesId }, contentType = { _, _ -> "poster" }) { i, s ->
                Box(Modifier.animateItem().continuitySharedElement("poster-${s.seriesId}")) {
                    NumberedPosterCell(s, if (board.isRank) i + 1 else null, onOpenDetail)
                }
            }
            if (items.isEmpty()) {
                if (err != null) item("error", full, "state") { ErrorState("加载失败", note = err) { load() } }
                else items(cols * 4, key = { "skeleton$it" }, contentType = { "skeleton" }) { PosterSkeleton(Modifier.padding(bottom = 16.dp)) }
            } else item("footer", full, "footer") {
                Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    when {
                        loading -> GlassSpinner(size = 24.dp)
                        err != null -> GlassTextButton("$err · 点击重试", color = c.secondary, fontSize = 13.sp) { load() }
                        !hasMore -> Text("没有更多了", color = c.tertiary, fontSize = 12.sp)
                    }
                }
            }
        }
        }

        CoverGlassNavBar(
            title = board.title,
            onBack = onBack,
            backdrop = pageBackdrop,
            titleAlpha = 1f,
            pinned = pinned,
            titleColor = c.text,
            heroTitleColor = if (heroCover.isNullOrBlank()) c.text else Color.White,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}
