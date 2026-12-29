package app.iduanju.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.components.GlassBlurMode
import app.iduanju.ui.components.GlassSlider
import app.iduanju.ui.components.GlassStyle
import app.iduanju.ui.components.GlassStylePref
import app.iduanju.ui.components.GlassSwitch
import app.iduanju.ui.components.GlassToast
import app.iduanju.ui.components.DS
import app.iduanju.ui.components.OptionChip
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.theme.DarkBg
import app.iduanju.ui.theme.DarkBgPref
import app.iduanju.ui.theme.IdjThemeColors
import kotlin.math.roundToInt

/**
 * Liquid Glass 主题设置面板 (我的 → 外观)。展示与调节 GlassStylePref 的全部参数：
 * 玻璃模式 / 风格预设 / 五个滑块 / 扩展至所有界面 / OLED 纯黑背景。全部实时生效并持久化。
 * UI 参考短剧之家的设置面板：深色半透明、大圆角、1px 高光描边、细分割线。
 */
@Composable
internal fun GlassThemePanel() {
    val c = IdjThemeColors
    val p = GlassStylePref
    val shape = RoundedCornerShape(22.dp)
    // 默认折叠：面板原来把 4 组 chip + 7 个滑块一次性铺开，要滚很久才能看到底部项。
    // 收起后只留标题 + 当前参数摘要，点标题行展开。
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(c.sheet.copy(alpha = 0.92f))
            .border(1.dp, if (c.dark) Color.White.copy(0.10f) else Color.Black.copy(0.07f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ── 顶部标题栏：水滴图标 + 标题 + 当前参数摘要 + 展开箭头（整行可点） ──
        Row(
            Modifier.fillMaxWidth()
                .pressClick(0.99f, label = if (expanded) "收起 Liquid Glass 设置" else "展开 Liquid Glass 设置") { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(c.accentSoft), contentAlignment = Alignment.Center,
            ) { WaterDropGlyph(c.accent, Modifier.size(19.dp)) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Liquid Glass", color = c.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (!expanded) {
                    // 收起时给一行摘要，让用户知道当前是什么档位，而不用展开找。
                    // 窄屏下 refraction 可到 200%，必须允许省略号，否则会被硬切。
                    Text(
                        "折射 ${(p.refraction * 100).roundToInt()}% · 色散 ${(p.dispersion * 100).roundToInt()}% · 着色 ${(p.strength * 100).roundToInt()}%",
                        color = c.secondary, fontSize = 11.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            ResetCapsule {
                // 重置要覆盖同一面板里的全部项，否则「玻璃模式 / 深色背景」看起来没被重置。
                p.reset()
                p.updateBlurMode(GlassBlurMode.ON)
                DarkBgPref.update(DarkBg.DEFAULT)
                // 收起态下摘要只显示 3 个数值、看不到 blurMode 与深色背景，给一句提示以免以为没反应。
                if (!expanded) GlassToast.show("已恢复默认玻璃参数")
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier.size(20.dp),
            )
        }

        // 收起时只保留标题栏。
        if (!expanded) return@Column
        PanelHairline()

        // ── 玻璃模式 ──
        PanelSection(title = "玻璃模式", note = "控制 Liquid Glass、磨砂模糊或完全关闭模糊效果 (Android 13+ 支持实时折射；低版本自动降级)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassBlurMode.entries.forEach { m ->
                    OptionChip(m.label, p.blurMode == m, minHeight = 34.dp) { p.updateBlurMode(m) }
                }
            }
        }
        PanelHairline()

        // ── 风格预设 ──
        PanelSection(title = "风格预设", note = "一键应用整组参数；滑块会同步到预设值") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                p.presets.forEach { preset ->
                    OptionChip(preset.label, p.matches(preset), minHeight = 34.dp) { p.applyPreset(preset) }
                }
            }
        }
        PanelHairline()

        val blurLive = p.blurMode != GlassBlurMode.OFF && p.style == GlassStyle.LIQUID

        // ── 玻璃着色不透明度 (strength) ──
        PanelSlider(
            title = "玻璃着色不透明度",
            note = "数值越低，栏位越通透，折射效果越明显",
            value = p.strength, valueText = "${(p.strength * 100).roundToInt()}%",
        ) { p.updateStrength(it) }
        PanelHairline()

        // ── 卡片/气泡不透明度 ──
        PanelSlider(
            title = "卡片/气泡不透明度",
            note = "使弹窗、菜单与卡片半透明，让背景画面透出来",
            value = p.bubbleAlpha, valueText = "${(p.bubbleAlpha * 100).roundToInt()}%",
            range = 0.4f..1f,
        ) { p.updateBubbleAlpha(it) }
        PanelHairline()

        if (blurLive) {
            // ── 折射强度 ──
            PanelSlider(
                title = "折射强度",
                note = "玻璃透镜内背景画面弯曲的强度",
                value = p.refraction, valueText = "${(p.refraction * 100).roundToInt()}%",
                range = 0f..2f,
            ) { p.updateRefraction(it) }
            PanelHairline()

            // ── 边缘透镜厚度 ──
            PanelSlider(
                title = "边缘透镜厚度",
                note = "胶囊边缘弯曲光学边框的宽度",
                value = p.edgeLens, valueText = "${(p.edgeLens * 100).roundToInt()}%",
                range = 0f..2f,
            ) { p.updateEdgeLens(it) }
            PanelHairline()

            // ── 折射率 ──
            PanelSlider(
                title = "折射率",
                note = "光学折射比例 (1.50x = 玻璃, 2.00x = 水晶)",
                value = p.ior, valueText = "${"%.2f".format(p.ior)}x",
                range = 1.5f..2f,
            ) { p.updateIor(it) }
            PanelHairline()

            // ── 色散棱镜边 ──
            PanelSlider(
                title = "色散棱镜边",
                note = "分离边缘 RGB 通道，呈现棱镜彩虹折射光晕",
                value = p.dispersion, valueText = "${(p.dispersion * 100).roundToInt()}%",
            ) { p.updateDispersion(it) }
            PanelHairline()

            // ── 光学材质（P0: liquid_glass_widgets iOS 26/27 材质参数） ──
            PanelSlider(
                title = "饱和度",
                note = "透出背景的色彩浓度 (Rec.709 色度保持)",
                value = p.saturation, valueText = "${"%.2f".format(p.saturation)}x",
                range = 0.6f..2.4f,
            ) { p.updateSaturation(it) }
            PanelHairline()

            PanelSlider(
                title = "边缘描边",
                note = "玻璃外沿的暗色发丝线强度",
                value = p.rimShade, valueText = "${(p.rimShade * 100).roundToInt()}%",
                range = 0f..1.5f,
            ) { p.updateRimShade(it) }
            PanelHairline()

            PanelSlider(
                title = "边缘高光",
                note = "内沿镜面高光与 Fresnel 亮度",
                value = p.rimLight, valueText = "${(p.rimLight * 100).roundToInt()}%",
                range = 0f..1.5f,
            ) { p.updateRimLight(it) }
            PanelHairline()

            PanelSlider(
                title = "暗边吸收",
                note = "Beer-Lambert 边缘厚度暗化 (meniscus)",
                value = p.meniscus, valueText = "${(p.meniscus * 100).roundToInt()}%",
            ) { p.updateMeniscus(it) }
            PanelHairline()

            PanelSlider(
                title = "磨砂云雾",
                note = "半透明磨砂云雾混合比例",
                value = p.frost, valueText = "${(p.frost * 100).roundToInt()}%",
            ) { p.updateFrost(it) }
            PanelHairline()

            PanelSlider(
                title = "曲面透镜",
                note = "0 = 球面折射, 100% = 近轴 (paraxial) 透镜",
                value = p.paraxial, valueText = "${(p.paraxial * 100).roundToInt()}%",
            ) { p.updateParaxial(it) }
            PanelHairline()

            PanelSlider(
                title = "色调曲线",
                note = "CoreAnimation 玻璃面色调映射强度",
                value = p.faceCurve, valueText = "${(p.faceCurve * 100).roundToInt()}%",
            ) { p.updateFaceCurve(it) }
            PanelHairline()

            PanelSlider(
                title = "倒角厚度",
                note = "折射带与透镜厚度倍率",
                value = p.thickness, valueText = "${"%.2f".format(p.thickness)}x",
                range = 0.5f..2f,
            ) { p.updateThickness(it) }
            PanelHairline()

            PanelSlider(
                title = "光照角度",
                note = "主光方向（90° 为顶部打光）",
                value = p.lightAngle, valueText = "${p.lightAngle.roundToInt()}°",
                range = 0f..360f,
            ) { p.updateLightAngle(it) }
            PanelHairline()

            PanelSlider(
                title = "环境光",
                note = "玻璃内部环境补光强度",
                value = p.ambient, valueText = "${(p.ambient * 100).roundToInt()}%",
            ) { p.updateAmbient(it) }
            PanelHairline()

            PanelSlider(
                title = "菲涅尔增益",
                note = "掠射角高光与边缘反光增益",
                value = p.fresnel, valueText = "${(p.fresnel * 100).roundToInt()}%",
                range = 0f..2f,
            ) { p.updateFresnel(it) }
            PanelHairline()
        }

        // ── 扩展至所有界面 ──
        // 暂时隐藏：GlassStylePref.spreadToAll 目前在渲染层没有任何消费点（全仓库仅本文件读写），
        // 开关点了不生效。真正实现前先不展示，避免误导。
        PanelHairline()

        // ── 无障碍：降低透明度（静态降级，不吃 GPU，正文永远可读） ──
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("降低透明度", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("用不透明底色替换玻璃与模糊；强光、投屏、低视力时更清晰", color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(10.dp))
            GlassSwitch(p.reduceTransparency, { p.updateReduceTransparency(it) })
        }
        PanelHairline()

        // ── 深色背景：默认灰黑 / OLED 纯黑 ──
        PanelSection(title = "深色背景", note = "OLED 纯黑省电且对比最强；默认灰黑保留暖棕氛围") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkBg.entries.forEach { m ->
                    OptionChip(m.label, DarkBgPref.mode == m, minHeight = 34.dp) { DarkBgPref.update(m) }
                }
            }
        }
    }
}

