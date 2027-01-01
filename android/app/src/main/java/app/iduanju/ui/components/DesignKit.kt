package app.iduanju.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect

// Liguang redesign building blocks — Compose twin of iOS DesignKit.swift. Every size is the spec's pt value as dp.

object DS {
    /** Selection (tabs / segments / chips) and panel springs; same feel as the iOS springs. */
    fun <T> select() = spring<T>(dampingRatio = 0.86f, stiffness = 380f)
    fun <T> panel() = spring<T>(dampingRatio = 0.88f, stiffness = 230f)
    fun <T> press() = spring<T>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)

    /** "512.6 万", "1.2 亿". */
    fun count(n: Long): String = when {
        n >= 100_000_000 -> String.format("%.1f 亿", n / 100_000_000.0)
        n >= 10_000 -> String.format("%.1f 万", n / 10_000.0)
        else -> n.toString()
    }

    /** "更新至24集" → "更新至 24 集". */
    fun spaced(t: String): String {
        val out = StringBuilder(); var prev: Boolean? = null
        for (ch in t) {
            val d = ch.isDigit() || ch == '.'
            if (prev != null && prev != d && ch != ' ' && out.lastOrNull() != ' ') out.append(' ')
            out.append(ch); prev = if (ch == ' ') null else d
        }
        return out.toString()
    }
}

// ── 全局材质判定的唯一真相来源 ────────────────────────────────────────────────
// 之前散在 dsCard / overlaySurface / liquidGlass / DanmakuOverlay 里各写一套条件，
// 同一状态下会出现「卡片毛砂、弹窗液态」的错位。所有表面统一从这里取。

/** 当前实际生效的材质：无障碍优先，其次毛砂，最后液态。 */
enum class GlassMaterial { SOLID, FROSTED, LIQUID }

@Composable
fun currentGlassMaterial(): GlassMaterial = when {
    GlassStylePref.reduceTransparency -> GlassMaterial.SOLID
    GlassStylePref.style == GlassStyle.FROSTED || GlassStylePref.blurMode == GlassBlurMode.FROSTED -> GlassMaterial.FROSTED
    else -> GlassMaterial.LIQUID
}

/** 是否要关闭所有模糊/折射路径（材质为实色或毛砂时不跑 Haze / AGSL）。 */
@Composable
fun glassBlurAllowed(): Boolean =
    currentGlassMaterial() == GlassMaterial.LIQUID && GlassStylePref.blurMode == GlassBlurMode.ON &&
        !GlassRenderSafety.hardwareBlurDisabled

/** 「降低透明度」下的不透明实色：与 [blendOpaque] 同一口径，绝不保留半透明。 */
@Composable
fun solidSurfaceColor(dark: Boolean = IdjThemeColors.dark): Color =
    if (dark) Color(0xFF17181D) else Color(0xFFF7F8FA)

// MARK: surfaces

