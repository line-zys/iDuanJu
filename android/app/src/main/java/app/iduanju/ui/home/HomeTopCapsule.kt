package app.iduanju.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.IdjApp
import app.iduanju.plugin.PluginStore
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.components.clearGlassSurface
import app.iduanju.ui.components.GlassMenu
import app.iduanju.ui.components.GlassMenuDivider
import app.iduanju.ui.components.GlassMenuItem
import app.iduanju.ui.components.GlassToast
import app.iduanju.ui.theme.IdjThemeColors

/**
 * 首页顶栏左侧的「源切换」胶囊（对标 AVBox 的「豆瓣 · 首页 ⌄」）。
 *
 * - 点按胶囊：展开当前来源的子分类（插件分类 / 红果子榜 / 默认分页）
 * - 点右侧箭头：展开完整源列表，并保留原 ChannelBar 的全部长按能力
 *   （置顶 / 加入文件夹 / 改别名 / 从顶栏收起 / 关闭入口）
 *
 * 它只是 [ChannelBar] 的另一种入口：不改数据层，所有跳转仍复用 `jumpToPage`。
 */
/** 换源/换插件统一的入口胶囊：榜单页、筛选页与首页顶栏共用同一外观与交互。 */
@Composable
internal fun HomePickerCapsule(
    title: String,
    subLabel: String?,
    onClick: () -> Unit,
    onOpenList: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: app.iduanju.ui.components.GlassBackdropState? = null,
    liveLiquid: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val c = IdjThemeColors
    Row(
        modifier
            .heightIn(min = 40.dp)
            // 榜单页用它做换源入口：插件名很长时不能无限撑宽，否则会把「榜单 / 筛选找片」挤窄。
            .widthIn(max = 220.dp)
            // 统一清透玻璃材质（与底栏同源）：haze 模糊下方内容 + 12% 玻璃着色 + 薄雾 + 高光边。
            .clearGlassSurface(CircleShape, backdrop = backdrop, shadowElevation = 8.dp, liveLiquid = liveLiquid)
            .clip(CircleShape)
            .pressClick(0.97f, label = "切换：$title", onClick = onClick)
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) } else {
            AppIconGlyph(Modifier.size(24.dp)); Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = c.text, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subLabel.isNullOrBlank()) {
                Text(subLabel, color = c.secondary, fontSize = 10.5.sp, lineHeight = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Rounded.ExpandMore, contentDescription = "选择片源", tint = c.secondary,
            modifier = Modifier.size(26.dp).clip(CircleShape)
                .pressClick(0.92f, label = "选择片源", onClick = onOpenList)
                .padding(4.dp),
        )
    }
}

@Composable
/**
 * 首页片源胶囊。
 *
 * **只做片源切换**：菜单里只列片源，不再列「全部榜单 / 真人剧 / 漫剧…」这类子分类。
 * 子分类（榜单类型）由页面内容区顶部的标签芯片负责，以前两边都有同一份筛选，
 * 用户既要在弹层里切、又在芯片上切，重复且容易不一致。
 */
