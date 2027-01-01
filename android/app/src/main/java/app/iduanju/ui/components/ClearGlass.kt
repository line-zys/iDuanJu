package app.iduanju.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.iduanju.ui.theme.IdjThemeColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeEffect

/** 首页顶栏叠加在内容之上时，内容需要预留的顶部高度；未处于首页顶栏叠加布局时为 0。 */
val LocalHomeHeaderInset = compositionLocalOf { 0.dp }

/** 统一液态玻璃规范 —— 对标 `liquid_glass_widgets ^1.17.1` 的 `clearGlass` 配方。 */
data class ClearGlassSpec(
    val blurRadius: Dp = 20.dp,
    val glassAlpha: Float = 0.12f,
    val frostAlpha: Float = 0.10f,
    val noiseFactor: Float = 0.02f,
    val rimAlpha: Float = 0.34f,
)

internal fun clearGlassSpecFor(strength: Float, isSheet: Boolean = false): ClearGlassSpec {
    val s = strength.coerceIn(0f, 1f)
    val glassA = 0.24f - 0.14f * s
    val frostA = 0.12f - 0.06f * s
    return if (isSheet) {
        ClearGlassSpec(blurRadius = 26.dp, glassAlpha = (glassA + 0.38f).coerceAtMost(0.78f), frostAlpha = frostA + 0.04f, rimAlpha = 0.24f)
    } else {
        ClearGlassSpec(blurRadius = 20.dp, glassAlpha = glassA, frostAlpha = frostA, rimAlpha = 0.34f)
    }
}

/**
 * 统一玻璃表面。
 *
 * 液态玻璃档：走 [liquidGlass] 的真实 AGSL 折射 + 模糊管线（采样 [backdrop]，绝不采样自己）。
 * 毛玻璃档：走 haze 磨砂。
 * 实色档：不透明实色。
 *
 * [liveLiquid] 为 false 时（弹窗在独立 window，坐标系与根 backdrop 不一致），
 * 液态档退化为带玻璃着色的半透明面，避免错误采样与自己重叠。
 */
@Composable
fun Modifier.clearGlassSurface(
    shape: Shape,
    backdrop: GlassBackdropState? = null,
    haze: HazeState? = null,
    tint: Color = Color.Transparent,
    shadowElevation: Dp = 10.dp,
    panel: Boolean = false,
    liveLiquid: Boolean = true,
): Modifier {
    val c = IdjThemeColors
    val isDark = c.dark
    val spec = remember(GlassStylePref.strength, panel) { clearGlassSpecFor(GlassStylePref.strength, panel) }
    val material = currentGlassMaterial()
    val src = haze ?: LocalHazeState.current

    // 无障碍「降低透明度」：不透明实色，不做任何模糊。
    if (material == GlassMaterial.SOLID || GlassStylePref.reduceTransparency) {
        val fill = if (isDark) Color(0xFF24252D) else Color(0xFFF7F8FA)
        val rim = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
        return this
            .shadow(shadowElevation, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.28f))
            .clip(shape).background(fill).border(0.8.dp, rim, shape)
    }

    // 液态玻璃：真实折射/模糊。必须用「内容专属」的 backdrop（顶栏用 pager 的 backdrop）。
    val liquidBackdrop = backdrop ?: if (liveLiquid) LocalGlassBackdrop.current else null
    if (material == GlassMaterial.LIQUID && liquidBackdrop != null && GlassRenderSafety.canUseAgsl &&
        shape is CornerBasedShape && GlassStylePref.blurMode != GlassBlurMode.OFF
    ) {
        val panelTint = if (panel) (if (isDark) Color(0xFFEFF3FF).copy(alpha = 0.42f) else Color(0xFFEFF3FF).copy(alpha = 0.34f)) else Color.Transparent
        return this.liquidGlass(
            backdrop = liquidBackdrop,
            shape = shape,
            dark = isDark,
            tint = if (tint.alpha > 0f) tint else panelTint,
            shadow = shadowElevation > 0.dp,
            shadowRadius = shadowElevation,
            strength = GlassStylePref.strength,
            veil = if (panel) 0.35f else 0f,
        )
    }

    // 毛玻璃 / 无 backdrop 的液态退化：haze 磨砂 + 玻璃着色 + 高光边。
    val blur = material == GlassMaterial.FROSTED && src != null &&
        GlassRenderSafety.canUseHazeBlur && GlassStylePref.blurMode != GlassBlurMode.OFF
    val baseAlpha = when {
        blur -> if (isDark) 0.16f else 0.10f
        material == GlassMaterial.LIQUID -> if (isDark) 0.30f + spec.glassAlpha else 0.40f + spec.glassAlpha
        else -> if (isDark) 0.52f else 0.86f
    }
    val baseColor = (if (isDark) c.bg else Color.White).copy(alpha = baseAlpha.coerceAtMost(0.96f))
    val glassColor = Color.White.copy(alpha = spec.glassAlpha + if (panel) 0.20f else 0f)
    val rimBrush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = spec.rimAlpha),
        0.45f to Color.White.copy(alpha = spec.rimAlpha * 0.28f),
        1f to c.accent.copy(alpha = spec.rimAlpha * 0.45f),
    )
    return this
        .shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (isDark) 0.26f else 0.08f),
            spotColor = Color.Black.copy(alpha = if (isDark) 0.28f else 0.10f),
        )
        .clip(shape)
        .background(baseColor)
        .then(
            if (blur) Modifier.hazeEffect(
                src!!,
                HazeStyle(if (isDark) Color(0x220B0B0F) else Color(0x1AFFFFFF), emptyList(), spec.blurRadius, noiseFactor = spec.noiseFactor),
            ) else Modifier
        )
        .background(glassColor)
        .background(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = spec.frostAlpha + (if (isDark) 0.04f else 0.10f)),
                0.55f to Color.White.copy(alpha = spec.frostAlpha * 0.35f),
                1f to Color.Transparent,
            ),
        )
        .then(if (tint.alpha > 0f) Modifier.background(tint) else Modifier)
        .border(0.8.dp, rimBrush, shape)
}