/** `.card`: duanjuzhijia-skin clean glass card — solid hairline rim, warm surface (was Yimeng dashed sketch rim). */
@Composable
fun Modifier.dsCard(radius: Dp = 20.dp): Modifier {
    val c = IdjThemeColors; val s = RoundedCornerShape(radius)
    // 无障碍「降低透明度」：不透明实色卡片，与液态/毛砂无关（之前只在毛砂分支里处理，液态下开关失效）。
    if (currentGlassMaterial() == GlassMaterial.SOLID) {
        return this.clip(s).background(solidSurfaceColor()).border(1.dp, c.cardBorder, s)
    }
    if (currentGlassMaterial() == GlassMaterial.FROSTED) {
        return this
            .then(if (!c.dark) Modifier.shadow(12.dp, s, ambientColor = c.shadowSoft, spotColor = Color.Black.copy(0.08f)) else Modifier)
            .frostedSurface(s)
    }
    return this
        .then(if (!c.dark) Modifier.shadow(12.dp, s, ambientColor = c.shadowSoft, spotColor = Color.Black.copy(0.08f)) else Modifier)
        .clip(s).background(c.card)
        .drawWithContent {
            drawContent()
            val sw = 1.2.dp.toPx()
            val cr = radius.toPx()
            drawRoundRect(
                color = c.cardBorder,
                topLeft = Offset(sw / 2f, sw / 2f),
                size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(cr, cr),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = sw,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
        }
}

// ── 全局玻璃质感：毛砂模式下所有「自绘实心/模糊表面」统一走这里 ─────────────────────────
// 液态玻璃：实时 AGSL 折射（glassSurface / liquidGlass）。
// 毛砂玻璃：柔和磨砂填充 + 云雾噪声 + 细内高光，没有折射也没有镜面边，低配机更省电。

/**
 * 毛砂填充色。
 *
 * 之前直接用 `surface` 铺 alpha：暗色下 surface(#16161C) 和 bg(#0B0B0F) 只差 7 个色阶，
 * OLED 下更是 #0A0A0A 贴着 #000000 —— 叠完 alpha 后和背景几乎同色，
 * 用户看到的「毛玻璃」就变成了一片透明。这里在 surface 上叠一层抬升色，
 * 保证任何配色下都有可辨认的层次。
 */
@Composable
fun frostedFill(alphaScale: Float = 1f): Color {
    val c = IdjThemeColors
    val a = (if (c.dark) 0.62f else 0.70f) * alphaScale * (1.05f - GlassStylePref.strength * 0.4f)
    // 暗色抬 7.5% 白、亮色压 4% 黑：只改明度不改色相，保持毛砂的「灰面」观感。
    val base = if (c.dark) lerp(c.surface, Color.White, 0.075f) else lerp(c.surface, Color.Black, 0.04f)
    return base.copy(alpha = a.coerceIn(0.34f, 0.96f))
}

/** 毛砂细边：亮面用暗线，暗面用亮线，避免出现镜面高光的「液态」感。 */
@Composable
fun frostedRim(alpha: Float = 1f): Color =
    if (IdjThemeColors.dark) Color.White.copy(alpha = 0.12f * alpha) else Color.Black.copy(alpha = 0.09f * alpha)

/**
 * 毛砂材质：填充 + 顶→底云雾渐变 + 1px 细边。接受任意 [Shape]（圆角矩形 / 胶囊 / 圆形）。
 * 非毛砂模式下返回「无效果」，调用方各自绘制原本的填充。
 */
@Composable
fun Modifier.frostedSurface(shape: Shape, alphaScale: Float = 1f, haze: HazeState? = null): Modifier {
    if (currentGlassMaterial() != GlassMaterial.FROSTED) return this
    val c = IdjThemeColors
    // 模糊源：显式传入优先，否则用当前页面提供的（见 LocalHazeState）。
    // 这样底栏、卡片、胶囊都不必各自记着传参，毛玻璃才会真正磨砂。
    val src = haze ?: LocalHazeState.current
    val blur = src != null && GlassRenderSafety.canUseHazeBlur
    val fill = frostedFill(alphaScale)
    val sheen = Brush.verticalGradient(
        0f to Color.White.copy(alpha = if (c.dark) 0.06f else 0.30f),
        0.42f to Color.Transparent,
        1f to Color.Black.copy(alpha = if (c.dark) 0.10f else 0.03f),
    )
    return this
        .clip(shape)
        // 顺序很重要：先铺底色 → 再上模糊 → 最后叠云雾高光。
        // 之前 log 顺序是 blur 之后又 .background()，等于把磨砂结果整条盖掉，
        // 用户切到「毛玻璃」只看到一层半透明色块，看起来像透明/失效。
        .background(fill)
        .then(
            if (blur) Modifier.hazeEffect(
                src!!,
                HazeStyle(
                    if (c.dark) Color(0xFF16161C) else Color(0xFFF4F5F7),
                    emptyList(),
                    18.dp,
                    // 毛砂的颗粒感：给一点点噪声，和液态玻璃的清透区分开。
                    noiseFactor = 0.06f,
                ),
            ) else Modifier
        )
        .background(sheen)
        .border(0.8.dp, frostedRim(), shape)
}

/** Draws a pill outline (duanjuzhijia-skin: solid hairline rim, was Yimeng dashed sketch rim). */
internal fun Modifier.dashedCapsuleBorder(color: Color, width: Dp = 1.dp, dash: Dp = 5.dp, gap: Dp = 3.5.dp): Modifier =
    this.drawWithContent {
        drawContent()
        val sw = width.toPx()
        val r = size.height / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
    }

/** Draws Yimeng's organic hand-drawn scribble ellipse around a badge, icon well, or tab item. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawScribbleEllipse(
    color: Color,
    strokeWidth: Float,
    seed: Int = 19,
    inset: Float = 0f,
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val rx = (size.width / 2f - inset).coerceAtLeast(1f)
    val ry = (size.height / 2f - inset).coerceAtLeast(1f)
    val path = androidx.compose.ui.graphics.Path()
    val steps = 36
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val a = (t * 2.0 * kotlin.math.PI * 1.08 - 0.35)
        val wob = (1.0 + 0.045 * kotlin.math.sin(a * 3.0 + seed)).toFloat()
        val x = cx + (kotlin.math.cos(a).toFloat() * wob) * rx
        val y = cy + (kotlin.math.sin(a).toFloat() * wob) * ry
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

@Composable
internal fun DoodleSparkle(color: Color, size: Dp = 11.dp, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val rx = this.size.width * 0.48f
        val ry = this.size.height * 0.48f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - ry)
            quadraticTo(cx + rx * 0.14f, cy - ry * 0.14f, cx + rx, cy)
            quadraticTo(cx + rx * 0.14f, cy + ry * 0.14f, cx, cy + ry)
            quadraticTo(cx - rx * 0.14f, cy + ry * 0.14f, cx - rx, cy)
            quadraticTo(cx - rx * 0.14f, cy - ry * 0.14f, cx, cy - ry)
            close()
        }
        drawPath(p, color = color)
    }
}

@Composable
fun DoodleCrayonWave(
    color: Color,
    waves: Int = 3,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.9.dp,
    durationMs: Int = 2600,
    active: Boolean = true,
) {
    // Defer state read into Canvas draw lambda (zero 60/120fps recomposition!) and reuse Path.
    val phaseState = if (active) {
        val transition = rememberInfiniteTransition(label = "crayonWave")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(animation = tween(durationMs, easing = LinearEasing)),
            label = "wavePhase",
        )
    } else null
    val path = remember { androidx.compose.ui.graphics.Path() }
    androidx.compose.foundation.Canvas(modifier) {
        val phase = phaseState?.value ?: 0f
        val count = (waves * 14).coerceAtLeast(24)
        path.reset()
        for (i in 0..count) {
            val t = i.toFloat() / count
            val x = t * size.width
            val y = size.height / 2f + kotlin.math.sin(t * kotlin.math.PI.toFloat() * 2f * waves - phase) * (size.height * 0.36f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val sw = strokeWidth.toPx()
        translate(0.7.dp.toPx(), 0.8.dp.toPx()) {
            drawPath(
                path,
                color = color.copy(alpha = color.alpha * 0.32f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = sw * 0.85f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        }
        drawPath(
            path,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}

/** Unified Yimeng hand-drawn double-pass crayon tab glyphs (1:1 with iOS `YMTabGlyph`). */
enum class YMTabGlyph {
    HOME, DISCOVER, MUSIC, PROFILE, SEARCH;

    fun subpaths(s: Float): List<androidx.compose.ui.graphics.Path> = when (this) {
        HOME -> listOf(
            androidx.compose.ui.graphics.Path().apply {
                moveTo(0.50f * s, 0.14f * s)
                lineTo(0.88f * s, 0.46f * s)
                lineTo(0.78f * s, 0.46f * s)
                lineTo(0.78f * s, 0.86f * s)
                lineTo(0.56f * s, 0.86f * s)
                lineTo(0.56f * s, 0.62f * s)
                lineTo(0.44f * s, 0.62f * s)
                lineTo(0.44f * s, 0.86f * s)
                lineTo(0.22f * s, 0.86f * s)
                lineTo(0.22f * s, 0.46f * s)
                lineTo(0.12f * s, 0.46f * s)
                close()
            },
        )
        DISCOVER -> {
            val r = androidx.compose.ui.geometry.CornerRadius(0.08f * s, 0.08f * s)
            listOf(
                androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.16f * s, 0.16f * s, 0.44f * s, 0.44f * s, r)) },
                androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.56f * s, 0.16f * s, 0.84f * s, 0.44f * s, r)) },
                androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.16f * s, 0.56f * s, 0.44f * s, 0.84f * s, r)) },
                androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0.56f * s, 0.56f * s, 0.84f * s, 0.84f * s, r)) },
            )
        }
        MUSIC -> listOf(
            androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(0.17f * s, 0.63f * s, 0.39f * s, 0.81f * s)) },
            androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(0.55f * s, 0.56f * s, 0.77f * s, 0.74f * s)) },
            androidx.compose.ui.graphics.Path().apply {
                moveTo(0.38f * s, 0.71f * s)
                lineTo(0.38f * s, 0.22f * s)
                lineTo(0.76f * s, 0.16f * s)
                lineTo(0.76f * s, 0.64f * s)
            },
        )
        PROFILE -> listOf(
            androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(0.32f * s, 0.13f * s, 0.68f * s, 0.49f * s)) },
            androidx.compose.ui.graphics.Path().apply {
                moveTo(0.16f * s, 0.87f * s)
                quadraticTo(0.50f * s, 0.49f * s, 0.84f * s, 0.87f * s)
            },
        )
        SEARCH -> listOf(
            androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(0.18f * s, 0.14f * s, 0.70f * s, 0.66f * s)) },
            androidx.compose.ui.graphics.Path().apply {
                moveTo(0.62f * s, 0.58f * s)
                lineTo(0.86f * s, 0.84f * s)
            },
        )
    }
}

