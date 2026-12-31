package app.iduanju.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.theme.IdjThemeColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 开屏动画（方案 A「玻璃键点亮」），只在冷启动播放一次，可点击跳过。
 *
 * 时间线：
 * - 0–380ms  玻璃播放键从透明折光出现
 * - 170–690ms 一道青蓝流光从右上斜扫，穿过键身在玻璃边缘折射
 * - 430–890ms `Liguang` 字标字距收拢并淡入
 * - 890–1110ms 整屏轻微推近 + 淡出，露出首页
 *
 * 绘制用纯 Compose [Canvas]，不依赖 AGSL / RenderNode，因此不会触发
 * [GlassRenderSafety] 的熔断，也不会有 native 崩溃风险；任何异常都会立即放行。
 */
object SplashGate {
    /** 本进程是否已经播放过开屏：从后台回来的设重建不再播放。 */
    var shownThisProcess = false
        private set

    fun shouldPlay(): Boolean = !shownThisProcess

    fun markShown() {
        shownThisProcess = true
    }
}

private const val T_GLASS_IN = 380
private const val T_BEAM = 520
private const val T_LOGO = 460
private const val T_OUT = 220
private const val T_BEAM_START = 170
private const val T_LOGO_START = 430
private const val T_OUT_START = 890
private const val T_HARD_STOP = 1500

/** 流光配色：冰青 → 薄荷 → 淡紫。 */
private val BeamColors = listOf(Color(0xFF7CF7FF), Color(0xFF58F5C8), Color(0xFF8FB4FF))

@Composable
fun GlassSplash(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    val latestFinish by rememberUpdatedState(onFinish)
    val reduceMotion = LocalReduceMotion.current
    val colors = IdjThemeColors
    // 原子标记：两个 LaunchedEffect（时间线 + 硬上限）与点击跳过可能同帧竞争，
    // 普通 mutableStateOf 的读-改-写不是原子的，会用 AtomicBoolean 保证 onFinish 只回调一次。
    val finished = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    val finishOnce = remember {
        {
            if (finished.compareAndSet(false, true)) latestFinish()
        }
    }

    // 各段进度（0..1）
    var glassT by remember { mutableStateOf(0f) }
    var beamT by remember { mutableStateOf(0f) }
    var logoT by remember { mutableStateOf(0f) }
    var outT by remember { mutableStateOf(0f) }
    // 用 animateFloatAsState 驱动：分段延时可跳过，进度只增不减
    val glass by animateFloatAsState(glassT, tween(T_GLASS_IN, easing = CubicBezierEasing(0.2f, 0.7f, 0.2f, 1f)))
    val beam by animateFloatAsState(beamT, tween(T_BEAM, easing = CubicBezierEasing(0.4f, 0f, 0.3f, 1f)))
    val logo by animateFloatAsState(logoT, tween(T_LOGO, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)))
    val out by animateFloatAsState(outT, tween(T_OUT, easing = CubicBezierEasing(0.4f, 0f, 0.9f, 0.35f)))

    LaunchedEffect(Unit) {
        runCatching {
            if (reduceMotion) {
                glassT = 1f
                delay(240)
                finishOnce()
                return@runCatching
            }
            glassT = 1f
            launch { delay(T_BEAM_START.toLong()); beamT = 1f }
            launch { delay(T_LOGO_START.toLong()); logoT = 1f }
            delay(T_OUT_START.toLong())
            outT = 1f
            delay(T_OUT.toLong())
        }
        finishOnce()
    }

    LaunchedEffect(Unit) {
        delay(T_HARD_STOP.toLong())
        finishOnce()
    }

    val push = 1f + out * 0.035f
    val fade = 1f - out

    Box(
        modifier
            .fillMaxSize()
            .background(colors.bg)
            .clearAndSetSemantics { }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { finishOnce() },
            ),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val sideDp = (maxWidth * 0.30f).coerceAtMost(maxHeight * 0.22f)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(
                    Modifier
                        .size(sideDp)
                        .graphicsLayer {
                            scaleX = push
                            scaleY = push
                            alpha = fade * (0.2f + 0.8f * glass)
                        },
                ) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawBeamBehind(this, size, beam, 1f)
                    drawGlassKey(c, size.width, glass, beam)
                }
                Spacer(Modifier.height(26.dp))
                Wordmark(
                    progress = logo,
                    fade = fade,
                    push = push,
                )
            }
        }
    }
}

@Composable
private fun Wordmark(progress: Float, fade: Float, push: Float) {
    val c = IdjThemeColors
    val t = progress.coerceIn(0f, 1f)
    Text(
        text = "Liguang",
        color = c.text.copy(alpha = fade * t),
        fontSize = 21.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (2f + 14f * (1f - t)).sp,
        modifier = Modifier.graphicsLayer {
            scaleX = push
            scaleY = push
        },
    )
}

