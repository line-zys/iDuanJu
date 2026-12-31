package app.iduanju.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.theme.IdjThemeColors

private val PillShape = RoundedCornerShape(percent = 50)
private val RailShape = RoundedCornerShape(28.dp)

/**
 * Shared search input state bridging the morphing bottom Liquid Glass search dock
 * and [app.iduanju.ui.search.SearchScreen].
 */
@Stable
class SearchDockState(initialQuery: String = "") {
    var query by mutableStateOf(initialQuery)
    var submitted by mutableStateOf(initialQuery.trim())
    var submitVersion by mutableIntStateOf(if (initialQuery.isNotBlank()) 1 else 0)
    var clearVersion by mutableIntStateOf(0)
    /**
     * true while the user is editing the query: the bottom dock hides and SearchScreen shows its own input bar at the
     * top with 历史搜索 / 搜索建议 directly below it. false = the dock rests at the bottom as `[←] [🔍 搜索…]`.
     */
    var isTyping by mutableStateOf(false)

    fun submit(q: String = query) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        submitted = trimmed
        submitVersion++
        isTyping = false
    }

    /** Leave typing mode without searching: the dock shows the last submitted query again. */
    fun cancelTyping() {
        query = submitted
        isTyping = false
    }

    fun clear() {
        query = ""
        submitted = ""
        clearVersion++
    }
}

/**
 * 圆角基准（对标规范 ~24px）：控件与导航层统一用 [GLASS_CONTROL_RADIUS]，
 * 浮层面板用 [GLASS_PANEL_RADIUS]。卡片/海报等密集内容仍按其自身尺度（CardShape/PosterShape），
 * 不强行统一——正文区域过大的圆角会压缩可读宽度。
 */
val GLASS_CONTROL_RADIUS: Dp = 24.dp
val GLASS_PANEL_RADIUS: Dp = 26.dp

/** Global glass material, switchable live from 我的 → 外观. */
enum class GlassStyle(val label: String) { LIQUID("液态玻璃"), FROSTED("毛玻璃") }

/** Glass blur mode: live liquid glass, frosted-only blur, or no blur at all (pure translucent fill). */
enum class GlassBlurMode(val label: String) { ON("开启"), FROSTED("磨砂模糊"), OFF("完全关闭模糊") }

/** One-shot parameter set applied by a 风格预设 button. */
data class GlassPreset(
    val label: String,
    val strength: Float,        // 玻璃着色不透明度 (0 = densest, 1 = sheerest)
    val bubbleAlpha: Float,     // 卡片/气泡不透明度
    val refraction: Float,      // 折射强度 0..2 (1 = default depth)
    val edgeLens: Float,        // 边缘透镜厚度 share 0..2 (1 = default band)
    val ior: Float,             // 折射率 1.50..2.00
    val dispersion: Float,      // 色散棱镜边 0..1
    // ── P0 optical material parameters (ported from liquid_glass_widgets iOS 26/27 presets) ──
    // Defaults are neutral (identity) so old saved settings / the default preset keep the pre-P0 look.
    val saturation: Float = 1.0f,    // backdrop chroma 0.6..2.4
    val lightAngle: Float = 90f,     // key light direction, degrees (90 = from top)
    val rimShade: Float = 0.0f,      // dark hairline outline 0..1.5
    val rimLight: Float = 0.0f,      // inner specular rim 0..1.5
    val meniscus: Float = 0.0f,      // Beer-Lambert edge absorption 0..1
    val frost: Float = 0.0f,         // frosted cloud mix 0..1
    val faceCurve: Float = 1.0f,     // CoreAnimation tone curve blend 0..1
    val paraxial: Float = 0.0f,      // spherical -> paraxial lens blend 0..1
    val thickness: Float = 1.0f,     // bevel thickness multiplier 0.5..2
    val ambient: Float = 0.0f,       // ambient fill 0..1
    val fresnel: Float = 1.0f,       // Fresnel/specular gain 0..2
)