/** Dock tab icon, duanjuzhijia skin: single-pass clean stroke (was Yimeng double-pass crayon with draw-in animation). */
@Composable
fun YMTabIcon(glyph: YMTabGlyph, size: Dp = 21.dp, active: Boolean = false, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val ink = if (active) c.accent else c.text.copy(alpha = 0.68f)
    val scale by animateFloatAsState(
        targetValue = if (active) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "ymTabScale",
    )
    androidx.compose.foundation.Canvas(modifier.size(size).scale(scale)) {
        val s = this.size.minDimension
        val lw = (if (active) 1.9.dp else 1.6.dp).toPx()
        val style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = lw,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            join = androidx.compose.ui.graphics.StrokeJoin.Round,
        )
        glyph.subpaths(s).forEach { p -> drawPath(p, color = ink, style = style) }
    }
}

/**
 * Floating dock surface: real-time AGSL Liquid Glass on API 33+ when [GlassStylePref.style] == [GlassStyle.LIQUID]
 * and a [GlassBackdropState] is available (explicit or via [LocalGlassBackdrop]); otherwise obsidian/warm-paper
 * translucent surface with signature dashed sketch rim.
 */
@Composable
fun Modifier.ymDockSurface(
    shape: Shape = CircleShape,
    shadowElevation: Dp = 16.dp,
    backdrop: GlassBackdropState? = null,
): Modifier {
    val c = IdjThemeColors
    val effectiveBackdrop = backdrop ?: LocalGlassBackdrop.current
    val useLiveGlass = currentGlassMaterial() == GlassMaterial.LIQUID &&
        effectiveBackdrop != null &&
        shape is androidx.compose.foundation.shape.CornerBasedShape &&
        GlassRenderSafety.canUseBackdropBlur
    if (useLiveGlass && shape is androidx.compose.foundation.shape.CornerBasedShape) {
        return this.liquidGlass(
            backdrop = effectiveBackdrop,
            shape = shape,
            dark = c.dark,
            shadow = shadowElevation > 0.dp,
            shadowRadius = shadowElevation,
            strength = GlassStylePref.strength,
            veil = 0f,
        )
    }
    // 毛砂：磨砂填充；实色：不透明。两条都由统一材质判定给出。
    if (currentGlassMaterial() == GlassMaterial.FROSTED) {
        return this
            .shadow(shadowElevation, shape, ambientColor = Color.Black.copy(alpha = if (c.dark) 0.30f else 0.10f), spotColor = Color.Black.copy(alpha = if (c.dark) 0.30f else 0.10f))
            .frostedSurface(shape)
    }
    val fill = when {
        currentGlassMaterial() == GlassMaterial.SOLID -> solidSurfaceColor()
        c.dark -> Color(0xE60E0E12)
        else -> Color(0xF2FAF9F6)
    }
    val rim = if (c.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)
    val shadowCol = Color.Black.copy(alpha = if (c.dark) 0.45f else 0.12f)
    return this
        .shadow(shadowElevation, shape, ambientColor = shadowCol, spotColor = shadowCol)
        .clip(shape)
        .background(fill)
        .drawWithContent {
            drawContent()
            val sw = 1.dp.toPx()
            val innerSize = androidx.compose.ui.geometry.Size(
                (size.width - sw).coerceAtLeast(1f),
                (size.height - sw).coerceAtLeast(1f),
            )
            val outline = shape.createOutline(innerSize, layoutDirection, this)
            translate(sw / 2f, sw / 2f) {
                drawOutline(
                    outline = outline,
                    color = rim,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = sw,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    ),
                )
            }
        }
}

