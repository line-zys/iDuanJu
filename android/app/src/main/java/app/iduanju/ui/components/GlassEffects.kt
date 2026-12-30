package app.iduanju.ui.components

import android.annotation.SuppressLint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * P0 effects ported from liquid_glass_widgets (MIT):
 *  - [Modifier.glassProgressiveBlur]: variable-radius scroll-edge blur (iOS 26/27 scroll-under bars).
 *  - [Modifier.glassLensWarp]: lifted tab-bar lens content magnification + chromatic split.
 *
 * Both run as AGSL [RuntimeShader] RenderEffects on API 33+ and degrade to a no-op on older APIs or
 * when [GlassRenderSafety] has disabled AGSL.
 */

enum class GlassBlurEdge { Top, Bottom, Left, Right }

private const val PROGRESSIVE_BLUR_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float2 dir;
    uniform float regionLen;
    uniform float maxRadius;

    half4 main(float2 p) {
        float dist = dir.x > 0.5 ? (dir.x > 0.0 ? p.x : size.x - p.x)
                    : (dir.y > 0.0 ? p.y : size.y - p.y);
        float k = 1.0 - clamp(dist / max(regionLen, 0.001), 0.0, 1.0);
        if (k <= 0.001) return content.eval(p);
        float radius = maxRadius * k * k;
        if (radius < 0.5) return content.eval(p);
        float2 axis = dir;
        float4 acc = float4(0.0);
        float wsum = 0.0;
        for (int i = -4; i <= 4; i++) {
            float t = float(i) / 4.0;
            float w = 1.0 - abs(t) * 0.65;
            float2 sp = clamp(p + axis * t * radius, float2(0.5), size - float2(0.5));
            float4 s = float4(content.eval(sp));
            acc += s * w;
            wsum += w;
        }
        return half4(acc / max(wsum, 0.0001));
    }
"""

private const val LENS_WARP_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float radius;
    uniform float displacement;
    uniform float bevel;
    uniform float aberration;

    half4 main(float2 p) {
        float2 halfSize = size * 0.5;
        float2 q = p - halfSize;
        float r = min(radius, min(halfSize.x, halfSize.y));
        float2 b = halfSize - float2(r);
        float2 dq = abs(q) - b;
        float d = length(max(dq, float2(0.0))) + min(max(dq.x, dq.y), 0.0) - r;
        if (d >= 0.5) return content.eval(p);
        float inside = max(-d, 0.0);
        float t = clamp(1.0 - inside / max(bevel, 0.001), 0.0, 1.0);
        float2 g = q - clamp(q, -b, b);
        float gl = length(g);
        float2 n = gl > 0.0001 ? g / gl : float2(0.0);
        float profile = 1.0 - sqrt(max(1.0 - t * t, 0.0));
        float2 way = n * displacement * profile;
        float2 maxP = size - float2(0.5);
        float2 pR = clamp(p + way * (1.0 + aberration), float2(0.5), maxP);
        float2 pG = clamp(p + way, float2(0.5), maxP);
        float2 pB = clamp(p + way * (1.0 - aberration), float2(0.5), maxP);
        float4 cR = float4(content.eval(pR));
        float4 cG = float4(content.eval(pG));
        float4 cB = float4(content.eval(pB));
        float3 col = float3(cR.r, cG.g, cB.b);
        float cover = clamp(0.5 - d, 0.0, 1.0);
        float alpha = cG.a;
        return half4(half3(col * cover), half(alpha * cover));
    }
"""

@SuppressLint("NewApi")
@Composable
private fun rememberShader(source: String, tag: String): RuntimeShader? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !GlassRenderSafety.canUseAgsl) return null
    return remember(source) {
        runCatching { RuntimeShader(source) }
            .onFailure { Log.w("IDJ-GlassEffects", "$tag shader unavailable", it) }
            .getOrNull()
    }
}

/**
 * Scroll-edge progressive blur. Strongest at [edge], easing to sharp over [height] (and [maxBlur] at the edge).
 * Wrap a scrolling header/footer or the top/bottom edge of a list to reproduce iOS 26/27 scroll-under bars.
 */
@SuppressLint("NewApi")
@Composable
fun Modifier.glassProgressiveBlur(
    edge: GlassBlurEdge = GlassBlurEdge.Top,
    height: Dp = 96.dp,
    maxBlur: Dp = 24.dp,
    enabled: Boolean = true,
): Modifier = composed {
    val shader = rememberShader(PROGRESSIVE_BLUR_SHADER, "glassProgressiveBlur")
    if (!enabled || shader == null) return@composed this
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val effect = remember(shader, size, edge, height, maxBlur, density) {
        if (size.width <= 0 || size.height <= 0) return@remember null
        runCatching {
            val dir = when (edge) {
                GlassBlurEdge.Top -> floatArrayOf(0f, 1f)
                GlassBlurEdge.Bottom -> floatArrayOf(0f, -1f)
                GlassBlurEdge.Left -> floatArrayOf(1f, 0f)
                GlassBlurEdge.Right -> floatArrayOf(-1f, 0f)
            }
            val regionPx = with(density) { height.toPx() }.coerceAtLeast(1f)
            val radiusPx = with(density) { maxBlur.toPx() }.coerceAtLeast(0.01f)
            shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
            shader.setFloatUniform("dir", dir[0], dir[1])
            shader.setFloatUniform("regionLen", regionPx)
            shader.setFloatUniform("maxRadius", radiusPx)
            RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }.onFailure { Log.w("IDJ-GlassEffects", "glassProgressiveBlur effect unavailable", it) }.getOrNull()
    }
    this
        .onSizeChanged { size = it }
        .graphicsLayer { renderEffect = effect }
}

@Composable
fun GlassProgressiveBlur(
    edge: GlassBlurEdge = GlassBlurEdge.Top,
    height: Dp = 96.dp,
    maxBlur: Dp = 24.dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glassProgressiveBlur(edge, height, maxBlur, enabled), content = content)
}

/**
 * Lifted selection-lens content warp: magnifies and bends the content inside a rounded shape near its rim,
 * with a slight chromatic split. Apply to the selected tab / segmented-control icon content.
 */
@SuppressLint("NewApi")
@Composable
fun Modifier.glassLensWarp(
    cornerRadius: Dp = 24.dp,
    displacement: Dp = 5.dp,
    bevel: Dp = 10.dp,
    aberration: Float = 0.045f,
    enabled: Boolean = true,
): Modifier = composed {
    val shader = rememberShader(LENS_WARP_SHADER, "glassLensWarp")
    if (!enabled || shader == null) return@composed this
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val effect = remember(shader, size, cornerRadius, displacement, bevel, aberration, density) {
        if (size.width <= 0 || size.height <= 0) return@remember null
        runCatching {
            shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
            shader.setFloatUniform("radius", with(density) { cornerRadius.toPx() })
            shader.setFloatUniform("displacement", with(density) { displacement.toPx() })
            shader.setFloatUniform("bevel", with(density) { bevel.toPx() })
            shader.setFloatUniform("aberration", aberration)
            RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }.onFailure { Log.w("IDJ-GlassEffects", "glassLensWarp effect unavailable", it) }.getOrNull()
    }
    this
        .onSizeChanged { size = it }
        .graphicsLayer { renderEffect = effect }
}