/** Reactive, SharedPreferences-backed holder for the app-wide [GlassStyle] (default [GlassStyle.LIQUID]). */
object GlassStylePref {
    private const val PREFS = "idj"
    private const val KEY = "ui.glass.style"
    private const val KEY_STRENGTH = "ui.glass.strength"
    private const val KEY_BLUR_MODE = "ui.glass.blurMode"
    private const val KEY_BUBBLE = "ui.glass.bubbleAlpha"
    private const val KEY_REFRACTION = "ui.glass.refraction"
    private const val KEY_EDGE_LENS = "ui.glass.edgeLens"
    private const val KEY_IOR = "ui.glass.ior"
    private const val KEY_DISPERSION = "ui.glass.dispersion"
    private const val KEY_SPREAD = "ui.glass.spreadToAll"
    private const val KEY_REDUCE_TRANSPARENCY = "ui.glass.reduceTransparency"
    private const val KEY_SATURATION = "ui.glass.saturation"
    private const val KEY_LIGHT_ANGLE = "ui.glass.lightAngle"
    private const val KEY_RIM_SHADE = "ui.glass.rimShade"
    private const val KEY_RIM_LIGHT = "ui.glass.rimLight"
    private const val KEY_MENISCUS = "ui.glass.meniscus"
    private const val KEY_FROST = "ui.glass.frost"
    private const val KEY_FACE_CURVE = "ui.glass.faceCurve"
    private const val KEY_PARAXIAL = "ui.glass.paraxial"
    private const val KEY_THICKNESS = "ui.glass.thickness"
    private const val KEY_AMBIENT = "ui.glass.ambient"
    private const val KEY_FRESNEL = "ui.glass.fresnel"
    private const val KEY_OPTICS_VERSION = "ui.glass.opticsVersion"
    private const val KEY_ADVANCED = "ui.glass.advancedExpanded"
    private val prefs by lazy {
        runCatching { app.iduanju.IdjApp.instance.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE) }.getOrNull()
    }

    /** 风格预设 table (duanjuzhijia Liquid Glass panel + liquid_glass_widgets iOS 26/27 presets). */
    val presets = listOf(
        GlassPreset("默认", strength = 0.55f, bubbleAlpha = 0.80f, refraction = 1.0f, edgeLens = 1.0f, ior = 1.65f, dispersion = 0.40f),
        GlassPreset(
            "iOS 26", strength = 0.70f, bubbleAlpha = 0.86f, refraction = 0.9f, edgeLens = 0.85f, ior = 1.58f, dispersion = 0.30f,
            saturation = 1.20f, lightAngle = 90f, rimShade = 0.10f, rimLight = 0.95f, meniscus = 0.20f,
            frost = 0.65f, faceCurve = 0.85f, paraxial = 1.0f, thickness = 1.0f, ambient = 0.12f, fresnel = 0.90f,
        ),
        GlassPreset(
            "iOS 27", strength = 0.68f, bubbleAlpha = 0.86f, refraction = 1.15f, edgeLens = 1.0f, ior = 1.65f, dispersion = 0.12f,
            saturation = 1.25f, lightAngle = 90f, rimShade = 0.78f, rimLight = 1.0f, meniscus = 0.35f,
            frost = 0.55f, faceCurve = 1.0f, paraxial = 1.0f, thickness = 1.05f, ambient = 0.10f, fresnel = 0.85f,
        ),
        GlassPreset(
            "iOS 27 清透", strength = 0.88f, bubbleAlpha = 0.72f, refraction = 1.45f, edgeLens = 1.25f, ior = 1.85f, dispersion = 0.08f,
            saturation = 1.06f, lightAngle = 90f, rimShade = 0.96f, rimLight = 1.0f, meniscus = 0.0f,
            frost = 0.0f, faceCurve = 0.45f, paraxial = 1.0f, thickness = 1.20f, ambient = 0.05f, fresnel = 0.70f,
        ),
        GlassPreset(
            "水晶", strength = 0.90f, bubbleAlpha = 0.72f, refraction = 1.6f, edgeLens = 1.35f, ior = 2.00f, dispersion = 0.75f,
            saturation = 1.45f, lightAngle = 90f, rimShade = 0.65f, rimLight = 1.25f, meniscus = 0.15f,
            frost = 0.10f, faceCurve = 0.85f, paraxial = 0.85f, thickness = 1.25f, ambient = 0.12f, fresnel = 1.20f,
        ),
        GlassPreset(
            "轻柔", strength = 0.42f, bubbleAlpha = 0.90f, refraction = 0.6f, edgeLens = 0.65f, ior = 1.52f, dispersion = 0.18f,
            saturation = 1.05f, lightAngle = 90f, rimShade = 0.18f, rimLight = 0.65f, meniscus = 0.25f,
            frost = 0.45f, faceCurve = 0.65f, paraxial = 0.55f, thickness = 0.85f, ambient = 0.18f, fresnel = 0.80f,
        ),
    )

    init {
        migrateOpticsIfNeeded()
    }

    /** v2 added 11 optical fields; old users had no such keys. Migrate a legacy preset selection atomically. */
    private fun migrateOpticsIfNeeded() {
        val p = prefs ?: return
        if (p.getInt(KEY_OPTICS_VERSION, 0) >= 2) return
        val strength = p.getFloat(KEY_STRENGTH, 0.55f)
        val bubble = p.getFloat(KEY_BUBBLE, 0.80f)
        val refraction = p.getFloat(KEY_REFRACTION, 1.0f)
        val edgeLens = p.getFloat(KEY_EDGE_LENS, 1.0f)
        val ior = p.getFloat(KEY_IOR, 1.65f)
        val dispersion = p.getFloat(KEY_DISPERSION, 0.40f)
        fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.01f
        val matched = presets.firstOrNull {
            near(it.strength, strength) && near(it.bubbleAlpha, bubble) &&
                near(it.refraction, refraction) && near(it.edgeLens, edgeLens) &&
                near(it.ior, ior) && near(it.dispersion, dispersion)
        }
        val e = p.edit()
        if (matched != null) {
            e.putFloat(KEY_SATURATION, matched.saturation)
            e.putFloat(KEY_LIGHT_ANGLE, matched.lightAngle)
            e.putFloat(KEY_RIM_SHADE, matched.rimShade)
            e.putFloat(KEY_RIM_LIGHT, matched.rimLight)
            e.putFloat(KEY_MENISCUS, matched.meniscus)
            e.putFloat(KEY_FROST, matched.frost)
            e.putFloat(KEY_FACE_CURVE, matched.faceCurve)
            e.putFloat(KEY_PARAXIAL, matched.paraxial)
            e.putFloat(KEY_THICKNESS, matched.thickness)
            e.putFloat(KEY_AMBIENT, matched.ambient)
            e.putFloat(KEY_FRESNEL, matched.fresnel)
        }
        e.putInt(KEY_OPTICS_VERSION, 2).apply()
    }

    var style: GlassStyle by mutableStateOf(
        prefs?.getString(KEY, null)?.let { n -> GlassStyle.entries.firstOrNull { it.name == n } } ?: GlassStyle.LIQUID,
    )
        private set

    /** 玻璃模式：开启(实时液态玻璃) / 磨砂模糊 / 完全关闭模糊。OFF 时所有表面退回纯半透明深色底。 */
    var blurMode: GlassBlurMode by mutableStateOf(
        prefs?.getString(KEY_BLUR_MODE, null)?.let { n -> GlassBlurMode.entries.firstOrNull { it.name == n } } ?: GlassBlurMode.ON,
    )
        private set

    /** 扩展至所有界面：把玻璃折射铺到更多菜单、悬浮面板与底部栏。 */
    var spreadToAll: Boolean by mutableStateOf(prefs?.getBoolean(KEY_SPREAD, false) ?: false)
        private set

    /**
     * 降低透明度（无障碍）：开启后所有玻璃表面改成不透明实色，关闭模糊/折射/高光，
     * 保证在强光、低视力、远程投屏等场景下正文与图标始终可读。
     * 与 [blurMode] 的区别：blurMode=OFF 只关模糊、仍保留半透明填充；这里是完全不透明。
     */
    var reduceTransparency: Boolean by mutableStateOf(prefs?.getBoolean(KEY_REDUCE_TRANSPARENCY, false) ?: false)
        private set

    /** 设置页「高级」区块是否展开（持久化，避免每次进设置都要重新点开）。 */
    var advancedExpanded: Boolean by mutableStateOf(prefs?.getBoolean(KEY_ADVANCED, false) ?: false)
        private set

    fun updateAdvancedExpanded(on: Boolean) {
        if (advancedExpanded == on) return
        advancedExpanded = on
        prefs?.edit()?.putBoolean(KEY_ADVANCED, on)?.apply()
    }

    fun updateReduceTransparency(on: Boolean) {
        if (reduceTransparency == on) return
        reduceTransparency = on
        prefs?.edit()?.putBoolean(KEY_REDUCE_TRANSPARENCY, on)?.apply()
    }

    fun update(newStyle: GlassStyle) {
        if (style == newStyle) return
        style = newStyle
        prefs?.edit()?.putString(KEY, newStyle.name)?.apply()
        if (newStyle == GlassStyle.LIQUID && GlassRenderSafety.hardwareBlurDisabled) {
            GlassRenderSafety.resetSafeMode()
        }
    }

    fun updateBlurMode(mode: GlassBlurMode) {
        // 幂等：重复写同一个值不落盘、不触发重组（设置页 SegmentedTabs 的去重在 UI 层，这里兜底）。
        blurMode = mode
        prefs?.edit()?.putString(KEY_BLUR_MODE, mode.name)?.apply()
    }

    fun updateSpread(on: Boolean) {
        spreadToAll = on
        prefs?.edit()?.putBoolean(KEY_SPREAD, on)?.apply()
    }

    /** Apply a preset: overwrites every tuned optical param atomically (style/blur mode untouched). */
    fun applyPreset(p: GlassPreset) {
        val vStrength = p.strength.coerceIn(0f, 1f)
        val vBubble = p.bubbleAlpha.coerceIn(0.4f, 1f)
        val vRefraction = p.refraction.coerceIn(0f, 2f)
        val vEdgeLens = p.edgeLens.coerceIn(0f, 2f)
        val vIor = p.ior.coerceIn(1.5f, 2f)
        val vDispersion = p.dispersion.coerceIn(0f, 1f)
        val vSaturation = p.saturation.coerceIn(0.6f, 2.4f)
        val vLightAngle = p.lightAngle.coerceIn(0f, 360f)
        val vRimShade = p.rimShade.coerceIn(0f, 1.5f)
        val vRimLight = p.rimLight.coerceIn(0f, 1.5f)
        val vMeniscus = p.meniscus.coerceIn(0f, 1f)
        val vFrost = p.frost.coerceIn(0f, 1f)
        val vFaceCurve = p.faceCurve.coerceIn(0f, 1f)
        val vParaxial = p.paraxial.coerceIn(0f, 1f)
        val vThickness = p.thickness.coerceIn(0.5f, 2f)
        val vAmbient = p.ambient.coerceIn(0f, 1f)
        val vFresnel = p.fresnel.coerceIn(0f, 2f)
        strength = vStrength
        bubbleAlpha = vBubble
        refraction = vRefraction
        edgeLens = vEdgeLens
        ior = vIor
        dispersion = vDispersion
        saturation = vSaturation
        lightAngle = vLightAngle
        rimShade = vRimShade
        rimLight = vRimLight
        meniscus = vMeniscus
        frost = vFrost
        faceCurve = vFaceCurve
        paraxial = vParaxial
        thickness = vThickness
        ambient = vAmbient
        fresnel = vFresnel
        prefs?.edit()
            ?.putFloat(KEY_STRENGTH, vStrength)
            ?.putFloat(KEY_BUBBLE, vBubble)
            ?.putFloat(KEY_REFRACTION, vRefraction)
            ?.putFloat(KEY_EDGE_LENS, vEdgeLens)
            ?.putFloat(KEY_IOR, vIor)
            ?.putFloat(KEY_DISPERSION, vDispersion)
            ?.putFloat(KEY_SATURATION, vSaturation)
            ?.putFloat(KEY_LIGHT_ANGLE, vLightAngle)
            ?.putFloat(KEY_RIM_SHADE, vRimShade)
            ?.putFloat(KEY_RIM_LIGHT, vRimLight)
            ?.putFloat(KEY_MENISCUS, vMeniscus)
            ?.putFloat(KEY_FROST, vFrost)
            ?.putFloat(KEY_FACE_CURVE, vFaceCurve)
            ?.putFloat(KEY_PARAXIAL, vParaxial)
            ?.putFloat(KEY_THICKNESS, vThickness)
            ?.putFloat(KEY_AMBIENT, vAmbient)
            ?.putFloat(KEY_FRESNEL, vFresnel)
            ?.apply()
    }

    fun reset() = applyPreset(presets.first())

    /** 当前参数是否等于某个预设（0.01 容差），供面板显示「当前预设」。只读，不改任何状态。 */
    fun matches(p: GlassPreset): Boolean =
        kotlin.math.abs(strength - p.strength) < 0.01f &&
            kotlin.math.abs(bubbleAlpha - p.bubbleAlpha) < 0.01f &&
            kotlin.math.abs(refraction - p.refraction) < 0.01f &&
            kotlin.math.abs(edgeLens - p.edgeLens) < 0.01f &&
            kotlin.math.abs(ior - p.ior) < 0.01f &&
            kotlin.math.abs(dispersion - p.dispersion) < 0.01f &&
            kotlin.math.abs(saturation - p.saturation) < 0.01f &&
            kotlin.math.abs(lightAngle - p.lightAngle) < 0.5f &&
            kotlin.math.abs(rimShade - p.rimShade) < 0.01f &&
            kotlin.math.abs(rimLight - p.rimLight) < 0.01f &&
            kotlin.math.abs(meniscus - p.meniscus) < 0.01f &&
            kotlin.math.abs(frost - p.frost) < 0.01f &&
            kotlin.math.abs(faceCurve - p.faceCurve) < 0.01f &&
            kotlin.math.abs(paraxial - p.paraxial) < 0.01f &&
            kotlin.math.abs(thickness - p.thickness) < 0.01f &&
            kotlin.math.abs(ambient - p.ambient) < 0.01f &&
            kotlin.math.abs(fresnel - p.fresnel) < 0.01f

    /**
     * LIQUID 通透度 0..1 (我的 → 外观): 0 = densest tint / most readable, 1 = crystal-clear glass with the strongest lens
     * refraction. Every LIQUID surface and capsule interpolates continuously from it.
     */
    var strength: Float by mutableFloatStateOf(prefs?.getFloat(KEY_STRENGTH, 0.55f)?.coerceIn(0f, 1f) ?: 0.55f)
        private set

    fun updateStrength(v: Float) {
        val c = v.coerceIn(0f, 1f)
        strength = c
        prefs?.edit()?.putFloat(KEY_STRENGTH, c)?.apply()
    }

    /** 卡片/气泡不透明度 0..1 — overlay surfaces (sheets/dialogs/menus) pick it up. */
    var bubbleAlpha: Float by mutableFloatStateOf(prefs?.getFloat(KEY_BUBBLE, 0.80f)?.coerceIn(0.4f, 1f) ?: 0.80f)
        private set

    fun updateBubbleAlpha(v: Float) {
        val c = v.coerceIn(0.4f, 1f)
        bubbleAlpha = c
        prefs?.edit()?.putFloat(KEY_BUBBLE, c)?.apply()
    }

    /** 折射强度 0..2 — multiplies the AGSL rim depth (1 = engine default). */
    var refraction: Float by mutableFloatStateOf(prefs?.getFloat(KEY_REFRACTION, 1f)?.coerceIn(0f, 2f) ?: 1f)
        private set

    fun updateRefraction(v: Float) {
        val c = v.coerceIn(0f, 2f)
        refraction = c
        prefs?.edit()?.putFloat(KEY_REFRACTION, c)?.apply()
    }

    /** 边缘透镜厚度 0..2 — scales the refraction band (1 = engine default). */
    var edgeLens: Float by mutableFloatStateOf(prefs?.getFloat(KEY_EDGE_LENS, 1f)?.coerceIn(0f, 2f) ?: 1f)
        private set

    fun updateEdgeLens(v: Float) {
        val c = v.coerceIn(0f, 2f)
        edgeLens = c
        prefs?.edit()?.putFloat(KEY_EDGE_LENS, c)?.apply()
    }

    /** 折射率 1.50..2.00 — IOR drives how far the rim bends the backdrop. */
    var ior: Float by mutableFloatStateOf(prefs?.getFloat(KEY_IOR, 1.65f)?.coerceIn(1.5f, 2f) ?: 1.65f)
        private set

    fun updateIor(v: Float) {
        val c = v.coerceIn(1.5f, 2f)
        ior = c
        prefs?.edit()?.putFloat(KEY_IOR, c)?.apply()
    }

    /** 色散棱镜边 0..1 — RGB channel separation at the rim. */
    var dispersion: Float by mutableFloatStateOf(prefs?.getFloat(KEY_DISPERSION, 0.40f)?.coerceIn(0f, 1f) ?: 0.40f)
        private set

    fun updateDispersion(v: Float) {
        val c = v.coerceIn(0f, 1f)
        dispersion = c
        prefs?.edit()?.putFloat(KEY_DISPERSION, c)?.apply()
    }

    // ── P0 optical material params ──────────────────────────────────────────

    /** Backdrop chroma multiplier 0.6..2.4 (Rec.709 saturation). */
    var saturation: Float by mutableFloatStateOf(prefs?.getFloat(KEY_SATURATION, 1.0f)?.coerceIn(0.6f, 2.4f) ?: 1.0f)
        private set

    fun updateSaturation(v: Float) {
        val c = v.coerceIn(0.6f, 2.4f); saturation = c; prefs?.edit()?.putFloat(KEY_SATURATION, c)?.apply()
    }

    /** Key light direction in degrees (90 = top). */
    var lightAngle: Float by mutableFloatStateOf(prefs?.getFloat(KEY_LIGHT_ANGLE, 90f)?.coerceIn(0f, 360f) ?: 90f)
        private set

    fun updateLightAngle(v: Float) {
        val c = v.coerceIn(0f, 360f); lightAngle = c; prefs?.edit()?.putFloat(KEY_LIGHT_ANGLE, c)?.apply()
    }

    /** Dark hairline outline 0..1.5. */
    var rimShade: Float by mutableFloatStateOf(prefs?.getFloat(KEY_RIM_SHADE, 0.0f)?.coerceIn(0f, 1.5f) ?: 0.0f)
        private set

    fun updateRimShade(v: Float) {
        val c = v.coerceIn(0f, 1.5f); rimShade = c; prefs?.edit()?.putFloat(KEY_RIM_SHADE, c)?.apply()
    }

    /** Inner specular rim 0..1.5. */
    var rimLight: Float by mutableFloatStateOf(prefs?.getFloat(KEY_RIM_LIGHT, 0.0f)?.coerceIn(0f, 1.5f) ?: 0.0f)
        private set

    fun updateRimLight(v: Float) {
        val c = v.coerceIn(0f, 1.5f); rimLight = c; prefs?.edit()?.putFloat(KEY_RIM_LIGHT, c)?.apply()
    }

    /** Beer-Lambert edge absorption 0..1. */
    var meniscus: Float by mutableFloatStateOf(prefs?.getFloat(KEY_MENISCUS, 0.0f)?.coerceIn(0f, 1f) ?: 0.0f)
        private set

    fun updateMeniscus(v: Float) {
        val c = v.coerceIn(0f, 1f); meniscus = c; prefs?.edit()?.putFloat(KEY_MENISCUS, c)?.apply()
    }

    /** Frosted cloud mix 0..1. */
    var frost: Float by mutableFloatStateOf(prefs?.getFloat(KEY_FROST, 0.0f)?.coerceIn(0f, 1f) ?: 0.0f)
        private set

    fun updateFrost(v: Float) {
        val c = v.coerceIn(0f, 1f); frost = c; prefs?.edit()?.putFloat(KEY_FROST, c)?.apply()
    }

    /** CoreAnimation face tone curve blend 0..1. */
    var faceCurve: Float by mutableFloatStateOf(prefs?.getFloat(KEY_FACE_CURVE, 1.0f)?.coerceIn(0f, 1f) ?: 1.0f)
        private set

    fun updateFaceCurve(v: Float) {
        val c = v.coerceIn(0f, 1f); faceCurve = c; prefs?.edit()?.putFloat(KEY_FACE_CURVE, c)?.apply()
    }

    /** Spherical -> paraxial lens blend 0..1. */
    var paraxial: Float by mutableFloatStateOf(prefs?.getFloat(KEY_PARAXIAL, 0.0f)?.coerceIn(0f, 1f) ?: 0.0f)
        private set

    fun updateParaxial(v: Float) {
        val c = v.coerceIn(0f, 1f); paraxial = c; prefs?.edit()?.putFloat(KEY_PARAXIAL, c)?.apply()
    }

    /** Bevel thickness multiplier 0.5..2. */
    var thickness: Float by mutableFloatStateOf(prefs?.getFloat(KEY_THICKNESS, 1.0f)?.coerceIn(0.5f, 2f) ?: 1.0f)
        private set

    fun updateThickness(v: Float) {
        val c = v.coerceIn(0.5f, 2f); thickness = c; prefs?.edit()?.putFloat(KEY_THICKNESS, c)?.apply()
    }

    /** Ambient fill 0..1. */
    var ambient: Float by mutableFloatStateOf(prefs?.getFloat(KEY_AMBIENT, 0.0f)?.coerceIn(0f, 1f) ?: 0.0f)
        private set

    fun updateAmbient(v: Float) {
        val c = v.coerceIn(0f, 1f); ambient = c; prefs?.edit()?.putFloat(KEY_AMBIENT, c)?.apply()
    }

    /** Fresnel/specular gain 0..2. */
    var fresnel: Float by mutableFloatStateOf(prefs?.getFloat(KEY_FRESNEL, 1.0f)?.coerceIn(0f, 2f) ?: 1.0f)
        private set

    fun updateFresnel(v: Float) {
        val c = v.coerceIn(0f, 2f); fresnel = c; prefs?.edit()?.putFloat(KEY_FRESNEL, c)?.apply()
    }
}

