package app.iduanju.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.IdjApp
import app.iduanju.core.theme.AppAppearanceMode
import app.iduanju.ui.components.GlassStyle
import app.iduanju.ui.components.GlassStylePref
import app.iduanju.ui.components.GlassSwitch
import app.iduanju.ui.components.OptionChip
import app.iduanju.ui.components.SegmentedTabs
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.theme.DarkBg
import app.iduanju.ui.theme.DarkBgPref
import app.iduanju.ui.theme.IdjThemeColors
import app.iduanju.ui.theme.ThemeAccent
import app.iduanju.ui.theme.onAccentFor

/**
 * 外观（设置页）—— iOS 27 清透玻璃风格的精简入口。
 *
 * 刻意不再暴露上游遗留的控制项（玻璃模式 / 折射率 / 色散 / 菲涅尔 / 光照角度 / 深色背景 …）：
 * 全应用统一走「液态玻璃 → iOS 27 清透」一套材质，用户只需要选三件事 ——
 * 明暗、玻璃材质（液态 / 毛砂）、主题色。其余光学参数留在 GlassStylePref 中作为内部默认值。
 */
@Composable
internal fun GlassThemePanel() {
    val c = IdjThemeColors
    val shape = RoundedCornerShape(22.dp)
    val p = GlassStylePref
    // 展开状态持久化：调完玻璃浓度再回来不用重新展开（与其它外观参数一致）。
    var advanced by remember { mutableStateOf(p.advancedExpanded) }

    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(c.sheet.copy(alpha = 0.55f))
            .border(1.dp, c.glassBorder, shape)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // ── 明暗 ──
        // 外层 GroupItem 已经写了「外观」标题，这里不再重复一个同名小标题。
        // 其余分组都是「说明 + 控件」两段，这里也保持同样结构（标题空、只用说明），
        // 否则第一组只有一行控件，与下面各组的纵向节奏对不齐。
        Section(title = "", note = "跟随系统或固定为浅色 / 深色") {
            SegmentedTabs(
                AppAppearanceMode.entries,
                IdjApp.instance.settings.appearance,
                { it.title },
                { IdjApp.instance.settings.appearance = it },
                Modifier.testTag("profile.theme.appearance"),
            )
        }

        // ── 玻璃材质 ──
        Section("玻璃质感", note = "液态玻璃：实时折射与高光；毛玻璃：柔和磨砂，低配机型更省电") {
            SegmentedTabs(GlassStyle.entries, p.style, { it.label }, {
                p.update(it)
                // 文案不再声称「全应用」：电视端是独立的自绘界面，不参与玻璃材质。
                app.iduanju.ui.components.GlassToast.show(
                    if (it == GlassStyle.FROSTED) "已切换为毛玻璃：手机 / 平板界面改为磨砂材质"
                    else "已切换为液态玻璃：手机 / 平板界面启用实时折射",
                )
            })
        }

        // ── 主题色 ──
        Section("主题色", note = "强调色、选中态与高光会一起换色") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ThemeAccent.presets.forEach { (name, color) ->
                    AccentDot(name, color, selected = ThemeAccent.seed == color) { ThemeAccent.update(color) }
                }
            }
            if (ThemeAccent.seed != null) {
                Spacer(Modifier.height(2.dp))
                OptionChip("恢复默认", false, minHeight = 32.dp) { ThemeAccent.update(null) }
            }
        }

        // ── 无障碍 / 省电 ──
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("降低透明度", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("用不透明底色替换玻璃与模糊，强光、投屏、低视力时更清晰", color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Spacer(Modifier.width(10.dp))
            GlassSwitch(p.reduceTransparency, { p.updateReduceTransparency(it) })
        }

        // ── 高级（默认收起，仅保留两档常用）：毛玻璃背景模糊强度 ──
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
        Row(
            Modifier.fillMaxWidth()
                .pressClick(0.99f, label = if (advanced) "收起高级设置" else "展开高级设置") {
                    advanced = !advanced
                    p.updateAdvancedExpanded(advanced)
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("高级", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                if (advanced) "收起" else "展开",
                color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        if (advanced) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("深色背景", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("OLED 纯黑省电且对比最强；轮播取色跟随首页轮播主视觉动态染色", color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkBg.entries.forEach { m ->
                        OptionChip(m.label, DarkBgPref.mode == m, minHeight = 32.dp) { DarkBgPref.update(m) }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
                Text("玻璃浓度", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("越高越通透，背景越清晰；越低越厚实，文字越稳", color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OptionChip("通透", p.strength >= 0.82f, minHeight = 32.dp) { p.updateStrength(0.90f) }
                    OptionChip("标准", p.strength in 0.60f..0.82f, minHeight = 32.dp) { p.updateStrength(0.72f) }
                    OptionChip("厚实", p.strength < 0.60f, minHeight = 32.dp) { p.updateStrength(0.50f) }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, note: String? = null, content: @Composable () -> Unit) {
    val c = IdjThemeColors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 标题可以为空（外层已经写过同名标题），此时不渲染空 Text，避免多出一行空白高度。
        if (title.isNotBlank() || note != null) {
            Column {
                if (title.isNotBlank()) {
                    Text(title, color = c.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                if (note != null) {
                    Text(note, color = c.secondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 1.dp))
                }
            }
        }
        content()
    }
}

/** 主题色色点：玻璃圆点 + 选中时外圈 + 对勾。 */
@Composable
private fun AccentDot(label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    val c = IdjThemeColors
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                brush = if (selected) Brush.linearGradient(listOf(Color.White, color.copy(alpha = 0.6f))) else Brush.linearGradient(listOf(c.glassBorder, c.glassBorder)),
                shape = CircleShape,
            )
            .pressClick(0.92f, label = "主题色 $label", onClick = onClick)
            .padding(4.dp)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Rounded.Check, contentDescription = null,
                // 与 ThemeAccent.onAccentFor 同一口径（WCAG 对比度），不再用第三套加权公式。
                tint = onAccentFor(color),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