/**
 * Unified obsidian control surface for search pills, nav circles, toolbar capsules and heart buttons.
 * Duanjuzhijia skin: crisp translucent fill + solid hairline rim (was Yimeng dashed sketch rim).
 */
@Composable
fun Modifier.ymControlSurface(
    shape: Shape = CircleShape,
    onMedia: Boolean = false,
    floating: Boolean = true,
    /**
     * 顶栏胶囊专用：滚到吸顶态后底下的 `dsPinned` 会铺一层与胶囊几乎同色的深底，
     * 需要比普通浮层控件再亮一档才能在吸顶背景上看出轮廓。
     * 只给首页顶栏用，避免像之前那样把全局 17 处浮层控件的对比度一起改掉。
     */
    onPinnedBar: Boolean = false,
    /** 毛砂模式下的模糊源。传了才能在毛玻璃下真正磨砂下方内容。 */
    haze: HazeState? = null,
): Modifier {
    val c = IdjThemeColors
    val isDark = onMedia || c.dark
    if (currentGlassMaterial() == GlassMaterial.FROSTED) {
        return this
            .then(if (floating) Modifier.shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.08f), spotColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.08f)) else Modifier)
            .frostedSurface(shape, alphaScale = if (onMedia) 0.55f else 1f, haze = haze)
    }
    // 填充跟随主题色：底色仍然是深/浅中性玻璃，但染上一点 accent 的色相，
    // 换主题色时胶囊、搜索框、频道条会一起变色，而不是永远一块灰黑。
    // 需要「降低透明度」时直接给不透明实色，保证强光/投屏下文字可读。
    val tinted = if (isDark) {
        lerp(Color(0xFF121216), c.accent, 0.10f)
    } else {
        lerp(Color(0xFFFCFBF8), c.accent, 0.06f)
    }
    val fill = when {
        GlassStylePref.reduceTransparency && onMedia -> Color(0xFF0B0B0F)
        GlassStylePref.reduceTransparency -> if (isDark) Color(0xFF191A20) else Color(0xFFF7F8FA)
        // 压在海报上的控件：**保持中性深色**，不染主题色。
        // 它的场景就是压在花花绿绿的海报/背景图上，底一染色文字对比度立刻掉下来；
        // 这里回到原来的不透明度和中性底色，只把透明度稍微提一点保证可读。
        onMedia -> Color(0xE60B0B0F)
        // 顶栏胶囊：透明玻璃，只留一点点底和一圈极细描边，内容直接透上来。
        onPinnedBar -> tinted.copy(alpha = if (isDark) 0.58f else 0.72f)
        floating -> tinted.copy(alpha = if (isDark) 0.86f else 0.92f)
        else -> c.card
    }
    // 描边也带上主题色：玻璃边缘微微泛光，比纯白/纯黑更贴合整体色调。
    val rimAccent = lerp(c.accent, Color.White, if (isDark) 0.35f else 0f)
    val rim = when {
        onMedia -> Color.White.copy(alpha = 0.18f)
        onPinnedBar -> rimAccent.copy(alpha = if (isDark) 0.30f else 0.20f)
        isDark -> rimAccent.copy(alpha = if (floating) 0.20f else 0.15f)
        else -> Color.Black.copy(alpha = if (floating) 0.10f else 0.11f)
    }
    val shadowElev = when {
        onMedia -> 6.dp
        floating -> if (isDark) 8.dp else 5.dp
        else -> if (isDark) 0.dp else 3.dp
    }
    val shadowCol = Color.Black.copy(alpha = if (onMedia) 0.26f else if (isDark) 0.28f else 0.08f)
    return this
        .then(if (shadowElev > 0.dp) Modifier.shadow(shadowElev, shape, ambientColor = shadowCol, spotColor = shadowCol) else Modifier)
        .clip(shape)
        .background(fill)
        .ymDashedRim(shape, rim, strokeWidth = 1.dp)
}

