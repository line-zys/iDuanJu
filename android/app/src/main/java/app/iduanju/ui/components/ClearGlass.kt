package app.iduanju.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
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

/**
 * 统一液态玻璃规范 —— 对标 `liquid_glass_widgets` 的 `clearGlass` 配方。
 *
 * 参考（`glass_settings.dart`）：
 * ```dart
 * LiquidGlassSettings.ios26Light.copyWith(
 *   glassColor: Color(0x20FFFFFF),  // 12.5% 白
 *   blur: 0.4, blurWeight: 0.35,
 *   frost: 3, frostOpacity: 0.12, frostWeight: 0.3,
 *   saturation: 1.15, thickness: 24,
 * )
 * ```
 *
 * 要点是「**清透 ≠ 无着色**」：玻璃本体始终带一层 10–14% 的浅色着色和一层薄雾，
 * 再加真实模糊与边缘高光。之前我们的玻璃把浓度 `strength` 直接乘到 tint 上，
 * 用户选「通透」时 `0.44 × (1 - 0.9) ≈ 0.04`，着色归零 → 玻璃变成纯透明（底栏问题）；
 * 而顶栏在 backdrop 录制区内部，采到自己 → 退回 62% 深灰（顶栏黑块问题）。
 *
 * 现在所有浮层表面（顶栏胶囊、底栏、弹层菜单、按钮）统一走 [clearGlassSurface]：
 * 1. 背景模糊用 **haze** 采样「下方内容」（`hazeSource` 只铺内容，玻璃在 source 之外，绝不自采）；
 * 2. 着色按浓度映射，**任何档位都有下限**，不会透明成没有东西；
 * 3. 边缘高光用玻璃规范里的细亮边，跟随主题色微调。
 */
data class ClearGlassSpec(
    /** 模糊半径（对应参考的 blur / blurWeight 折中后的像素模糊量）。 */
    val blurRadius: Dp = 20.dp,
    /** 玻璃本体着色的不透明度（参考 glassColor = 12.5% 白）。 */
    val glassAlpha: Float = 0.12f,
    /** 薄雾层的不透明度（参考 frostOpacity = 0.12）。 */
    val frostAlpha: Float = 0.10f,
    /** 极轻颗粒感，避免纯色平面（参考的 frost 3）。 */
    val noiseFactor: Float = 0.02f,
    /** 边缘厚度感：高光描边的不透明度上限。 */
    val rimAlpha: Float = 0.34f,
)

/** 按玻璃浓度 `strength`（0=最厚, 1=最透）折算着色参数：保证任何档位都不会消失。 */
internal fun clearGlassSpecFor(strength: Float, isSheet: Boolean = false): ClearGlassSpec {
    val s = strength.coerceIn(0f, 1f)
    // 浓度越高 → 越透：玻璃底色从 0.24（最厚）线性降到 0.10（最透），不会到 0。
    val glassA = 0.24f - 0.14f * s
    val frostA = 0.12f - 0.06f * s
    return if (isSheet) {
        // 弹层面板需要承托正文（参考里 details sheet 用 0xC2 的实色 glassColor），比按钮更实。
        ClearGlassSpec(blurRadius = 26.dp, glassAlpha = (glassA + 0.42f).coerceAtMost(0.82f), frostAlpha = frostA + 0.04f, rimAlpha = 0.22f)
    } else {
        ClearGlassSpec(blurRadius = 20.dp, glassAlpha = glassA, frostAlpha = frostA, rimAlpha = 0.34f)
    }
}

/**
 * 统一的清透玻璃表面：模糊（haze） + 玻璃着色 + 薄雾 + 高光边。
 *
 * - [haze]：模糊源。不传时用当前页面/根级提供的 [LocalHazeState]。
 * - [tint]：额外着色（例如选中态的主题色），默认透明。
 * - [panel]：true = 底部弹层/详情面板这类要承托文字的厚玻璃；false = 胶囊、按钮、底栏这类轻玻璃。
 */
@Composable
fun Modifier.clearGlassSurface(
    shape: Shape,
    haze: HazeState? = null,
    tint: Color = Color.Transparent,
    shadowElevation: Dp = 10.dp,
    panel: Boolean = false,
): Modifier {
    val c = IdjThemeColors
    val isDark = c.dark
    val spec = remember(GlassStylePref.strength, panel) {
        clearGlassSpecFor(GlassStylePref.strength, panel)
    }
    val src = haze ?: LocalHazeState.current
    val blur = src != null &&
        currentGlassMaterial() != GlassMaterial.SOLID &&
        GlassRenderSafety.canUseHazeBlur &&
        !GlassStylePref.reduceTransparency

    // 玻璃底色：
    //  - 有模糊：只铺很淡的中性底（给文字保一点底），主要靠 haze 模糊下方内容；
    //  - 无模糊：铺 22% 深色底 + 玻璃着色，保证不透成"什么也没有"。
    val baseAlpha = if (blur) {
        if (isDark) 0.16f else 0.10f
    } else {
        // 无模糊时底色本身要够实，尤其「降低透明度」（无障碍）必须是几乎不透明。
        if (isDark) (if (currentGlassMaterial() == GlassMaterial.SOLID) 0.96f else 0.58f)
        else (if (currentGlassMaterial() == GlassMaterial.SOLID) 0.98f else 0.88f)
    }
    val baseColor = (if (isDark) c.bg else Color.White).copy(alpha = baseAlpha)
    val glassColor = (if (isDark) Color.White else Color.White).copy(alpha = spec.glassAlpha)

    // 高光边：顶部亮、两侧中段暗、底部略亮 —— 参考库 thickness 24 的透镜边缘视觉。
    val rimBrush = Brush.verticalGradient(
        0f to (if (isDark) Color.White else Color.White).copy(alpha = spec.rimAlpha),
        0.45f to Color.White.copy(alpha = spec.rimAlpha * 0.28f),
        1f to (if (isDark) c.accent else c.accent).copy(alpha = spec.rimAlpha * 0.45f),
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
            if (blur) {
                Modifier.hazeEffect(
                    src!!,
                    HazeStyle(
                        // haze 的 tint 参数（第一个位置参数）给模糊结果整体上色：用很淡的深色保对比。
                        if (isDark) Color(0x220B0B0F) else Color(0x1AFFFFFF),
                        emptyList(),
                        spec.blurRadius,
                        noiseFactor = spec.noiseFactor,
                    ),
                )
            } else Modifier
        )
        // 玻璃本体着色（参考 glassColor 12% 白）——保证"玻璃感"，且随浓度变化。
        .background(glassColor)
        // 薄雾（参考 frostOpacity）+ 顶部一层雾光。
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