internal fun HomeSourceCapsule(
    title: String,
    entries: List<HomeTopEntry>,
    activeEntryToken: String?,
    onSelectEntry: (HomeTopEntry) -> Unit,
    onPinEntry: (HomeTopEntry) -> Unit,
    onRenameSource: (HomePageRef) -> Unit,
    onHideSource: (HomePageRef) -> Unit,
    onEditFolder: (app.iduanju.data.HomeFolder) -> Unit,
    onNewFolderWithSource: (String) -> Unit,
    onManageChannels: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: app.iduanju.ui.components.GlassBackdropState? = null,
) {
    val c = IdjThemeColors
    var open by remember { mutableStateOf(false) }
    // 源列表的二级操作（加入文件夹 / 更多）
    var actionEntry by remember { mutableStateOf<HomeTopEntry?>(null) }
    // 源列表折叠：超过 8 个源时先显示前 8 个，避免一次性构建几十个菜单项。
    var showAllSources by remember { mutableStateOf(false) }

    Box(modifier) {
        Row(
            Modifier
                // weight 只给了外层 Box，内层必须 fillMaxWidth 才能撑满分配的宽度。
                .fillMaxWidth()
                .height(44.dp)
                .clearGlassSurface(CircleShape, backdrop = backdrop, shadowElevation = 8.dp)
                .clip(CircleShape)
                .pressClick(0.97f, label = "切换片源：$title") { open = true }
                .semantics { contentDescription = "home.source" }
                // 收紧两侧内边距与图标尺寸，把横向空间尽量留给片源名。
                .padding(start = 10.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconGlyph(Modifier.size(20.dp))
            Spacer(Modifier.width(5.dp))
            // 只显示片源名（单行）。保留末尾省略（宽度够时显示前几字），并给最小文字宽度，
            // 避免出现只剩「…」三个点的情况；特别窄时宁可夹断首字附近也要看到字形。
            Text(
                title,
                color = c.text,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .pressClick(0.92f, label = "选择片源") { open = true },
            )
        }

        // ── 一级菜单：源列表 ──
        // 片源切换菜单：只有片源条目 + 「管理片源与文件夹」。
        GlassMenu(
            expanded = open,
            onDismissRequest = { open = false; showAllSources = false },
            origin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f),
            scroll = true,
        ) {
            // 源很多时一次性铺开会卡顿：默认只显示前 8 个 + 「更多」，展开后再全量。
            val shown = if (showAllSources || entries.size <= 8) entries else entries.take(8)
            shown.forEachIndexed { i, entry ->
                val on = entry.token == activeEntryToken
                val name = when (entry) {
                    is HomeTopEntry.Source -> entry.page.label
                    is HomeTopEntry.Folder -> entry.folder.name
                }
                GlassMenuItem(
                    text = name,
                    selected = on,
                    staggerIndex = i,
                    detail = when (entry) {
                        is HomeTopEntry.Folder -> "📁 ${entry.members.size}"
                        else -> null
                    },
                    onClick = { open = false; onSelectEntry(entry) },
                    // 「管理这一个源」的入口。上一轮换成 GlassMenuItem 时把这个按钮弄丢了，
                    // 导致置顶 / 改别名 / 加入文件夹 / 从顶栏收起 全部无法进入，这里补回来。
                    trailing = {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "管理「$name」",
                            tint = c.secondary,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .pressClick(0.9f, label = "管理「$name」") {
                                    actionEntry = entry
                                }
                                .padding(7.dp),
                        )
                    },
                )
            }
            if (!showAllSources && entries.size > 8) {
                GlassMenuItem(
                    text = "显示全部 ${entries.size} 个源",
                    icon = Icons.Rounded.ExpandMore,
                    staggerIndex = shown.size,
                    onClick = { showAllSources = true },
                )
            }
            GlassMenuDivider()
            GlassMenuItem(
                text = "管理片源与文件夹",
                icon = Icons.Rounded.Create,
                staggerIndex = shown.size + 1,
                onClick = { open = false; onManageChannels() },
            )
        }

        // ── 二级菜单：单个条目的管理操作（对齐原 ChannelBar 长按菜单） ──
        val target = actionEntry
        GlassMenu(
            expanded = target != null && open,
            onDismissRequest = { actionEntry = null },
            origin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f),
            // 二级菜单固定只有 3–5 项，不套滚动容器：
            // 嵌套滚动会和菜单的展开动画抢手势，短内容也用不到高度上限。
        ) {
            if (target != null) {
                when (target) {
                    is HomeTopEntry.Source -> {
                        val folders = IdjApp.instance.settings.homeFolders
                        // 序号由条目在菜单里的真实位置决定（置顶=0，文件夹从 1 开始，依次顺延）。
                        // 之前用 `var idx++` 在 render 里累加并与 `1 + fi` 混用，序号会错位，
                        // 导致条目的淡入延迟乱序。
                        val folderBase = 1
                        val afterFolders = folderBase + folders.size
                        GlassMenuItem(
                            text = "置顶到最前",
                            icon = Icons.Outlined.PushPin,
                            staggerIndex = 0,
                            onClick = { open = false; actionEntry = null; onPinEntry(target) },
                        )
                        folders.forEachIndexed { fi, f ->
                            GlassMenuItem(
                                text = "加入「${f.name}」",
                                icon = Icons.Outlined.Folder,
                                detail = "${f.sourceKeys.size}",
                                staggerIndex = folderBase + fi,
                                onClick = {
                                    open = false
                                    actionEntry = null
                                    IdjApp.instance.settings.moveSourceToFolder(target.page.key, f.id)
                                    GlassToast.show("已移入「${f.name}」")
                                },
                            )
                        }
                        GlassMenuItem(
                            text = "新建文件夹并移入…",
                            icon = Icons.AutoMirrored.Rounded.NoteAdd,
                            staggerIndex = afterFolders,
                            onClick = {
                                open = false; actionEntry = null
                                onNewFolderWithSource(target.page.key)
                            },
                        )
                        GlassMenuDivider()
                        GlassMenuItem(
                            text = "修改显示别名",
                            icon = Icons.Outlined.Edit,
                            staggerIndex = afterFolders + 1,
                            onClick = { open = false; actionEntry = null; onRenameSource(target.page) },
                        )
                        if (entries.size > 1) {
                            GlassMenuItem(
                                text = "仅从顶栏收起",
                                icon = Icons.Rounded.VisibilityOff,
                                staggerIndex = afterFolders + 2,
                                onClick = { open = false; actionEntry = null; onHideSource(target.page) },
                            )
                        }
                    }
                    is HomeTopEntry.Folder -> {
                        GlassMenuItem(
                            text = "编辑文件夹",
                            icon = Icons.Outlined.Edit,
                            staggerIndex = 0,
                            onClick = { open = false; actionEntry = null; onEditFolder(target.folder) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 片源胶囊左侧的应用图标（与桌面图标同源，视觉统一）。
 * 直接复用 mipmap 里的自适应前景层，避免再画一套近似图形。
 */
@Composable
internal fun AppIconGlyph(modifier: Modifier = Modifier) {
    val painter = rememberAppIconPainter()
    if (painter != null) {
        androidx.compose.foundation.Image(
            painter = painter,
            contentDescription = null,
            modifier = modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(7.dp)),
        )
    } else {
        SourceGlyph(IdjThemeColors.accent, on = true, modifier = modifier)
    }
}

@Composable
private fun rememberAppIconPainter(): androidx.compose.ui.graphics.painter.Painter? {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // 显示尺寸 24dp；按密度换算成像素，避免高密度屏上放大失真。
    val px = with(density) { 24.dp.roundToPx() }.coerceAtLeast(24)
    return remember(ctx, px) {
        synchronized(appIconPainter) {
            if (appIconPainter.containsKey(px)) return@remember appIconPainter[px]
            val created = runCatching {
                val d = androidx.core.content.ContextCompat.getDrawable(ctx, app.iduanju.R.mipmap.ic_launcher)
                    ?: error("ic_launcher 缺失")
                if (d is android.graphics.drawable.BitmapDrawable && d.bitmap != null) {
                    androidx.compose.ui.graphics.painter.BitmapPainter(d.bitmap!!.asImageBitmap())
                } else {
                    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bmp)
                    d.setBounds(0, 0, px, px)
                    d.draw(canvas)
                    androidx.compose.ui.graphics.painter.BitmapPainter(bmp.asImageBitmap())
                }
            }.onFailure { android.util.Log.w("IDJ", "app icon glyph failed: $it") }.getOrNull()
            appIconPainter[px] = created
            created
        }
    }
}

/** 旧的波形图标：保留作为图标加载失败时的兜底。 */
@Composable
internal fun SourceGlyph(color: Color, on: Boolean, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val barW = w * 0.14f
        val gap = w * 0.10f
        val heights = floatArrayOf(0.42f, 0.76f, 1f, 0.62f)
        var x = 0f
        heights.forEachIndexed { i, hf ->
            val bh = h * hf
            val top = (h - bh) / 2f
            drawRoundRect(
                color = if (on) color else color.copy(alpha = 0.55f),
                topLeft = androidx.compose.ui.geometry.Offset(x, top),
                size = androidx.compose.ui.geometry.Size(barW, bh),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
            )
            x += barW + gap + (if (i == 1) gap * 0.6f else 0f)
        }
    }
}

private val appIconPainter = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.painter.Painter?>()

/** 顶栏右侧的「频道」胶囊。 */
@Composable
internal fun HomeChannelsCapsule(
    label: String,
    highlighted: Boolean,
    hasFolders: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: app.iduanju.ui.components.GlassBackdropState? = null,
) {
    val c = IdjThemeColors
    Row(
        modifier
            .height(44.dp)
            .clearGlassSurface(CircleShape, backdrop = backdrop, shadowElevation = 8.dp)
            .clip(CircleShape)
            .pressClick(0.97f, label = "频道与文件夹", onClick = onClick)
            .semantics { contentDescription = "home.channels" }
            .padding(horizontal = 14.dp),
        // 等宽后内容居中，避免「频道」两个字孤零零贴在左边。
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(15.dp)) {
            val w = size.width
            val h = size.height
            val stroke = h * 0.13f
            listOf(0.24f, 0.5f, 0.76f).forEach { yf ->
                drawRoundRect(
                    color = if (highlighted) c.accent else c.text,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, h * yf - stroke / 2f),
                    size = androidx.compose.ui.geometry.Size(w, stroke),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(stroke, stroke),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(label, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        if (hasFolders) {
            Spacer(Modifier.width(5.dp))
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.accent))
        }
    }
}
