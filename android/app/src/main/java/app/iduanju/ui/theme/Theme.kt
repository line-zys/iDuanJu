package app.iduanju.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Pixel-matched to iOS STVTheme (Theme.swift). The second block are the ui-redesign tokens
 * (ui-redesign/styles.css); screens use these instead of ad-hoc colours.
 */
@androidx.compose.runtime.Immutable
data class IdjColors(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val elevated: Color,
    val text: Color,
    val secondary: Color,
    val accent: Color,
    val accentWarm: Color,
    val tertiary: Color,
    val glass: Color,
    val glassBorder: Color,
    val hairline: Color,
    val accentSoft: Color,
    val accentLine: Color,
    val onAccent: Color,
    val warmSoft: Color,
    val ok: Color,
    val okSoft: Color,
    val card: Color,
    val cardBorder: Color,
    val thumb: Color,
    val bar: Color,
    val sheet: Color,
    val rail: Color,
    val gold: Color,
    val silver: Color,
    val bronze: Color,
    val pin: Color,
    val dim: Color,
    val shadowSoft: Color,
    val shadowThumb: Color,
    val barShadow: Color,
    val ambientWarm: List<Color>,
    val ambientCool: List<Color>,
    /** Destructive actions, failures and the LIVE dot. */
    val danger: Color,
    val dangerSoft: Color,
    /** Coral-red heart for favorited dramas (iOS STVTheme.favorite). */
    val favorite: Color,
) {
    fun rankColor(r: Int): Color = when (r) { 1 -> gold; 2 -> silver; 3 -> bronze; else -> tertiary }
}

// iOS 27 清透玻璃：冷灰黑底（去掉上游的暖咖啡棕皮肤），强调色走冷青白，主题色可覆盖。
private val Dark = IdjColors(
    dark = true,
    bg = Color(0xFF0B0B0F),
    surface = Color(0xFF16161C),
    elevated = Color(0xFF22222A),
    text = Color(0xFFF5F6F8),
    secondary = Color(0xFF9AA1AC),
    accent = Color(0xFF6FE3DA),
    accentWarm = Color(0xFFF7B267),
    tertiary = Color(0xA39AA1AC),
    glass = Color(0x10FFFFFF),
    glassBorder = Color(0x22FFFFFF),
    hairline = Color(0x1AFFFFFF),
    accentSoft = Color(0x246FE3DA),
    accentLine = Color(0x686FE3DA),
    onAccent = Color(0xFF06201F),
    warmSoft = Color(0x26F7B267),
    ok = Color(0xFF5FD08A),
    okSoft = Color(0x245FD08A),
    card = Color(0x0FFFFFFF),
    cardBorder = Color(0x1FFFFFFF),
    thumb = Color(0x29FFFFFF),
    bar = Color(0xB30B0B0F),
    sheet = Color(0xFF16161C),
    rail = Color(0x0AFFFFFF),
    gold = Color(0xFFFFC740),
    silver = Color(0xFFC7D1E6),
    bronze = Color(0xFFDB8C52),
    pin = Color(0xD10B0B0F),
    dim = Color(0x8F050508),
    shadowSoft = Color(0x00000000),
    shadowThumb = Color(0x00000000),
    barShadow = Color(0x57000000),
    // 冷调环境光：青 + 靛，替代原来的暖棕光晕
    ambientWarm = listOf(Color(0x334A6BF0), Color(0x1A1F3A8A)),
    ambientCool = listOf(Color(0x2E1E6B6E), Color(0x143A2A6B)),
    danger = Color(0xFFFF6B6B),
    dangerSoft = Color(0x29FF6B6B),
    favorite = Color(0xFFFF5FA8),
)

private val Light = IdjColors(
    dark = false,
    bg = Color(0xFFF4F5F7),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFEBECEF),
    text = Color(0xFF111318),
    secondary = Color(0xFF5F6572),
    accent = Color(0xFF0F7C74),
    accentWarm = Color(0xFFC9761F),
    tertiary = Color(0xA35F6572),
    glass = Color(0x0E111318),
    glassBorder = Color(0x1C111318),
    hairline = Color(0x17111318),
    accentSoft = Color(0x1C0F7C74),
    accentLine = Color(0x5C0F7C74),
    onAccent = Color(0xFFFFFFFF),
    warmSoft = Color(0x1FD58514),
    ok = Color(0xFF1E9E57),
    okSoft = Color(0x1F1E9E57),
    card = Color(0xFFFFFFFF),
    cardBorder = Color(0x17141416),
    thumb = Color(0xFFFFFFFF),
    bar = Color(0xD6F4F5F7),
    sheet = Color(0xFFF4F5F7),
    rail = Color(0x09141416),
    gold = Color(0xFFDB9A00),
    silver = Color(0xFF8793AD),
    bronze = Color(0xFFC5733A),
    pin = Color(0xD6F4F5F7),
    dim = Color(0x57141416),
    shadowSoft = Color(0x0F141416),
    shadowThumb = Color(0x1A141416),
    barShadow = Color(0x1F111318),
    ambientWarm = listOf(Color(0x173A5BD8), Color(0x0D7E9BE8)),
    ambientCool = listOf(Color(0x140F7C74), Color(0x080F7C74)),
    danger = Color(0xFFE5484D),
    dangerSoft = Color(0x1AE5484D),
    favorite = Color(0xFFE63984),
)