/** 把 [top] 按 [amount] 压到不透明的 [base] 上，结果 alpha 恒为 1（无障碍「降低透明度」用）。 */
internal fun blendOpaque(top: Color, base: Color, amount: Float): Color {
    val a = amount.coerceIn(0f, 1f)
    return Color(
        red = base.red + (top.red - base.red) * a,
        green = base.green + (top.green - base.green) * a,
        blue = base.blue + (top.blue - base.blue) * a,
        alpha = 1f,
    )
}

/** Linear blend from the 不透明 end ([low], strength 0) to the 通透 end ([high], strength 1). */
private fun glassLerp(low: Float, high: Float, s: Float) = low + (high - low) * s

/** Opacity multiplier for LIQUID capsule fills: 1 at the default 72 %, denser below, sheerer above. */
private fun liquidFillScale(s: Float) = 1f + (0.72f - s) * 1.25f

/**
 * The single glass material of the app, driven by [GlassStylePref] and [LiquidGlassEngine].
 *
 * - [backdrop] != null on API 33+ in [GlassStyle.LIQUID]: real-time AGSL Liquid Glass with
 *   1/4-res downsampled blur atlas, adaptive control/panel optics, outward edge refraction,
 *   inward rim bending, and specular rim highlight.
 * - Otherwise (API <= 32, null backdrop, or [GlassStyle.FROSTED]): clean frosted/translucent
 *   surface matching the selected style without crashing.
 */
