package app.iduanju.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

/**
 * 主题色（强调色）。应用里所有强调色都来自 [IdjColors.accent] 及其派生色
 * （accentSoft / accentLine / onAccent），因此换一个种子色就能整体换肤。
 *
 * 设计：种子色只提供「色相 + 饱和度」倾向，明度由暗/亮两套调色板各自钉住 ——
 * 暗色用高亮、低饱和的色阶，亮色用更深、更稳的色阶，最后统一用 WCAG 对比度兜底（>= 4.5:1）。
 * 这样用户随便挑一个颜色（包括纯黑 / 纯白）都不会出现「选中态看不见」。
 */
object ThemeAccent {
    private const val PREFS = "idj"
    private const val KEY = "ui.accent"

    private val prefs by lazy {
        runCatching { app.iduanju.IdjApp.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
    }

    /** 预设色板：Liguang 青 / 海洋 / 靛蓝 / 星夜 / 紫罗兰 / 玫瑰 / 珊瑚 / 日落 / 森林 / 石墨。 */
    val presets: List<Pair<String, Color>> = listOf(
        "青" to Color(0xFF2FD8C6),
        "海洋" to Color(0xFF3E8BFF),
        "靛蓝" to Color(0xFF5B6CFF),
        "星夜" to Color(0xFF8B7BFF),
        "紫罗兰" to Color(0xFFA96CFF),
        "玫瑰" to Color(0xFFFF6FA8),
        "珊瑚" to Color(0xFFFF7A59),
        "日落" to Color(0xFFFFB347),
        "森林" to Color(0xFF4FD08A),
        "石墨" to Color(0xFFB9C0CC),
    )

    private fun parse(hex: String?): Color? {
        if (hex == null) return null
        return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
    }

    /** 当前种子色；null 表示跟随内置默认（暗色暖白 / 亮色加州青）。 */
    var seed: Color? by mutableStateOf(parse(prefs?.getString(KEY, null)))
        private set

    fun update(color: Color?) {
        if (seed == color) return
        seed = color
        if (color == null) prefs?.edit()?.remove(KEY)?.apply()
        else prefs?.edit()?.putString(KEY, "#" + color.toArgbHex())?.apply()
    }

    /** 暗色调色板里的强调色：高亮、低饱和。 */
    fun forDark(color: Color): Color = ensureContrast(tone(color, 0.86f, 0.52f), background = Color(0xFF0B0B0F), min = 4.5f, lighten = true)

    /** 亮色调色板里的强调色：更深、更稳；不满足 4.5:1 时继续压暗。 */
    fun forLight(color: Color): Color =
        ensureContrast(tone(color, 0.40f, 0.72f), background = Color(0xFFF4F5F7), min = 4.5f, lighten = false)

    /**
     * 把任意种子色压到目标明度 [targetL]（0..1）与饱和度上限 [maxS]（HSV 的 S），
     * 越接近灰的无彩色（石墨）保留一点色偏，避免选中态变成纯白/纯黑。
     */
    private fun tone(color: Color, targetL: Float, maxS: Float): Color {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        val sat = hsv[1].coerceAtMost(maxS).coerceAtLeast(0.18f)
        return Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], sat, targetL)))
    }

    /**
     * 保证强调色在给定底色上达到 [min] 对比度。
     * 之前 forLight 把所有色相都压到同一明度，珊瑚 / 日落 / 森林在亮色下只有约 3:1，
     * 注释却写着「保证 4.5:1」。这里按 WCAG 相对亮度二分调整明度直到达标。
     */
    private fun ensureContrast(color: Color, background: Color, min: Float, lighten: Boolean): Color {
        if (contrastRatio(color, background) >= min) return color
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color.toArgb(), hsv)
        var lo = hsv[2]
        var hi = if (lighten) 1f else 0f
        var best = color
        repeat(12) {
            val mid = (lo + hi) / 2f
            val candidate = Color(android.graphics.Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], mid)))
            if (contrastRatio(candidate, background) >= min) {
                best = candidate
                if (lighten) hi = mid else lo = mid
            } else {
                if (lighten) lo = mid else hi = mid
            }
        }
        return best
    }
}

/** WCAG 2.1 relative luminance (sRGB linearised) — the single source of truth for contrast. */
fun relativeLuminance(c: Color): Float {
    fun lin(v: Float): Float = if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    return 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
}

/** WCAG contrast ratio between two opaque colours, 1..21. */
fun contrastRatio(a: Color, b: Color): Float {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05f) / (lo + 0.05f)
}

/**
 * On-accent foreground chosen by WCAG contrast: pick whichever of near-black / white
 * reads better on [accent] (previously a raw 0.2126R+0.7152G+0.0722B average, not luminance).
 */
fun onAccentFor(accent: Color): Color {
    val onDark = Color(0xFF101318)
    val onLight = Color(0xFFFFFFFF)
    return if (contrastRatio(accent, onDark) >= contrastRatio(accent, onLight)) onDark else onLight
}

/** Accent tinted toward the surface colour for soft backgrounds (chips, icon wells). */
fun softFor(accent: Color, dark: Boolean): Color {
    val base = if (dark) Color(0xFF15161B) else Color(0xFFFFFFFF)
    return lerp(base, accent, if (dark) 0.18f else 0.14f)
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255).coerceIn(0f, 255f).toInt(),
    (red * 255).coerceIn(0f, 255f).toInt(),
    (green * 255).coerceIn(0f, 255f).toInt(),
    (blue * 255).coerceIn(0f, 255f).toInt(),
)

private fun Color.toArgbHex(): String = String.format(
    "%02X%02X%02X",
    (red * 255).coerceIn(0f, 255f).toInt(),
    (green * 255).coerceIn(0f, 255f).toInt(),
    (blue * 255).coerceIn(0f, 255f).toInt(),
)
