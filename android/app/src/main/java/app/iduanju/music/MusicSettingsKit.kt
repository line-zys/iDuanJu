package app.iduanju.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.components.GlassSwitch
import app.iduanju.ui.components.GlassStyle
import app.iduanju.ui.components.GlassStylePref
import app.iduanju.ui.components.dsCard
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.theme.IdjThemeColors

/**
 * 音乐设置页的统一组件（iOS 27 清透玻璃风格）。
 *
 * 之前这一页还在用上游 Yimeng 的「虚线描边卡片 + 青柠色开关 + 蓝色链接」，
 * 和 App 其余部分（实线细边、主题色强调、玻璃表面）完全不一致。这里统一收口：
 * - 卡片：`dsCard`（跟随「毛玻璃 / 液态玻璃」开关）
 * - 开关：`GlassSwitch`（颜色跟随主题色）
 * - 链接：主题色 + 统一箭头
 */

/** 分组标题：主标题 + 可选说明，左对齐、与列表卡片同一边距。 */
@Composable
internal fun MusicSectionHeader(title: String, note: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val c = IdjThemeColors
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (!note.isNullOrBlank()) {
                Text(note, fontSize = 11.5.sp, color = c.secondary, lineHeight = 15.sp)
            }
        }
        if (action != null && onAction != null) {
            MusicTextLink(action, onAction)
        }
    }
}

/** 主题色文字链接（替代原来的蓝色硬编码）。 */
@Composable
internal fun MusicTextLink(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    Row(
        modifier
            .clip(CircleShape)
            .pressClick(0.95f, label = label, onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.accent)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.accent, modifier = Modifier.size(16.dp))
    }
}

/** 统一的设置卡片：实线细边、圆角，跟随全局玻璃材质。 */
@Composable
internal fun MusicCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            // 点击面在 dsCard 之外，视觉焦点环覆盖整卡；label 不再是 null，读屏能播报可点击。
            .then(
                if (onClick != null) {
                    Modifier.pressClick(0.985f, label = null, onClick = onClick).semantics {
                        role = androidx.compose.ui.semantics.Role.Button
                    }
                } else Modifier,
            )
            .dsCard(MusicCardRadius)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** 卡片内的一行设置项：标题 + 说明 + 尾部（开关 / 文本）。 */
@Composable
internal fun MusicSettingRow(
    title: String,
    note: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = IdjThemeColors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressClick(0.99f, label = title, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.text)
            if (!note.isNullOrBlank()) {
                Text(note, fontSize = 11.5.sp, color = c.secondary, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

/** 统一开关：跟随主题色，与设置页同一个组件。 */
@Composable
internal fun MusicSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String? = null) {
    GlassSwitch(checked, onCheckedChange, label = label)
}

/** 选中态胶囊：背景用主题色的低透明，替代原来的青柠 14%。 */
@Composable
internal fun musicSelectedBackground(on: Boolean): Modifier {
    val c = IdjThemeColors
    val accent = c.accent
    // 每次重组新建 Modifier 会让 Compose 视为「新节点」而重新布局；按 on + 主题色缓存整条链。
    return remember(on, accent) {
        val shape = RoundedCornerShape(12.dp)
        if (on) {
            Modifier.clip(shape)
                .background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.35f), shape)
        } else {
            Modifier.clip(shape)
        }
    }
}

/** 轻量的「当前 / HR / SQ」标签，用主题色系，不使用青色。 */
@Composable
internal fun MusicTag(text: String, emphasized: Boolean = false) {
    val c = IdjThemeColors
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (emphasized) c.accent.copy(alpha = 0.16f) else c.glass)
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
    ) {
        Text(
            text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (emphasized) c.accent else c.secondary,
        )
    }
}

/** 仅用于需要自定义圆角的场景。 */
internal val MusicCardRadius: Dp = 20.dp
internal val MusicCardShape = RoundedCornerShape(MusicCardRadius)

/** 让外部能判断当前是否毛玻璃，避免在音乐页出现两套材质。 */
@Composable
internal fun musicIsFrosted(): Boolean = GlassStylePref.style == GlassStyle.FROSTED