/** 全屏扫过的光带（画在按键背后，穿过键身时由 [drawGlassKey] 再折射一次）。 */
private fun drawBeamBehind(scope: DrawScope, size: Size, phase: Float, strength: Float) {
    if (phase <= 0f || phase >= 1f) return
    val path = beamPath(size, phase)
    // 扫过时从两边进出的淡入淡出
    val env = (phase / 0.18f).coerceIn(0f, 1f) * ((1f - phase) / 0.18f).coerceIn(0f, 1f)
    val a = env * strength
    for ((i, col) in BeamColors.withIndex()) {
        val off = i * size.height * 0.035f
        val p = if (off == 0f) path else translatePath(path, off)
        scope.drawPath(
            p,
            color = col.copy(alpha = 0.08f * a),
            style = Stroke(width = size.height * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        scope.drawPath(
            p,
            color = col.copy(alpha = 0.55f * a),
            style = Stroke(width = size.height * 0.013f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

private fun translatePath(src: Path, dy: Float): Path {
    val out = Path()
    out.addPath(src, Offset(0f, dy))
    return out
}

/** 随时间推进的 S 形光带路径。 */
private fun beamPath(size: Size, phase: Float): Path {
    val w = size.width
    val h = size.height
    val baseY = h * (1.15f - phase * 1.9f)
    val amp = h * 0.085f
    return Path().apply {
        moveTo(-w * 0.1f, baseY - amp)
        cubicTo(
            w * 0.30f, baseY + amp * 1.7f,
            w * 0.66f, baseY - amp * 1.8f,
            w * 1.1f, baseY + amp * 0.5f,
        )
    }
}

private fun body0(c: Offset, side: Float): Path {
    val rect = Rect(c.x - side / 2f, c.y - side / 2f, c.x + side / 2f, c.y + side / 2f)
    val rad = side * 0.24f
    return Path().apply { addRoundRect(RoundRect(rect, CornerRadius(rad, rad))) }
}

/** 圆角玻璃播放键：光晕 → 玻璃体 → 播放三角 → 扫光折射 → 边缘亮边。 */
private fun DrawScope.drawGlassKey(c: Offset, side: Float, appear: Float, beam: Float) {
    if (appear <= 0.01f) return
    val teal = BeamColors[1]
    val ice = Color(0xFFCFF9FF)
    val deep = Color(0xFF0E5CA0)
    val a = appear.coerceIn(0f, 1f)

    // 背景光晕
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(teal.copy(alpha = 0.30f * a), Color.Transparent),
            center = c,
            radius = side * 0.95f,
        ),
        radius = side * 0.95f,
        center = c,
    )
    // 玻璃厚度：底部内阴影，让按键在深色底上有体积
    drawPath(
        body0(c, side),
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f * a)),
        ),
    )

    val rect = Rect(c.x - side / 2f, c.y - side / 2f, c.x + side / 2f, c.y + side / 2f)
    val rad = side * 0.24f
    val body = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(rad, rad))) }

    drawPath(
        body,
        brush = Brush.linearGradient(
            colors = listOf(
                ice.copy(alpha = 0.34f * a),
                Color.White.copy(alpha = 0.20f * a),
                deep.copy(alpha = 0.34f * a),
                Color(0xFF0A3A66).copy(alpha = 0.30f * a),
            ),
            start = Offset(rect.left, rect.top),
            end = Offset(rect.right, rect.bottom),
        ),
    )

    // 播放三角（圆角）
    val frosted = GlassStylePref.style == GlassStyle.FROSTED
    val tri = Path().apply {
        val l = c.x - side * 0.17f
        val tp = c.y - side * 0.21f
        val bp = c.y + side * 0.21f
        val tip = c.x + side * 0.25f
        val k = side * 0.06f
        moveTo(l, tp + k)
        quadraticTo(l, tp, l + k, tp)
        lineTo(tip - k * 1.5f, c.y - k * 0.8f)
        quadraticTo(tip, c.y, tip - k * 1.5f, c.y + k * 0.8f)
        lineTo(l + k, bp)
        quadraticTo(l, bp, l, bp - k)
        close()
    }
    if (frosted) {
        // 毛砂：按键内部是柔和的云雾，不出现镜面三角
        drawPath(
            body,
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f * a), Color.Transparent, Color.Black.copy(alpha = 0.12f * a)),
            ),
        )
        drawPath(tri, color = Color.White.copy(alpha = 0.72f * a))
        drawPath(body, color = Color.White.copy(alpha = 0.28f * a), style = Stroke(width = side * 0.010f))
        return
    }
    drawPath(tri, color = Color.White.copy(alpha = 0.94f * a))
    drawPath(
        tri,
        brush = Brush.linearGradient(
            colors = listOf(ice.copy(alpha = 0.5f * a), Color.Transparent),
            start = Offset(c.x - side * 0.2f, c.y - side * 0.2f),
            end = Offset(c.x + side * 0.2f, c.y + side * 0.2f),
        ),
    )

    // 键身上的流光折射
    if (beam > 0f && beam < 1f) {
        clipPath(body) {
            val p = beamPath(size, beam)
            val env = ((beam - 0.05f) / 0.15f).coerceIn(0f, 1f) * ((1f - beam) / 0.15f).coerceIn(0f, 1f)
            drawPath(p, color = Color.White.copy(alpha = 0.16f * env), style = Stroke(width = side * 0.26f, cap = StrokeCap.Round))
            drawPath(p, color = Color.White.copy(alpha = 0.75f * env), style = Stroke(width = side * 0.055f, cap = StrokeCap.Round))
        }
    }

    // 边缘亮边
    drawPath(body, color = Color.White.copy(alpha = 0.5f * a), style = Stroke(width = side * 0.012f))
    drawPath(
        body,
        brush = Brush.linearGradient(
            colors = listOf(Color.White.copy(alpha = 0.85f * a), Color.Transparent),
            start = Offset(rect.left, rect.top),
            end = Offset(rect.left + side * 0.62f, rect.top + side * 0.62f),
        ),
        style = Stroke(width = side * 0.022f),
    )
}
