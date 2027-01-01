package app.iduanju.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.ui.components.Motion
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.components.ErrorState
import app.iduanju.ui.components.SkeletonBlock
import app.iduanju.ui.components.LocalLayoutMetrics
import app.iduanju.ui.components.GLASS_CONTROL_RADIUS
import app.iduanju.ui.components.glassBackdropSource
import app.iduanju.ui.components.rememberGlassBackdrop
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** 当前首页共享的「动画中的轮播底色」；在 drawBehind 里读取只触发重绘，不触发整页重组。 */
internal class HeroGroundHolder(initial: Color) {
    var color by mutableStateOf(initial)
        internal set
}

internal val LocalHeroGroundHolder = compositionLocalOf { HeroGroundHolder(Color.Black) }
internal val LocalHomeHeroColorSink = compositionLocalOf<((String, Color?) -> Unit)?> { null }
internal val LocalHomePageKey = compositionLocalOf { "" }

/** 小容量内存 LRU：按图片 URL 缓存计算好的底色，不落库、不反复解码。 */
private object HeroGroundCache {
    private val map = object : LinkedHashMap<String, Color>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color>) = size > 48
    }
    @Synchronized fun get(key: String): Color? = map[key]
    @Synchronized fun put(key: String, color: Color) { map[key] = color }
}

private suspend fun extractHeroGround(url: String, dark: Boolean): Color? = withContext(Dispatchers.IO) {
    val ctx = app.iduanju.IdjApp.instance.applicationContext
    try {
        val res = ctx.imageLoader.execute(
            ImageRequest.Builder(ctx).data(url).size(48, 48).build()
        ) as? SuccessResult ?: return@withContext null
        val w = 48; val h = 48
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val d = res.drawable
        val old = android.graphics.Rect(d.bounds)
        try {
            d.setBounds(0, 0, w, h)
            d.draw(canvas)
        } finally {
            d.bounds = old
            bmp.prepareToDraw()
        }
        val pixels = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
        bmp.recycle()
        // 下半偏底部的色带更接近渐隐结束处的颜色；忽略透明像素。
        var r = 0.0; var g = 0.0; var b = 0.0; var n = 0
        for (y in (h * 0.62).toInt() until h) {
            for (x in 0 until w) {
                val p = pixels[y * w + x]
                val a = android.graphics.Color.alpha(p)
                if (a < 30) continue
                val wt = a / 255.0
                r += android.graphics.Color.red(p) * wt
                g += android.graphics.Color.green(p) * wt
                b += android.graphics.Color.blue(p) * wt
                n++
            }
        }
        if (n == 0) return@withContext null
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(
            android.graphics.Color.rgb((r / n).toInt().coerceIn(0, 255), (g / n).toInt().coerceIn(0, 255), (b / n).toInt().coerceIn(0, 255)),
            hsv,
        )
        // 限幅饱和度与明度：既不吸成脏灰/荧光色，又保证白字可读、页面有明确的色调。
        if (dark) {
            hsv[1] = if (hsv[1] < 0.10f) 0.08f else hsv[1].coerceIn(0.22f, 0.46f)
            hsv[2] = hsv[2].coerceIn(0.24f, 0.35f)
        } else {
            hsv[1] = hsv[1].coerceIn(0.08f, 0.22f)
            hsv[2] = hsv[2].coerceIn(0.84f, 0.92f)
        }
        Color(android.graphics.Color.HSVToColor(hsv))
    } catch (_: Throwable) {
        null
    }
}

/**
 * 满屏背景轮播：图片顶到状态栏与顶栏下方，榜单芯片作为悬浮玻璃胶囊叠在图上；
 * 底部多段渐隐到页面同色底色（同一动画色值，因此不会产生交界线）。
 */
