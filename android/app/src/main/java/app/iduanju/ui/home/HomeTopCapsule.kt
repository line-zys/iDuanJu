package app.iduanju.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.iduanju.ui.components.ymControlSurface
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
    leading: (@Composable () -> Unit)? = null,
    haze: dev.chrisbanes.haze.HazeState? = null,
) {
    val c = IdjThemeColors
    Row(
        modifier
            .heightIn(min = 40.dp)
            .widthIn(max = 260.dp)
            .ymControlSurface(CircleShape, floating = true, onPinnedBar = true, haze = haze)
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
internal fun HomeSourceCapsule(
    title: String,
    subLabel: String?,
    subs: List<TabLabel>,
    selectedSub: Int,
    onPickSub: (Int) -> Unit,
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
    haze: dev.chrisbanes.haze.HazeState? = null,
) {
    val c = IdjThemeColors
    var open by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(MenuMode.SUB) }
    // 源列表的二级操作（加入文件夹 / 更多）
    var actionEntry by remember { mutableStateOf<HomeTopEntry?>(null) }
    // 源列表折叠：超过 8 个源时先显示前 8 个，避免一次性构建几十个菜单项。
    var showAllSources by remember { mutableStateOf(false) }

    Box(modifier) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .widthIn(max = 240.dp)
                .ymControlSurface(CircleShape, floating = true, onPinnedBar = true, haze = haze)
                .clip(CircleShape)
                .pressClick(0.97f, label = "切换片源：$title", onClick = {
                    mode = if (subs.size > 1) MenuMode.SUB else MenuMode.SOURCES
                    open = true
                })
                .semantics { contentDescription = "home.source" }
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconGlyph(Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    title,
                    color = c.text,
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subLabel.isNullOrBlank() && subs.size > 1) {
                    Text(
                        subLabel,
                        color = c.secondary,
                        fontSize = 10.5.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = c.secondary,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .pressClick(0.92f, label = "选择片源", onClick = {
                        mode = MenuMode.SOURCES
                        open = true
                    })
                    .padding(4.dp),
            )
        }

        // ── 一级菜单：子分类 ──
        DropdownMenu(
            expanded = open && mode == MenuMode.SUB,
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = 240.dp, max = 320.dp),
        ) {
            subs.forEachIndexed { i, sub ->
                DropdownMenuItem(
                    text = {
                        Text(
                            sub.label,
                            color = if (i == selectedSub) c.accent else c.text,
                            fontWeight = if (i == selectedSub) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = { open = false; onPickSub(i) },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("选择其他片源…", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.ExpandMore, null, modifier = Modifier.size(16.dp)) },
                onClick = { mode = MenuMode.SOURCES },
            )
        }

        // ── 一级菜单：源列表 ──
        DropdownMenu(
            expanded = open && mode == MenuMode.SOURCES,
            onDismissRequest = { open = false; showAllSources = false },
            modifier = Modifier.widthIn(min = 260.dp, max = 340.dp),
        ) {
            // 源很多时一次性铺开会卡顿：默认只显示前 8 个 + 「更多」，展开后再全量。
            val shown = if (showAllSources || entries.size <= 8) entries else entries.take(8)
            shown.forEach { entry ->
                val on = entry.token == activeEntryToken
                DropdownMenuItem(
                    text = { EntryLabel(entry, on, c.accent) },
                    onClick = { open = false; onSelectEntry(entry) },
                    trailingIcon = {
                        // 保留原长按菜单能力：点右侧「…」进入二级菜单
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "管理「${
                                when (entry) {
                                    is HomeTopEntry.Source -> entry.page.label
                                    is HomeTopEntry.Folder -> entry.folder.name
                                }
                            }」",
                            tint = c.secondary,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .pressClick(0.9f, label = "管理该片源", onClick = { actionEntry = entry })
                                .padding(6.dp),
                        )
                    },
                )
            }
            if (!showAllSources && entries.size > 8) {
                DropdownMenuItem(
                    text = { Text("显示全部 ${entries.size} 个源", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                    leadingIcon = { Icon(Icons.Rounded.ExpandMore, null, tint = c.accent, modifier = Modifier.size(16.dp)) },
                    onClick = { showAllSources = true },
                )
            }
            // 只做片源切换：筛选 / 频道管理已由右侧「频道」胶囊承担，这里不再重复入口。
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("管理片源与文件夹", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Rounded.Create, null, modifier = Modifier.size(16.dp)) },
                onClick = { open = false; onManageChannels() },
            )
        }

        // ── 二级菜单：单个条目的管理操作（对齐原 ChannelBar 长按菜单） ──
        val target = actionEntry
        DropdownMenu(
            expanded = target != null && open,
            onDismissRequest = { actionEntry = null },
            modifier = Modifier.widthIn(min = 240.dp, max = 320.dp),
        ) {
            if (target != null) {
                when (target) {
                    is HomeTopEntry.Source -> {
                        DropdownMenuItem(
                            text = { Text("置顶到最前") },
                            leadingIcon = { Icon(Icons.Outlined.PushPin, null, modifier = Modifier.size(18.dp)) },
                            onClick = { open = false; actionEntry = null; onPinEntry(target) },
                        )
                        val folders = IdjApp.instance.settings.homeFolders
                        folders.forEach { f ->
                            DropdownMenuItem(
                                text = { Text("加入「${f.name}」(${f.sourceKeys.size})", fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Outlined.Folder, null, modifier = Modifier.size(16.dp)) },
                                onClick = {
                                    open = false
                                    actionEntry = null
                                    IdjApp.instance.settings.moveSourceToFolder(target.page.key, f.id)
                                    GlassToast.show("已移入「${f.name}」")
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("+ 新建文件夹并移入…", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, null, tint = c.accent, modifier = Modifier.size(16.dp)) },
                            onClick = {
                                open = false; actionEntry = null
                                onNewFolderWithSource(target.page.key)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("修改显示别名") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                            onClick = { open = false; actionEntry = null; onRenameSource(target.page) },
                        )
                        if (entries.size > 1) {
                            DropdownMenuItem(
                                text = { Text("仅从顶栏收起") },
                                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(18.dp)) },
                                onClick = { open = false; actionEntry = null; onHideSource(target.page) },
                            )
                        }
                    }
                    is HomeTopEntry.Folder -> {
                        DropdownMenuItem(
                            text = { Text("编辑文件夹") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null, modifier = Modifier.size(18.dp)) },
                            onClick = { open = false; actionEntry = null; onEditFolder(target.folder) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EntryLabel(entry: HomeTopEntry, on: Boolean, accent: Color) {
    val c = IdjThemeColors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (entry) {
                is HomeTopEntry.Source -> entry.page.label
                is HomeTopEntry.Folder -> entry.folder.name
            },
            color = if (on) accent else c.text,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (entry is HomeTopEntry.Folder) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Outlined.Folder, null, tint = c.secondary, modifier = Modifier.size(14.dp))
            if (entry.folder.locked) {
                Icon(Icons.Rounded.Lock, null, tint = c.secondary, modifier = Modifier.size(13.dp))
            }
            Text(" ${entry.members.size}", color = c.secondary, fontSize = 11.sp)
        }
    }
}

private enum class MenuMode { SUB, SOURCES }

/** 分类项的最小抽象：顶栏胶囊只需要 label，不需要知道是插件分类还是红果榜单。 */
internal data class TabLabel(val label: String)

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

/**
 * 应用图标的位图，**进程级单例**。
 *
 * 之前是 `remember(ctx)`：每个用到图标的地方（顶部胶囊、榜单页 capsule…）各缓存一份，
 * 而且栅格化尺寸硬编码 72px（24dp@3x）——高密度屏上被放大发糊，低密度屏上白占内存。
 * 现在按设备密度一次算出目标像素尺寸，全进程只栅格化一次。
 */
private val appIconPainter = java.util.concurrent.ConcurrentHashMap<Int, androidx.compose.ui.graphics.painter.Painter?>()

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

/** 顶栏右侧的「频道」胶囊。 */
@Composable
internal fun HomeChannelsCapsule(
    label: String,
    highlighted: Boolean,
    hasFolders: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    haze: dev.chrisbanes.haze.HazeState? = null,
) {
    val c = IdjThemeColors
    Row(
        modifier
            .heightIn(min = 40.dp)
            .ymControlSurface(CircleShape, floating = true, onPinnedBar = true, haze = haze)
            .clip(CircleShape)
            .pressClick(0.97f, label = "频道与文件夹", onClick = onClick)
            .semantics { contentDescription = "home.channels" }
            .padding(horizontal = 14.dp),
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

// ── 子分类辅助 ────────────────────────────────────────────────────────────────
// 之前 subLabelOf() 内部又调一次 sourceTabs()，等于每次重组把插件分类表构建两遍。
// 现在只保留一个 sourceTabs()，选中下标由一个纯函数直接算，不再重复构建。

/** 当前页面对应的子分类列表（插件分类 / 红果子榜 / 空）。 */
@Composable
internal fun sourceTabs(page: HomePageRef): List<TabLabel> = when (val t = page.target) {
    is PluginStore.Installed -> {
        // 榜单页与首页共用同一个分类仓库，避免「榜单能切到新分类、首页顶栏还是旧的」。
        val cats = app.iduanju.ui.category.PluginCategoryRepository.peek(t.id)
        // key 里带上分类与显示别名版本，别名改动能立刻反映到顶栏
        val aliasVersion = IdjAppAliasVersion
        remember(t.id, cats, aliasVersion) { buildPluginSubTabs(t, cats).map { TabLabel(it.label) } }
    }
    // AiPage 的顶栏胶囊只暴露实际存在的子分类：红果 AI剧 永远在该页面的第 0 个 tab，
    // 黄果 AI 站是页面内第二段。以前这里列出了 2 项却直接写 HomeSubSel，会造成越界选中。
    HomeSource.ai -> remember(t) { (t as HomeSource).subs().map { TabLabel(it.subLabel) } }
    HomeSource.hongguo -> remember(t) { (t as HomeSource).subs().map { TabLabel(it.subLabel) } }
    else -> emptyList()
}

/** 设置里改名后调用一次，让顶栏胶囊立刻刷新标题与分类表。 */
internal fun bumpHomeAliasVersion() { IdjAppAliasVersion.intValue++ }

/** 别名/置顶等设置变化时递增，作为 remember 的 key 让顶栏跟着刷新。 */
internal val IdjAppAliasVersion = androidx.compose.runtime.mutableIntStateOf(0)

/** 子分类的当前选中下标（纯函数，不重复构建分类表）。 */
internal fun selectedSubIndex(page: HomePageRef, tabs: List<TabLabel>): Int {
    if (tabs.isEmpty()) return 0
    val idx = when (val t = page.target) {
        is PluginStore.Installed -> PluginEditorialCache.selectedTab[t.id] ?: 0
        HomeSource.hongguo -> HomeSubSel.map[page.label] ?: 0
        // AI 页读的是自己的内部 tab 状态，顶栏只反映「红果 AI剧」这一项。
        HomeSource.ai -> 0
        else -> 0
    }
    return idx.coerceIn(0, tabs.lastIndex)
}

/**
 * 点击胶囊里的子分类 = 写回各自缓存。
 * 越界下标一律忽略（之前 coerceAtLeast(0) 会把 -1 变成 0，标签重名或列表变化时
 * 会「悄悄跳到第一个分类」而不是保持原样）。
 */
internal fun pickSubLabel(page: HomePageRef, tabs: List<TabLabel>, index: Int) {
    if (tabs.isEmpty() || index !in tabs.indices) return
    val idx = index
    when (val t = page.target) {
        is PluginStore.Installed -> PluginEditorialCache.selectedTab[t.id] = idx
        HomeSource.hongguo -> HomeSubSel.map[page.label] = idx
        // AI 页的顶栏只有「红果 AI剧」一项，而 AiPage 内部有 2 段：这里只允许选第 0 段，
        // 否则会把页面的内部 tab 下标写歪。
        HomeSource.ai -> if (idx == 0) HomeSubSel.map[page.label] = 0
        else -> Unit
    }
}