@Composable
fun Modifier.glassSurface(
    shape: CornerBasedShape,
    backdrop: GlassBackdropState? = null,
    dark: Boolean = IdjThemeColors.dark,
    base: Color = if (dark == IdjThemeColors.dark) IdjThemeColors.surface else Color(0xFF16161C),
    shadowRadius: Dp = 18.dp,
    activeOverlay: Color = Color.Transparent,
    fallbackAlpha: Float = 0.90f,
    highlightAlpha: Float = 0.50f,
    veil: Float = 0f,
): Modifier = this.liquidGlass(
    backdrop = backdrop,
    shape = shape,
    dark = dark,
    activeOverlay = activeOverlay,
    shadow = shadowRadius > 0.dp,
    shadowRadius = shadowRadius,
    strength = GlassStylePref.strength,
    veil = veil,
    fallbackBase = base,
    fallbackAlpha = fallbackAlpha,
)

/** Tint floor of the tab bar and the rail. */
@Composable
fun dockVeil(): Float = if (IdjThemeColors.dark) 0.50f else 0.62f

/** Unselected tab: stronger than secondary, as pictures move under the glass. */
@Composable
fun dockLabel(): Color = IdjThemeColors.text.copy(alpha = 0.76f)

/**
 * Top->bottom specular rim of a Liquid Glass capsule. With [accent] the rim glows in that colour (selected chips).
 * Light mode fades into a faint dark hairline so a white rim still reads on a light page.
 */