/** Draws an inset solid rim along any Compose [Shape] (duanjuzhijia-skin; dash params kept for call-site compat). */
fun Modifier.ymDashedRim(
    shape: Shape,
    color: Color,
    strokeWidth: Dp = 1.dp,
    dashOn: Dp = 6.dp,
    dashOff: Dp = 4.dp,
): Modifier = this.drawWithContent {
    drawContent()
    val sw = strokeWidth.toPx()
    val innerSize = androidx.compose.ui.geometry.Size(
        (size.width - sw).coerceAtLeast(1f),
        (size.height - sw).coerceAtLeast(1f),
    )
    val outline = shape.createOutline(innerSize, layoutDirection, this)
    translate(sw / 2f, sw / 2f) {
        drawOutline(
            outline = outline,
            color = color,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = sw,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
    }
}

/** Floating glass bar (tab bar, sticky strip, play bar). Real blur on API 31+ through Haze. */
@Composable
fun Modifier.dsBar(radius: Dp, haze: HazeState? = null): Modifier {
    val c = IdjThemeColors; val s = RoundedCornerShape(radius)
    if (currentGlassMaterial() == GlassMaterial.SOLID) {
        return this
            .shadow(20.dp, s, ambientColor = c.barShadow, spotColor = c.barShadow)
            .clip(s).background(solidSurfaceColor()).border(1.dp, c.glassBorder, s)
    }
    if (currentGlassMaterial() == GlassMaterial.FROSTED) {
        return this
            .shadow(20.dp, s, ambientColor = c.barShadow, spotColor = c.barShadow)
            .frostedSurface(s)
    }
    val blur = haze != null && glassBlurAllowed() && GlassRenderSafety.canUseHazeBlur
    return this
        .shadow(20.dp, s, ambientColor = c.barShadow, spotColor = c.barShadow)
        .clip(s)
        .then(if (blur) Modifier.hazeEffect(haze!!, HazeStyle(c.bar, emptyList(), 22.dp, noiseFactor = 0f)) else Modifier.background(c.sheet.copy(alpha = 0.94f)))
        .background(if (blur) Color.Transparent else c.bar)
        .border(1.dp, c.glassBorder, s)
}

/**
 * 吸顶顶栏 = 上深下浅的毛玻璃。
 *
 * 之前 `bg` 和 `pin` 在暗色/OLED 下是同一个近黑值，吸顶后顶栏与页面同色，
 * 看起来像"顶栏没了"；提亮成纯色后又变成一块突兀的黑条。
 *
 * 现在：
 * - 液态玻璃 + 可用模糊：内容区铺 `hazeSource`，顶栏用 `hazeEffect` 真正磨砂下方内容，
 *   再叠一层「顶部更浓、底部淡出」的竖向渐变，形成图片三那种由深入浅的过渡；
 * - 实色 / 毛砂 / 不支持模糊：用同样的竖向渐变绘制，不依赖模糊也很好看。
 */
@Composable
private fun pinnedGradient(c: app.iduanju.ui.theme.IdjColors): Brush {
    // 顶部浓（压住状态栏与内容交界），中间缓冲，底部渐隐到完全透明。
    // 暗色下顶部抬到比 bg 亮一档，才能和纯黑内容区分开；亮色下用 bg 本身。
    val top = (if (c.dark) lerp(c.bg, Color.White, 0.10f) else c.bg).copy(alpha = 0.985f)
    val mid = c.bg.copy(alpha = 0.80f)
    val lower = c.bg.copy(alpha = 0.38f)
    val bottom = Color.Transparent
    return Brush.verticalGradient(0f to top, 0.42f to mid, 0.78f to lower, 1f to bottom)
}

/** Pinned header: frosted bar that darkens towards the top and fades out at the bottom. */
@Composable
fun Modifier.dsPinned(on: Boolean, haze: HazeState? = null): Modifier {
    val c = IdjThemeColors
    val a by animateFloatAsState(if (on) 1f else 0f, label = "pin")
    val material = currentGlassMaterial()
    val fill = pinnedGradient(c)
    // 有模糊源就真磨砂下方内容。之前限定 LIQUID，导致用户切到「毛玻璃」后
    // 模糊直接关掉、只剩一层几乎透明的填充 —— 看起来像坏了。
    val blur = haze != null && material != GlassMaterial.SOLID &&
        GlassRenderSafety.canUseHazeBlur && on
    return this
        .then(
            if (blur) {
                Modifier.hazeEffect(
                    haze!!,
                    // 模糊层本身用中性色，深浅交给上面那层渐变，避免两种底色打架。
                    HazeStyle(if (c.dark) Color(0xFF0B0B0F) else Color(0xFFF4F5F7), emptyList(), 24.dp, noiseFactor = 0f),
                )
            } else Modifier
        )
        .drawWithContent {
            // 渐变只在吸顶时淡入；未吸顶时完全透明，让顶栏融进轮播图。
            drawRect(fill, alpha = a)
            // 底部发丝线给一个柔和的收边；不画硬黑条。
            drawRect(
                c.hairline.copy(alpha = c.hairline.alpha * 0.5f * a),
                topLeft = Offset(0f, size.height - 1.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()),
            )
            drawContent()
        }
}

/** radial-gradient(130% 100% at 25% -8%, c0 0, c1 36–40 %, transparent 72 %) over the top 380 dp. */
@Composable
fun AmbientGlow(cool: Boolean = false, visible: Boolean = true, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val cs = if (cool) c.ambientCool else c.ambientWarm
    val a by animateFloatAsState(if (visible) 1f else 0f, label = "amb")
    Box(modifier.fillMaxWidth().height(380.dp).graphicsLayer { alpha = a }.drawWithContent {
        drawRect(ambientBrush(cs, cool, size.width, size.height))
    })
}

/** [DSPage]'s ground and glow as a background, for screens whose root is a Column rather than a Box. */
@Composable
fun Modifier.dsAmbient(cool: Boolean = false): Modifier {
    val c = IdjThemeColors
    val cs = if (cool) c.ambientCool else c.ambientWarm
    return drawBehind {
        drawRect(c.bg)
        val h = 380.dp.toPx()
        drawRect(ambientBrush(cs, cool, size.width, h), size = androidx.compose.ui.geometry.Size(size.width, minOf(h, size.height)))
    }
}

private fun ambientBrush(cs: List<Color>, cool: Boolean, width: Float, height: Float) =
    Brush.radialGradient(0f to cs[0], (if (cool) 0.40f else 0.36f) to cs[1], 0.72f to cs[1].copy(alpha = 0f),
        center = Offset(width * 0.25f, -height * 0.08f), radius = width * 1.3f)

/** Page ground + top glow. */
@Composable
fun DSPage(cool: Boolean = false, glow: Boolean = true, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(IdjThemeColors.bg)) {
        AmbientGlow(cool, glow)
        content()
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(IdjThemeColors.hairline))

/** Press feedback (spec "按下"): scale 0.96 and 85 % opacity. The animated scale is read in the layer block only. */
fun Modifier.pressClick(scale: Float = 0.96f, enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    this.pressScale(src, scale, 0.85f)
        .clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** Tap + long-press with the same press feedback. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressLongClick(scale: Float = 0.96f, label: String? = null, longLabel: String? = null, onLongClick: () -> Unit, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return this.pressScale(src, scale, 0.85f)
        .combinedClickable(src, null, role = Role.Button, onLongClickLabel = longLabel, onLongClick = onLongClick, onClick = onClick)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** Press feedback of a full-width row inside a card: a quiet wash instead of a ripple or a scale. */
@Composable
fun Modifier.pressWash(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val k = animateFloatAsState(if (pressed) 1f else 0f, DS.press(), label = "pressWash")
    val ink = IdjThemeColors.text
    return this.drawBehind { if (k.value > 0.01f) drawRect(ink.copy(alpha = 0.07f * k.value.coerceIn(0f, 1f))) }
}

/** Tappable card row (button role, [pressWash]). */
@Composable
fun Modifier.rowClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    return this.pressWash(src).clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick)
}

// MARK: level 1 — underline tabs (`.ttabs`)

@Composable
fun <T> UnderlineTabs(items: List<T>, selected: T, label: (T) -> String, small: Boolean = false, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val d = LocalDensity.current
    val pos = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val idx = items.indexOf(selected).coerceAtLeast(0)
    val target = pos[idx]
    val uw = if (small) 22.dp else 26.dp
    val x by animateDpAsState(with(d) { target?.let { (l, w) -> if (small) (l + (w - uw.toPx()) / 2).toDp() else (l + 1.dp.toPx()).toDp() } ?: 0.dp }, DS.select(), label = "ux")
    Box(modifier.height(if (small) 34.dp else 40.dp)) {
        Row(Modifier.align(if (small) Alignment.CenterStart else Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(if (small) 24.dp else 22.dp), verticalAlignment = Alignment.Bottom) {
            items.forEachIndexed { i, it ->
                val on = i == idx
                Text(label(it),
                    color = if (on) c.text else c.secondary,
                    fontSize = if (on) (if (small) 18.sp else 24.sp) else (if (small) 16.sp else 17.sp),
                    fontWeight = if (on) (if (small) FontWeight.Bold else FontWeight.ExtraBold) else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier.onGloballyPositioned { pos[i] = it.positionInParent().x to it.size.width.toFloat() }
                        .padding(bottom = if (small) 0.dp else 6.dp)
                        .selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(it) }
                        .testTag("tabs.${label(it)}"))
            }
        }
        if (target != null) Box(
            Modifier.align(Alignment.BottomStart).offset(x = x, y = 0.dp)
                .size(if (small) 26.dp else 34.dp, 3.dp)
                .clip(CircleShape).background(c.accent),
        )
    }
}

/** A fixed-height control that still grows with the system font. */
@Composable
private fun scaledHeight(base: Dp): Dp = base * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)