/** One slider block: bold title + grey note + blue value capsule + GlassSlider. */
@Composable
private fun PanelSlider(title: String, note: String, value: Float, valueText: String, range: ClosedFloatingPointRange<Float> = 0f..1f, onChange: (Float) -> Unit) {
    val c = IdjThemeColors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(note, color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                valueText,
                color = Color(0xFF5A8DEE), fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Color(0x245A8DEE)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        GlassSlider(value, onChange, Modifier.padding(top = 2.dp), valueRange = range, label = title, valueText = { valueText })
    }
}

/** A titled block: heading + note + content column. */
@Composable
private fun PanelSection(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = IdjThemeColors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (note != null) Text(note, color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 1.dp))
        }
        content()
    }
}

@Composable
private fun PanelHairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(IdjThemeColors.hairline))

/** 重置 capsule button. */
@Composable
private fun ResetCapsule(onClick: () -> Unit) {
    val c = IdjThemeColors
    Box(
        Modifier.clip(CircleShape).background(c.glass)
            .pressClick(0.95f, label = "重置玻璃参数", onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Text("重置", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

/** Simple water-drop glyph (the panel's title icon). */
@Composable
private fun WaterDropGlyph(color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.semantics { contentDescription = "Liquid Glass" }) {
        val w = size.width; val h = size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            // Teardrop: pointed top, round bottom via two mirrored cubic arcs.
            moveTo(w * 0.5f, h * 0.08f)
            cubicTo(w * 0.86f, h * 0.52f, w * 0.86f, h * 0.94f, w * 0.5f, h * 0.94f)
            cubicTo(w * 0.14f, h * 0.94f, w * 0.14f, h * 0.52f, w * 0.5f, h * 0.08f)
            close()
        }
        drawPath(path, color)
    }
}
