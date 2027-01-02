package app.iduanju.ui.home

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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.ui.components.ErrorState
import app.iduanju.ui.components.GLASS_CONTROL_RADIUS
import app.iduanju.ui.components.LocalHomeHeaderInset
import app.iduanju.ui.components.LocalLayoutMetrics
import app.iduanju.ui.components.Motion
import app.iduanju.ui.components.SkeletonBlock
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * 满屏背景轮播：图片顶到状态栏与顶栏下方，下方内容直接接 OLED 纯黑（不做动态取色）。
 * 分类芯片由页面固定在顶栏下方渲染，不放在轮播里随滚动移动。
 */
@Composable
internal fun ImmersiveFeedHero(
    board: BoardSpec?,
    onOpen: (String) -> Unit,
) {
    val c = IdjThemeColors
    val dark = c.dark
    // 深色页面固定 OLED 纯黑；浅色页面回到主题底色，底部渐变落点与页面背景完全一致。
    val pageGround = if (dark) Color.Black else c.bg
    val topInset = LocalHomeHeaderInset.current

    val items = board?.let { BoardCache.items[it.id] }
    val picks = remember(items, DailyHero.dateKey) { items?.let { DailyHero.pick(it) }.orEmpty() }
    val failed = board?.let { BoardCache.failed[it.id] }

    if (picks.isEmpty()) {
        val isLoading = items == null && failed == null
        if (isLoading) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val totalHeight = (maxWidth * 1.04f).coerceAtLeast(topInset + 170.dp)
                Box(Modifier.fillMaxWidth().height(totalHeight)) {
                    SkeletonBlock(
                        Modifier.fillMaxSize()
                            .padding(top = topInset + 50.dp, start = 18.dp, end = 18.dp, bottom = 8.dp),
                        GLASS_CONTROL_RADIUS,
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = topInset)) {
                ErrorState("加载失败", note = failed) { board?.let { b -> BoardCache.load(b, force = true) } }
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val totalHeight = (maxWidth * 1.04f).coerceAtLeast(topInset + 170.dp)
        Box(Modifier.fillMaxWidth().height(totalHeight)) {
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
                    // 从图片顶部开始裁切（TopCenter）：保留完整头顶与上半构图，不再把主体往上挤。
                    alignment = Alignment.TopCenter,
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val h = size.height
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.30f),
                                0.24f to Color.Black.copy(alpha = 0.05f),
                                0.36f to Color.Transparent,
                                startY = 0f,
                                endY = h,
                            ),
                        )
                        drawRect(
                            Brush.verticalGradient(
                                0.46f to Color.Transparent,
                                0.62f to pageGround.copy(alpha = 0.22f),
                                0.75f to pageGround.copy(alpha = 0.74f),
                                0.88f to pageGround,
                                1f to pageGround,
                                startY = 0f,
                                endY = h,
                            ),
                        )
                    }
                    .clipToBounds(),
            )

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 22.dp),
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