// MARK: level 2 — segmented control (`.seg`): 40 dp, radius 14, padding 3, thumb radius 11
// LIQUID: sheer glass track with a specular rim + glossy refractive thumb; FROSTED: frosted track + solid thumb.

@Composable
fun <T> SegmentedTabs(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val liquid = currentGlassMaterial() != GlassMaterial.FROSTED
    val idx = items.indexOf(selected).coerceAtLeast(0)
    val trackShape = CircleShape
    val thumbShape = CircleShape
    val track = Modifier.clip(trackShape).background(c.glass).dashedCapsuleBorder(c.glassBorder, width = 1.dp, dash = 5.dp, gap = 3.5.dp)
    BoxWithConstraints(modifier.fillMaxWidth().height(scaledHeight(40.dp)).then(track).padding(3.5.dp)) {
        val w = maxWidth / items.size.coerceAtLeast(1)
        val x by animateDpAsState(w * idx, DS.select(), label = "seg")
        val thumbMod = if (liquid) {
            Modifier.glassPill(thumbShape, selected = true, dark = c.dark, neutralSelected = true)
        } else {
            Modifier
                .then(if (!c.dark) Modifier.shadow(2.dp, thumbShape, ambientColor = c.shadowThumb, spotColor = c.shadowThumb) else Modifier)
                .clip(thumbShape)
                .background(c.text)
        }
        Box(Modifier.offset(x = x).width(w).fillMaxHeight().then(thumbMod))
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, it ->
                val on = i == idx
                val activeInk = if (liquid) c.text else c.bg
                val col by animateColorAsState(if (on) activeInk else c.secondary, label = "segc")
                Box(Modifier.weight(1f).fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) {
                    // 幂等：重复点已选中的项不再回调（之前会重复弹提示 / 重复写盘）。
                    if (!on) onSelect(it)
                }
                    .semantics { contentDescription = "seg.${label(it)}" }, contentAlignment = Alignment.Center) {
                    Text(label(it), color = col, fontSize = 13.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

// MARK: level 3 — tone chips (`.chip`): Yimeng crisp monochrome solid active capsule + subtle accent rim

@Composable
fun ToneChip(title: String, on: Boolean, neutral: Boolean = false, small: Boolean = false, count: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val c = IdjThemeColors
    val fill by animateColorAsState(if (on) c.text else c.glass, label = "chip")
    val ink by animateColorAsState(if (on) c.bg else c.secondary, label = "chipInk")
    val borderCol = when {
        on && !neutral -> c.accent.copy(alpha = 0.55f)
        on -> Color.Transparent
        else -> c.hairline
    }
    Row(Modifier
        .graphicsLayer { alpha = if (enabled) 1f else 0.38f }
        .clip(CircleShape).background(fill)
        .then(if (on) Modifier.border(0.9.dp, borderCol, CircleShape) else Modifier.dashedCapsuleBorder(c.hairline, width = 0.9.dp, dash = 4.5.dp, gap = 3.5.dp))
        .pressClick(0.97f, enabled, onClick = onClick)
        .semantics { selected = on; contentDescription = title + (count?.let { " $it" } ?: "") }
        .testTag("chip.$title")
        .heightIn(min = if (small) 28.dp else 32.dp).padding(horizontal = if (small) 12.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = ink, fontSize = if (small) 12.5.sp else 13.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (count != null) Text("$count", color = ink.copy(alpha = ink.alpha * 0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** One scrolling chip row; right edge fades (`.chips.fade`). */
@Composable
fun <T> ChipRow(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, neutral: (T) -> Boolean = { false },
                small: Boolean = false, fade: Boolean = true, start: Dp = 16.dp, modifier: Modifier = Modifier) {
    // fadeEnd renders offscreen and clips to its bounds; bleeding the row vertically keeps the
    // selected neutral chip's shadow (`.chip.all.on`) from being cut off.
    Row(modifier.fillMaxWidth().verticalBleed(6.dp).then(if (fade) Modifier.fadeEnd() else Modifier).horizontalScroll(rememberScrollState())
        .padding(start = start, end = 24.dp, top = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { ToneChip(label(it), it == selected, neutral(it), small) { onSelect(it) } }
    }
}

/** Measures the content [by] taller on each side than the space it reports, so shadows can draw into that margin. */
private fun Modifier.verticalBleed(by: Dp): Modifier = layout { measurable, constraints ->
    val px = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = 2 * px))
    layout(placeable.width, (placeable.height - 2 * px).coerceAtLeast(0)) { placeable.place(0, -px) }
}

fun Modifier.fadeEnd(from: Float = 0.84f): Modifier = this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    drawRect(Brush.horizontalGradient(from to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

// MARK: buttons

enum class Tone { Glass, Accent, Overlay }

/** `.cbtn`: 36 dp round button. */
@Composable
fun RoundIconButton(icon: ImageVector, label: String, tone: Tone = Tone.Glass, size: Dp = 36.dp, onClick: () -> Unit) {
    val c = IdjThemeColors
    val bg = when (tone) { Tone.Accent -> c.accentSoft; Tone.Overlay -> Color.Black.copy(0.30f); Tone.Glass -> c.glass }
    val fg = when (tone) { Tone.Accent -> c.accent; Tone.Overlay -> Color.White; Tone.Glass -> c.text }
    val br = when (tone) { Tone.Accent -> Color.Transparent; Tone.Overlay -> Color.White.copy(0.16f); Tone.Glass -> c.hairline }
    Box(Modifier.size(size).clip(CircleShape).background(bg).border(1.dp, br, CircleShape).pressClick(label = label, onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(18.dp), tint = fg) }
}

@Composable
fun BackButton(tone: Tone = Tone.Glass, onClick: () -> Unit) =
    RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBackIos, "返回", tone) { onClick() }

/** `.capbtn`: 36 dp capsule. */
@Composable
fun CapsuleButton(title: String, icon: ImageVector? = null, trailing: ImageVector? = null, onClick: () -> Unit) {
    val c = IdjThemeColors
    Row(Modifier.height(36.dp).clip(CircleShape).background(c.glass).border(1.dp, c.hairline, CircleShape).pressClick(label = title, onClick = onClick)
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = c.secondary)
        Text(title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        if (trailing != null) Icon(trailing, null, Modifier.size(14.dp), tint = c.secondary)
    }
}

/** [Play]: the primary 播放 action — the same saturated brand-blue capsule in light and dark (never theme-inverted). */
enum class PillTone { Accent, Ink, White, Play }

private val PlayGradient = Brush.linearGradient(listOf(Color(0xFFF2E3CF), Color(0xFFDFC79E)))

/** `.btn`: 48 dp accent / ink / white / play capsule (32 dp small). */
@Composable
fun PillButton(title: String, modifier: Modifier = Modifier, icon: ImageVector? = null, tone: PillTone = PillTone.Accent, small: Boolean = false,
               height: Dp? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val c = IdjThemeColors
    val bg = when (tone) { PillTone.Accent -> c.accent; PillTone.Ink -> c.text; PillTone.White -> Color.White; PillTone.Play -> c.accent }
    val fg = when (tone) { PillTone.Accent -> c.onAccent; PillTone.Ink -> c.bg; PillTone.White -> Color(0xFF0A0A0C); PillTone.Play -> c.onAccent }
    val fill = if (tone == PillTone.Play && c.dark) Modifier
        .clip(CircleShape).background(PlayGradient)
        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
    else Modifier.clip(CircleShape).background(bg)
    Row(modifier.height(height ?: if (small) 32.dp else 48.dp).then(fill).pressClick(0.98f, enabled, title, onClick)
        .padding(horizontal = if (small) 14.dp else 22.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        if (icon != null) Icon(icon, null, Modifier.size(if (small) 14.dp else 18.dp), tint = fg)
        Text(title, color = fg, fontSize = if (small) 13.sp else 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** `.mini`: small accent capsule action. */
@Composable
fun MiniButton(title: String, onClick: () -> Unit) {
    val c = IdjThemeColors
    Box(Modifier.height(30.dp).clip(CircleShape).background(c.accentSoft).pressClick(label = title, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center) { Text(title, color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

// MARK: nav / search / headers

/** `.nav`: 44 dp bar, 96 dp side slots, centred 17 sp title. */
@Composable
fun DSNavBar(title: String, modifier: Modifier = Modifier, titleAlpha: Float = 1f, leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterStart) { leading() }
        Text(title, Modifier.weight(1f).graphicsLayer { alpha = titleAlpha }, color = IdjThemeColors.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Box(Modifier.width(96.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
    }
}

/** `.search`: 46 dp glass capsule (placeholder only; the real field lives in the search screens). */
@Composable
fun DSSearchBar(placeholder: String = "搜索你想看的作品", modifier: Modifier = Modifier, ink: Color? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val c = IdjThemeColors
    Row(modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(c.glass).dashedCapsuleBorder(c.glassBorder, width = 1.dp, dash = 5.5.dp, gap = 4.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = ink ?: c.secondary)
        Text(placeholder, Modifier.weight(1f), color = ink ?: c.secondary, fontSize = 16.sp, maxLines = 1)
        trailing()
    }
}

/** `.sech`: 19 sp bold title + note + trailing (duanjuzhijia skin: clean heading, no doodles). */
@Composable
fun SectionHeader2(title: String, note: String? = null, inset: Dp = 16.dp, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val c = IdjThemeColors
    Row(modifier.fillMaxWidth().padding(horizontal = inset), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = c.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        if (note != null) Text(note, color = c.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 2.dp))
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** "全部 ›" (`.more`). */
@Composable
fun MoreLink(title: String = "全部", icon: ImageVector? = null, onClick: () -> Unit) {
    val c = IdjThemeColors
    Row(Modifier.pressClick(label = title, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(14.dp).padding(end = 3.dp), tint = c.secondary)
        Text(title, color = c.secondary, fontSize = 13.sp)
        if (icon == null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(14.dp), tint = c.secondary)
    }
}

/** `.tag`: neutral 20 dp label. */
@Composable
fun DSTag(text: String) {
    val c = IdjThemeColors
    Box(Modifier.height(20.dp).clip(RoundedCornerShape(6.dp)).background(c.glass).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
        Text(text, color = c.secondary, fontSize = 11.sp, maxLines = 1)
    }
}

enum class StatusTone { Ok, Warn, Muted, Accent }

/** `.st`: status label. */
@Composable
fun DSStatus(text: String, tone: StatusTone) {
    val c = IdjThemeColors
    val (fg, bg) = when (tone) {
        StatusTone.Ok -> c.ok to c.okSoft; StatusTone.Warn -> c.accentWarm to c.warmSoft
        StatusTone.Muted -> c.tertiary to c.glass; StatusTone.Accent -> c.accent to c.accentSoft
    }
    Box(Modifier.height(20.dp).clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** `.bar`: 3 dp progress track. */
@Composable
fun DSProgressBar(value: Float, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    val v = animateFloatAsState(value.coerceIn(0f, 1f), label = "bar")
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).drawBehind {
        drawRect(c.glassBorder)
        if (v.value > 0f) drawRoundRect(c.accent, size = androidx.compose.ui.geometry.Size(size.width * v.value, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f))
    })
}

/** `.dot` / `.lico`: tinted icon well (duanjuzhijia skin: clean rounded base, no scribble ring). */
@Composable
fun IconWell(icon: ImageVector, size: Dp = 34.dp, corner: Dp? = null) {
    val c = IdjThemeColors
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner ?: (size / 2))).background(c.accentSoft),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.5f), tint = c.accent)
    }
}

// MARK: posters

/** Rank numeral on posters: italic 800, gold / silver / bronze for the top 3. */
@Composable
fun RankNumeral(rank: Int, size: Int = 20, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    Text("$rank", modifier, color = c.rankColor(rank), fontSize = size.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, maxLines = 1)
}

/** Poster with bottom scrim and optional top-left rank numeral (`.poster`). */
@Composable
fun PosterArt(url: String, modifier: Modifier = Modifier, corner: Dp = 12.dp, rank: Int? = null, badge: String? = null) {
    val c = IdjThemeColors
    Box(modifier.clip(RoundedCornerShape(corner)).background(c.glass)) {
        AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.46f to Color.Transparent, 1f to Color.Black.copy(0.62f))))
        if (rank != null) {
            val medal = when (rank) { 1 -> Color(0xFFF2B705); 2 -> Color(0xFFC7D1E6); 3 -> Color(0xFFDB8C52); else -> Color.White }
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 6.dp, top = if (rank == 1) 4.dp else 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (rank == 1) {
                    androidx.compose.foundation.Canvas(Modifier.size(16.dp, 9.dp).graphicsLayer { rotationZ = -8f }) {
                        val p = androidx.compose.ui.graphics.Path().apply {
                            moveTo(1f, size.height - 1f)
                            lineTo(size.width * 0.14f, size.height * 0.25f)
                            lineTo(size.width * 0.36f, size.height * 0.62f)
                            lineTo(size.width * 0.5f, 0.5f)
                            lineTo(size.width * 0.64f, size.height * 0.62f)
                            lineTo(size.width * 0.86f, size.height * 0.25f)
                            lineTo(size.width - 1f, size.height - 1f)
                            close()
                        }
                        drawPath(p, color = medal)
                    }
                }
                Box(
                    Modifier
                        .size(if (rank <= 3) 27.dp else 23.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = if (rank <= 3) 0.68f else 0.52f))
                        .then(if (rank <= 3) Modifier.border(1.5.dp, medal, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$rank",
                        color = medal,
                        fontSize = if (rank <= 3) 13.5.sp else 12.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                    )
                }
            }
        }
        if (!badge.isNullOrEmpty()) Text(badge, Modifier.align(Alignment.BottomStart).padding(8.dp), color = Color.White.copy(0.9f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