fun liquidRimBrush(dark: Boolean, accent: Color? = null): Brush = when {
    accent != null -> Brush.verticalGradient(listOf(accent.copy(alpha = 0.65f), accent.copy(alpha = 0.25f)))
    dark -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f)))
    else -> Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.05f)))
}

/** Liquid-lens specular sheen: subtle top highlight -> clear centre. */
fun liquidSheenBrush(dark: Boolean, strong: Boolean = false): Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = if (dark) (if (strong) 0.08f else 0.04f) else (if (strong) 0.22f else 0.12f)),
    0.45f to Color.Transparent,
)

/**
 * Inner capsule material (chips, option pills, segment thumbs, tab indicators) driven by [GlassStylePref], so the
 * capsules inside a glass surface always match it.
 *
 * - LIQUID: sheer glass fill + specular sheen + 0.8 dp top->bottom specular rim; [selected] adds an accent tint and a
 *   glowing accent rim, or with [neutralSelected] a bright white glass thumb (segmented control / tab pill).
 * - FROSTED: high-readability frosted fill + 0.7 dp matte hairline (accent-tinted when [selected]).
 */
@Composable
fun Modifier.glassPill(
    shape: Shape,
    selected: Boolean = false,
    dark: Boolean = IdjThemeColors.dark,
    accent: Color = IdjThemeColors.accent,
    neutralSelected: Boolean = false,
): Modifier {
    val liquid = GlassStylePref.style == GlassStyle.LIQUID
    // 降低透明度：胶囊也改为不透明实色（保留选中态区分，只去掉透明与高光）。
    if (GlassStylePref.reduceTransparency) {
        val fill = when {
            selected && neutralSelected -> if (dark) Color(0xFF33353E) else Color.White
            // 选中态用不透明实色（按主题把 accent 压到实底上），不能留 alpha，否则仍会透出后方内容。
            selected -> if (dark) blendOpaque(accent, Color(0xFF24252D), 0.42f) else blendOpaque(accent, Color.White, 0.18f)
            else -> if (dark) Color(0xFF24252D) else Color(0xFFF1F2F4)
        }
        val line = when {
            selected && !neutralSelected -> accent.copy(alpha = 0.60f)
            dark -> Color.White.copy(alpha = 0.14f)
            else -> Color.Black.copy(alpha = 0.10f)
        }
        return this.clip(shape).background(fill).border(0.7.dp, line, shape)
    }
    return if (liquid) {
        val k = liquidFillScale(GlassStylePref.strength)
        val fill = when {
            selected && neutralSelected -> Color.White.copy(alpha = ((if (dark) 0.17f else 0.70f) * k).coerceAtMost(0.95f))
            selected -> accent.copy(alpha = ((if (dark) 0.24f else 0.16f) * k).coerceAtMost(0.60f))
            else -> Color.White.copy(alpha = ((if (dark) 0.06f else 0.40f) * k).coerceAtMost(0.85f))
        }
        this
            .clip(shape)
            .background(fill)
            .background(liquidSheenBrush(dark, strong = selected))
            .border(0.8.dp, liquidRimBrush(dark, if (selected && !neutralSelected) accent else null), shape)
    } else {
        val fill = when {
            selected && neutralSelected -> if (dark) Color(0xFF33353E).copy(alpha = 0.94f) else Color.White
            selected -> accent.copy(alpha = if (dark) 0.22f else 0.14f)
            else -> if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.05f)
        }
        val line = when {
            selected && !neutralSelected -> accent.copy(alpha = 0.55f)
            dark -> Color.White.copy(alpha = 0.10f)
            else -> Color.Black.copy(alpha = 0.07f)
        }
        this.clip(shape).background(fill).border(0.7.dp, line, shape)
    }
}