val LocalIdjColors = staticCompositionLocalOf { Dark }

/** Dark-page ground: OLED true black or the default warm grey-black, chosen live from 我的 → 外观. */
enum class DarkBg(val label: String) { DEFAULT("默认深灰"), OLED("OLED 纯黑") }

/** Reactive, SharedPreferences-backed holder for the dark background mode (default warm grey-black). */
object DarkBgPref {
    private const val PREFS = "idj"
    private const val KEY = "ui.dark.bg"
    private val prefs by lazy {
        runCatching { app.iduanju.IdjApp.instance.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE) }.getOrNull()
    }

    var mode: DarkBg by mutableStateOf(
        prefs?.getString(KEY, null)?.let { n -> DarkBg.entries.firstOrNull { it.name == n } } ?: DarkBg.DEFAULT,
    )
        private set

    fun update(m: DarkBg) {
        if (mode == m) return
        mode = m
        prefs?.edit()?.putString(KEY, m.name)?.apply()
    }
}

/** The player, image viewer and readers stay dark: wrap them in `IdjTheme(dark = true)`. */
@Composable
fun IdjTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // OLED 纯黑 swaps the dark palette's ground surfaces for true black (the warm tint stays on accents).
    val base = if (dark) Dark else Light
    val ground = if (dark && DarkBgPref.mode == DarkBg.OLED) {
        base.copy(
            bg = Color.Black,
            surface = Color(0xFF0A0A0A),
            elevated = Color(0xFF161616),
            sheet = Color(0xFF0A0A0A),
            pin = Color(0xD1000000),
            bar = Color(0xC7000000),
            dim = Color(0x8F000000),
        )
    } else base
    // 主题色：种子色只提供色相，明度由两套调色板分别钉住（见 ThemeAccent）；未选种子时保留内置强调色。
    val seed = ThemeAccent.seed
    // forDark / forLight 内部做二分调光（最多 12 次 HSV 转换），只在种子色或明暗真正变化时重算，
    // 避免每次重组都跑一遍。
    val accented = remember(seed, dark) {
        if (seed == null) null else if (dark) ThemeAccent.forDark(seed) else ThemeAccent.forLight(seed)
    }
    val colors = if (seed == null || accented == null) ground else ground.copy(
        accent = accented,
        onAccent = onAccentFor(accented),
        accentSoft = softFor(accented, dark),
        accentLine = accented.copy(alpha = if (dark) 0.62f else 0.45f),
    )
    val scheme = if (dark) darkColorScheme(
        primary = colors.accent, onPrimary = colors.onAccent, background = colors.bg,
        surface = colors.surface, onBackground = colors.text, onSurface = colors.text,
        secondary = colors.secondary, error = colors.danger, surfaceContainer = colors.sheet, surfaceContainerLow = colors.sheet,
        surfaceContainerHigh = colors.sheet, outline = colors.glassBorder, outlineVariant = colors.hairline,
    ) else lightColorScheme(
        primary = colors.accent, onPrimary = colors.onAccent, background = colors.bg,
        surface = colors.surface, onBackground = colors.text, onSurface = colors.text,
        secondary = colors.secondary, error = colors.danger, surfaceContainer = colors.sheet, surfaceContainerLow = colors.sheet,
        surfaceContainerHigh = colors.sheet, outline = colors.glassBorder, outlineVariant = colors.hairline,
    )
    CompositionLocalProvider(LocalIdjColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

val IdjThemeColors: IdjColors
    @Composable get() = LocalIdjColors.current

/** The player always renders on black with the dark palette (spec `.pl`), whatever the app theme is. */
/** Player-side dark palette honours the OLED ground too (it renders on black anyway). */
val IdjDarkColors: IdjColors
    @Composable get() {
        val base = if (DarkBgPref.mode == DarkBg.OLED) {
            Dark.copy(bg = Color.Black, surface = Color(0xFF0A0A0A), elevated = Color(0xFF161616), sheet = Color(0xFF0A0A0A), pin = Color(0xD1000000), bar = Color(0xC7000000), dim = Color(0x8F000000))
        } else Dark
        val seed = ThemeAccent.seed ?: return base
        val accented = ThemeAccent.forDark(seed)
        return base.copy(
            accent = accented,
            onAccent = onAccentFor(accented),
            accentSoft = softFor(accented, true),
            accentLine = accented.copy(alpha = 0.62f),
        )
    }