@Composable
internal fun ImmersiveFeedHero(
    board: BoardSpec?,
    pageKey: String = LocalHomePageKey.current,
    onOpen: (String) -> Unit,
    tabs: @Composable () -> Unit = {},
) {
    val c = IdjThemeColors
    val dark = c.dark
    val metrics = app.iduanju.ui.components.LocalLayoutMetrics.current
    val topInset = app.iduanju.ui.components.LocalHomeHeaderInset.current
    val groundHolder = LocalHeroGroundHolder.current
    val sink = LocalHomeHeroColorSink.current

    val items = board?.let { BoardCache.items[it.id] }
    val picks = remember(items, DailyHero.dateKey) { items?.let { DailyHero.pick(it) }.orEmpty() }
    val failed = board?.let { BoardCache.failed[it.id] }
    val hasHero = picks.isNotEmpty()

    if (!hasHero) {
        LaunchedEffect(pageKey) { sink?.invoke(pageKey, null) }
        val isLoading = items == null && failed == null
        if (isLoading) {
            // 加载态和正式轮播使用完全相同的外框高度，避免数据回来时货架整排往下跳。
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val totalHeight = (maxWidth * 1.22f).coerceAtLeast(topInset + 58.dp + 230.dp)
                Box(Modifier.fillMaxWidth().height(totalHeight)) {
                    SkeletonBlock(
                        Modifier.fillMaxSize()
                            .padding(top = topInset + 54.dp, start = 18.dp, end = 18.dp, bottom = 8.dp),
                        GLASS_CONTROL_RADIUS,
                    )
                    Box(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(top = topInset + 4.dp, start = 14.dp, end = 14.dp)) {
                        tabs()
                    }
                }
            }
        } else {
            // 无轮播兜底：维持原来的顶部布局，不影响非轮播源。
            Column(Modifier.fillMaxWidth().padding(top = topInset)) {
                Box(Modifier.padding(horizontal = 14.dp)) { tabs() }
                FeedHeroFallback(board, onOpen)
            }
        }
        return
    }

    val pager = rememberPagerState { picks.size }
    LaunchedEffect(pager, picks.size) {
        if (picks.size > 1) {
            snapshotFlow { pager.settledPage }.collectLatest { page ->
                delay(3500)
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                if (pager.settledPage != page) return@collectLatest
                pager.animateScrollToPage(
                    (page + 1) % picks.size,
                    animationSpec = tween(650, easing = Motion.Emphasized),
                )
            }
        }
    }

    val currentIndex = pager.currentPage.coerceIn(0, picks.lastIndex)
    val currentUrl = picks.getOrNull(currentIndex)?.cover.orEmpty()
    LaunchedEffect(currentUrl, dark, pageKey) {
        if (currentUrl.isBlank()) {
            sink?.invoke(pageKey, null)
            return@LaunchedEffect
        }
        val cacheKey = (if (dark) "d:" else "l:") + currentUrl
        HeroGroundCache.get(cacheKey)?.let { sink?.invoke(pageKey, it); return@LaunchedEffect }
        val extracted = extractHeroGround(currentUrl, dark)
        // LaunchedEffect 随 url 切换取消；再加协程活跃检查防旧图晚到覆盖新图。
        if (coroutineContext.isActive && extracted != null) {
            HeroGroundCache.put(cacheKey, extracted)
            sink?.invoke(pageKey, extracted)
        }
    }

    // 只录制「轮播图片 + 渐隐」这一层：悬浮芯片在外侧采样它，既能真实折射又不会采到自己。
    val heroChipBackdrop = rememberGlassBackdrop(c.bg)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 参考图的竖版主视觉：容器更高，竖版海报（3:4 / 9:16）上下被裁得更少；
        // 底部内容区保持同一高度，轮播切换/加载完成都不跳动。
        val totalHeight = (maxWidth * 1.22f).coerceAtLeast(topInset + 58.dp + 230.dp)
        Box(Modifier.fillMaxWidth().height(totalHeight)) {
            Box(
                Modifier.fillMaxSize().glassBackdropSource(heroChipBackdrop, c.bg),
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize().testTag("home.hero.pager")) { i ->
                    val s = picks[i]
                    AsyncImage(
                        s.cover,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .pressClick(0.98f, label = s.title) {
                                app.iduanju.data.Catalog.rememberPreview(s.seriesId, s.title, s.cover)
                                onOpen(s.seriesId)
                            },
                        contentScale = ContentScale.Crop,
                        // 焦点下移到中下（约 60% 处）：把海报自带的顶部剧名裁进顶栏/暗部，
                        // 让人物脸落在顶栏与芯片下方的可见区。
                        alignment = BiasAlignment(0f, 0.20f),
                    )
                }
                // 上缘轻压暗托住状态栏/顶栏，下缘多段渐隐到页面共享的动画底色（取色前后都无硬边）。
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val h = size.height
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.28f),
                                    0.20f to Color.Black.copy(alpha = 0.04f),
                                    0.34f to Color.Transparent,
                                    startY = 0f,
                                    endY = h,
                                ),
                            )
                            drawRect(
                                Brush.verticalGradient(
                                    0.50f to Color.Transparent,
                                    0.65f to groundHolder.color.copy(alpha = 0.20f),
                                    0.79f to groundHolder.color.copy(alpha = 0.74f),
                                    0.90f to groundHolder.color,
                                    1f to groundHolder.color,
                                    startY = 0f,
                                    endY = h,
                                ),
                            )
                        }
                        .clipToBounds(),
                )
            }

            // 顶部榜单芯片：悬浮在顶栏胶囊正下方，与顶栏共用同一套液态玻璃材质。
            CompositionLocalProvider(
                app.iduanju.ui.components.LocalHeroChipBackdrop provides heroChipBackdrop,
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(top = topInset + 6.dp, start = 14.dp, end = 14.dp),
                ) { tabs() }
            }

            // 标题与指示点居中放在已经压暗的渐隐区。
            // 标题与指示点「进图」：放在图片底部渐隐区里（而不是图片下方的纯色带上）。
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 58.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedContent(
                    targetState = currentIndex,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                    label = "immersiveHeroTitle",
                ) { idx ->
                    val s = picks.getOrNull(idx)
                    Text(
                        s?.title.orEmpty(),
                        color = if (dark) Color.White else Color(0xFF171A22),
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home.hero.title.$idx").padding(horizontal = 24.dp),
                    )
                }
                if (picks.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.semantics { contentDescription = "第 ${currentIndex + 1} 部，共 ${picks.size} 部" },
                    ) {
                        repeat(picks.size) { n ->
                            val on = n == currentIndex
                            Box(
                                Modifier
                                    .size(if (on) 20.dp else 6.dp, 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (on) (if (dark) Color.White else Color(0xFF171A22))
                                        else (if (dark) Color.White.copy(alpha = 0.45f) else Color(0xFF171A22).copy(alpha = 0.35f)),
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 非轮播页 / 加载失败 / 加载中的回退。 */
@Composable
private fun FeedHeroFallback(board: BoardSpec?, onOpen: (String) -> Unit) {
    val picks = board?.let { BoardCache.items[it.id] }
    val failed = board?.let { BoardCache.failed[it.id] }
    when {
        failed != null && picks.isNullOrEmpty() -> ErrorState("加载失败", note = failed) { BoardCache.load(board!!, force = true) }
        else -> SkeletonBlock(
            Modifier.fillMaxWidth().padding(horizontal = LocalLayoutMetrics.current.pagePadding)
                .aspectRatio(1f / 0.56f),
            GLASS_CONTROL_RADIUS,
        )
    }
}