/** Round glass / sketch-rimmed icon button (back / favourite / more). */
@Composable
fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdropState? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    dark: Boolean = IdjThemeColors.dark,
    tint: Color = if (dark) Color.White else IdjThemeColors.text,
    fallbackAlpha: Float = 0.55f,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val onMedia = (dark && !IdjThemeColors.dark) || fallbackAlpha < 0.45f
    val useLiveGlass = backdrop != null &&
        GlassRenderSafety.canUseBackdropBlur
    val surfaceMod = if (useLiveGlass) {
        Modifier.liquidGlass(
            backdrop = backdrop,
            shape = CircleShape,
            dark = dark,
            shadow = true,
            shadowRadius = 10.dp,
            fallbackAlpha = fallbackAlpha,
        )
    } else {
        Modifier.ymControlSurface(shape = CircleShape, onMedia = onMedia, floating = true)
    }
    Box(
        modifier
            .size(size)
            .then(surfaceMod)
            .pressClick(0.92f, enabled = enabled, label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun GlassCapsule(
    modifier: Modifier = Modifier,
    backdrop: GlassBackdropState? = null,
    contentPadding: PaddingValues = PaddingValues(6.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .glassSurface(shape = PillShape, backdrop = backdrop, shadowRadius = 18.dp)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun GlassTabBar(
    selected: Int,
    items: List<Pair<String, @Composable (Boolean) -> Unit>>,
    onSelect: (Int) -> Unit,
    backdrop: GlassBackdropState? = null,
    modifier: Modifier = Modifier,
    searchSelected: Boolean = false,
    onSearch: (() -> Unit)? = null,
    searchIcon: (@Composable (Boolean) -> Unit)? = null,
    searchDockState: SearchDockState? = null,
    onCloseSearch: () -> Unit = {},
    minimized: Boolean = false,
    bottomAccessory: (@Composable () -> Unit)? = null,
    trailingButton: (@Composable () -> Unit)? = null,
) {
    val c = IdjThemeColors
    val liquid = GlassStylePref.style == GlassStyle.LIQUID
    val reduceMotion = LocalReduceMotion.current
    val focusManager = LocalFocusManager.current
    val hasSearch = onSearch != null && searchIcon != null
    val morph by animateFloatAsState(
        targetValue = if (hasSearch && searchSelected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "dockMorph",
    )
    val minimize by animateFloatAsState(
        targetValue = if (minimized && !reduceMotion) 1f else 0f,
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "dockMinimize",
    )
    var dragIndex by remember { mutableIntStateOf(-1) }

    // The morphed dock never grabs focus / pops the keyboard by itself; tapping its capsule enters typing mode.
    LaunchedEffect(searchSelected) { if (!searchSelected) focusManager.clearFocus() }

    val dense = items.size >= 6
    val latestSelected by rememberUpdatedState(selected)
    val latestOnSelect by rememberUpdatedState(onSelect)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (bottomAccessory != null) {
            Box(Modifier.padding(bottom = 8.dp)) { bottomAccessory() }
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = if (dense) 10.dp else 16.dp),
        ) {
            val gap = 10.dp
            val circleSize = 58.dp
            val totalW = maxWidth
            val trailingW = if (trailingButton != null) gap + circleSize else 0.dp
            val expandedW = if (hasSearch) (totalW - gap - circleSize - trailingW).coerceAtLeast(circleSize)
                else (totalW - trailingW).coerceAtLeast(circleSize)
            val t = morph.coerceIn(0f, 1f)
            val leftW = if (hasSearch) lerp(expandedW, circleSize, t) else expandedW
            val rightW = lerp(circleSize, expandedW, t)

            Row(
                Modifier.fillMaxWidth().graphicsLayer {
                    if (!reduceMotion) {
                        val m = minimize.coerceIn(0f, 1f)
                        scaleX = 1f - 0.10f * m
                        scaleY = 1f - 0.22f * m
                        translationY = 12f * m
                        alpha = 1f - 0.10f * m
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                // Left Liquid Glass Capsule: navigation tabs (t -> 0) morphing into circular Back button (t -> 1)
                Box(
                    Modifier
                        .width(leftW)
                        .height(circleSize)
                        .glassSurface(shape = PillShape, backdrop = backdrop, shadowRadius = 18.dp)
                        .then(
                            if (searchSelected) {
                                Modifier.clickable {
                                    focusManager.clearFocus()
                                    onCloseSearch()
                                }.semantics { contentDescription = "关闭搜索" }
                            } else {
                                Modifier
                            },
                        )
                        .padding(if (t < 0.5f) (if (dense) 4.dp else 5.dp) else 0.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (t < 0.5f) {
                        val tabsAlpha = (1f - t * 2f).coerceIn(0f, 1f)
                        var tabsWidthPx by remember { mutableFloatStateOf(1f) }
                        Row(
                            Modifier.fillMaxSize()
                                .onSizeChanged { tabsWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                                .graphicsLayer { alpha = tabsAlpha }
                                .pointerInput(items.size, tabsWidthPx) {
                                    if (items.size <= 1) return@pointerInput
                                    detectHorizontalDragGestures(
                                        onDragStart = { pos ->
                                            dragIndex = (pos.x / tabsWidthPx * items.size).toInt().coerceIn(0, items.size - 1)
                                        },
                                        onHorizontalDrag = { change, _ ->
                                            change.consume()
                                            dragIndex = (change.position.x / tabsWidthPx * items.size).toInt().coerceIn(0, items.size - 1)
                                        },
                                        onDragEnd = {
                                            val target = dragIndex
                                            dragIndex = -1
                                            if (target >= 0 && target != latestSelected) latestOnSelect(target)
                                        },
                                        onDragCancel = { dragIndex = -1 },
                                    )
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val activeIndex = if (dragIndex >= 0) dragIndex else selected
                            items.forEachIndexed { i, (label, icon) ->
                                val on = i == activeIndex && !searchSelected
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .then(
                                            when {
                                                // glossy refractive liquid pill: live clear selection lens or specular rim gradient
                                                on && liquid && backdrop != null -> Modifier.glassSelectionLens(backdrop = backdrop, shape = PillShape)
                                                on && liquid -> Modifier.glassPill(PillShape, selected = true, neutralSelected = true)
                                                on -> Modifier.clip(PillShape).background(if (c.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f))
                                                else -> Modifier.clip(PillShape)
                                            },
                                        )
                                        .clickable { onSelect(i) }
                                        // U19：iOS RootTabView 以 tab 标题作 accessibilityLabel + isSelected。
                                        .semantics { contentDescription = label; this.selected = on },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.then(
                                            if (on && liquid && !reduceMotion) {
                                                Modifier.glassLensWarp(cornerRadius = 20.dp, displacement = 3.dp, bevel = 8.dp)
                                            } else Modifier,
                                        ),
                                    ) {
                                        icon(on)
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            label,
                                            color = if (on) c.text else c.secondary,
                                            fontSize = if (dense) 10.sp else 11.sp,
                                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.graphicsLayer { alpha = (1f - minimize).coerceIn(0f, 1f) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val backAlpha = ((t - 0.5f) * 2f).coerceIn(0f, 1f)
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                            tint = c.text,
                            modifier = Modifier.size(22.dp).graphicsLayer { alpha = backAlpha },
                        )
                    }
                }

                // Right Liquid Glass Capsule: circular Search button (t -> 0) morphing into full Liquid Glass Search Input Bar (t -> 1)
                if (hasSearch) {
                    val searchQuery = searchDockState?.query.orEmpty()
                    Box(
                        Modifier
                            .width(rightW)
                            .height(circleSize)
                            .glassSurface(shape = PillShape, backdrop = backdrop, shadowRadius = 18.dp, activeOverlay = if (searchSelected) c.accent.copy(alpha = if (c.dark) 0.06f else 0.04f) else Color.Transparent)
                            .clickable {
                                if (!searchSelected) onSearch?.invoke() else searchDockState?.isTyping = true
                            }
                            // U19：iOS NavSearchButton accessibilityLabel "搜索"。
                            .semantics { contentDescription = "搜索" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (t < 0.38f && !searchSelected) {
                            val iconAlpha = (1f - t / 0.38f).coerceIn(0f, 1f)
                            Box(Modifier.graphicsLayer { alpha = iconAlpha }, contentAlignment = Alignment.Center) {
                                searchIcon?.invoke(false)
                            }
                        } else {
                            val fieldAlpha = ((t - 0.25f) / 0.75f).coerceIn(0f, 1f)
                            Row(
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp)
                                    .graphicsLayer { alpha = fieldAlpha },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Search,
                                    contentDescription = "搜索",
                                    tint = c.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                // At rest the dock is a tap target, not a text field: tapping it opens the top input bar.
                                Text(
                                    searchQuery.ifEmpty { "搜索短剧 / 演员 / 频道…" },
                                    color = if (searchQuery.isEmpty()) c.secondary else c.text,
                                    fontSize = 15.sp,
                                    fontWeight = if (searchQuery.isEmpty()) FontWeight.Normal else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (searchQuery.isNotEmpty()) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Filled.Cancel,
                                        contentDescription = "清除",
                                        tint = c.secondary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clickable { searchDockState?.clear() },
                                    )
                                }
                            }
                        }
                    }
                }
                if (trailingButton != null) {
                    Box(Modifier.size(circleSize), contentAlignment = Alignment.Center) { trailingButton() }
                }
            }
        }
        }
    }
}

/**
 * Vertical floating 72 dp Liquid Glass navigation rail for Expanded tablet / desktop widths (>= 840dp).
 *
 * 72 dp slot = 8 dp gutters + a 56 dp glass pill column + independent 48 dp circular search button at top.
 */
@Composable
fun GlassNavigationRail(
    selected: Int,
    items: List<Pair<String, @Composable (Boolean) -> Unit>>,
    onSelect: (Int) -> Unit,
    backdrop: GlassBackdropState? = null,
    modifier: Modifier = Modifier,
    searchSelected: Boolean = false,
    onSearch: (() -> Unit)? = null,
    searchIcon: (@Composable (Boolean) -> Unit)? = null,
) {
    val c = IdjThemeColors
    val effectiveBackdrop = backdrop ?: LocalGlassBackdrop.current
    Column(
        modifier
            .width(72.dp)
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 10.dp, bottom = 14.dp, start = 12.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (onSearch != null && searchIcon != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .testTag("home.search")
                    .ymDockSurface(CircleShape, shadowElevation = 12.dp, backdrop = effectiveBackdrop)
                    .pressClick(0.94f, label = "搜索", onClick = onSearch),
                contentAlignment = Alignment.Center,
            ) {
                searchIcon(searchSelected)
            }
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier
                .width(56.dp)
                .ymDockSurface(RoundedCornerShape(30.dp), shadowElevation = 14.dp, backdrop = effectiveBackdrop)
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected && !searchSelected
                val pill by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 520f), label = "railPill")
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelect(i) }
                        // U19：与 GlassTabBar 的 tab 同款文案（iOS RootTabView 以标题作 label）。
                        .semantics { contentDescription = label; this.selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(42.dp, 28.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .graphicsLayer { scaleX = 0.6f + 0.4f * pill; alpha = pill }
                                .clip(PillShape)
                                .background(if (c.dark) Color.White.copy(alpha = 0.11f) else Color.Black.copy(alpha = 0.08f)),
                        )
                        icon(on)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        color = if (on) c.accent else c.text.copy(alpha = 0.62f),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (onSearch != null) Spacer(Modifier.height(48.dp))
    }
}

@Composable
fun GlassChip(title: String, selected: Boolean, onClick: () -> Unit) {
    val c = IdjThemeColors
    Box(
        Modifier
            .clip(PillShape)
            .background(if (selected) c.text else c.glass)
            .then(if (selected) Modifier.border(0.9.dp, c.accent.copy(alpha = 0.55f), PillShape) else Modifier.dashedCapsuleBorder(c.hairline, width = 0.9.dp, dash = 4.5.dp, gap = 3.5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            title,
            color = if (selected) c.bg else c.text.copy(alpha = 0.82f),
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

fun posterBadge(total: Int, updated: Int = 0): String = when {
    total > 0 && updated > 0 && updated < total -> "更新至${updated}集"
    total > 0 -> "全${total}集"
    updated > 0 -> "更新至${updated}集"
    else -> ""
}

val PosterShape = RoundedCornerShape(10.dp)
val CardShape = RoundedCornerShape(16.dp)
