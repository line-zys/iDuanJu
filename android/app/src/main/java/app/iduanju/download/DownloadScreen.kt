package app.iduanju.download

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGEpisode
import app.iduanju.data.Catalog
import app.iduanju.ui.LocalNavigate
import app.iduanju.ui.Routes
import app.iduanju.ui.components.ButtonTone
import app.iduanju.ui.components.EmptyState
import app.iduanju.ui.components.GlassButton
import app.iduanju.ui.components.ToneChip
import app.iduanju.ui.theme.IdjTheme
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage

private val QUALITIES = listOf("1080p" to "1080p", "720p" to "720p", "540p" to "540p", "best" to "最高")

/**
 * 下载管理：顶部设置区（并发 / 画质 / 目录 / 离线模式）+ 下载中 / 已完成两个 Tab。
 * 卡片点击展开单集，长按弹出「选择删除 / 补全缺集」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadScreen(onBack: () -> Unit) {
    IdjTheme {
        val c = IdjThemeColors
        val ctx = LocalContext.current
        val settings = IdjApp.instance.settings
        val allTasks by DownloadStore.items.collectAsState()
        val offline by OfflineGate.enabled.collectAsState()
        val go = LocalNavigate.current
        var tab by remember { mutableIntStateOf(0) }
        var settingsOpen by remember { mutableStateOf(false) }
        var dirLabel by remember { mutableStateOf(DownloadRoots.displayPath(ctx, settings.downloadTreeUri)) }
        var freeBytes by remember { mutableStateOf(DownloadRoots.freeBytes(ctx, settings.downloadTreeUri)) }
        var concurrency by remember { mutableIntStateOf(settings.downloadConcurrency) }
        var quality by remember { mutableStateOf(settings.downloadQuality) }
        var menuSeries by remember { mutableStateOf<DlSeries?>(null) }
        var deleteSeries by remember { mutableStateOf<DlSeries?>(null) }
        var completeSeries by remember { mutableStateOf<DlSeries?>(null) }

        LaunchedEffect(Unit) {
            DownloadScheduler.attach(ctx)
            // 回到前台就解除「后台不允许拉起前台服务」的封禁并重试一次：
            // 否则一次在后台被系统拒绝之后，本轮进程里下载就再也拿不到前台服务了。
            DownloadService.unblock()
            NotificationCenter.refreshNow()
        }

        val pickDir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            settings.downloadTreeUri = uri.toString()
            settings.downloadDirLabel = DownloadRoots.displayPath(ctx, uri.toString())
            dirLabel = settings.downloadDirLabel
            freeBytes = DownloadRoots.freeBytes(ctx, settings.downloadTreeUri)
        }

        val groups = remember(allTasks) {
            allTasks.groupBy { it.seriesId }.mapNotNull { (sid, eps) ->
                val first = eps.firstOrNull() ?: return@mapNotNull null
                DlSeries(sid, first.seriesTitle.ifBlank { sid }, first.cover, eps.sortedBy { it.ep })
            }.sortedByDescending { s -> s.episodes.maxOf { it.updatedAt } }
        }
        // 两个 Tab 必须互斥。原来「已完成」的条件是「有一集完成」，于是「一集成功、五集失败」的剧
        // 会同时出现在两栏里；改成「整部剧每一集都完成」才算已完成，未完成的那部分在下载中里展开可播放。
        // 用 completed（DONE 且 localUri 非空）而不是裸的 DONE：否则一条状态是 DONE、
        // 但文件其实没落成的记录会在两栏里都找不到，用户以为下载丢了。
        val active = groups.filter { g -> g.episodes.any { !it.completed } }
        val done = groups.filter { g -> g.episodes.all { it.completed } }

        Column(Modifier.fillMaxSize().background(c.bg)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.ArrowBack, "返回",
                    Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { onBack() }.padding(9.dp),
                    tint = c.text,
                )
                Text("下载管理", color = c.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Rounded.Settings, "下载设置",
                    Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { settingsOpen = !settingsOpen }.padding(9.dp),
                    tint = if (settingsOpen) c.accent else c.secondary,
                )
            }

            if (settingsOpen) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text("并发下载", color = c.secondary, fontSize = 12.sp)
                    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 6, 8, 10).forEach { n ->
                            ToneChip("$n", concurrency == n, small = true) {
                                concurrency = n
                                settings.downloadConcurrency = n
                                DownloadScheduler.setConcurrency(n)
                            }
                        }
                    }
                    Text("下载画质", color = c.secondary, fontSize = 12.sp)
                    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QUALITIES.forEach { (value, label) ->
                            ToneChip(label, quality == value, small = true) {
                                quality = value
                                settings.downloadQuality = value
                            }
                        }
                    }
                    Text("没有目标画质时自动回退到片源最高可用", color = c.secondary, fontSize = 10.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("下载目录", color = c.text, fontSize = 13.sp)
                            Text(dirLabel, color = c.secondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("剩余 ${DownloadRoots.formatBytes(freeBytes)}", color = c.secondary, fontSize = 11.sp)
                        }
                        GlassButton("选择", tone = ButtonTone.Glass) { pickDir.launch(null) }
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton("恢复默认目录", tone = ButtonTone.Glass) {
                            settings.downloadTreeUri = ""
                            settings.downloadDirLabel = ""
                            dirLabel = DownloadRoots.displayPath(ctx, "")
                            freeBytes = DownloadRoots.freeBytes(ctx, "")
                        }
                        GlassButton("刷新空间", tone = ButtonTone.Glass) {
                            freeBytes = DownloadRoots.freeBytes(ctx, settings.downloadTreeUri)
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("离线模式", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (offline) "只显示并播放本机已缓存内容" else "开启后屏蔽在线请求，仅播放已缓存剧集",
                        color = c.secondary, fontSize = 11.sp,
                    )
                }
                Switch(
                    checked = offline,
                    onCheckedChange = {
                        OfflineGate.set(it)
                        settings.offlineMode = it
                    },
                )
            }

            TabRow(selectedTabIndex = tab, containerColor = c.bg, contentColor = c.text) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    // 角标按「集」统计：按「剧」数会让人以为只下了两部，实际是两部剧的几十集。
                    text = { Text("下载中 ${active.sumOf { g -> g.episodes.count { !it.completed } }}") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("已完成 ${done.sumOf { g -> g.episodes.size }}") },
                )
            }

            if (tab == 0) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassButton("全部开始", tone = ButtonTone.Glass) { DownloadScheduler.resumeAll() }
                    GlassButton("全部暂停", tone = ButtonTone.Glass) { DownloadScheduler.pauseAll() }
                    GlassButton("清空失败", tone = ButtonTone.Glass) { DownloadScheduler.clearFailed() }
                }
                if (active.isEmpty()) {
                    EmptyState("还没有下载任务", note = "去剧集详情页点「下载」选择要缓存的集数")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                        items(active, key = { it.seriesId }) { group ->
                            ActiveGroupCard(
                                group = group,
                                onClick = { },
                                onPlay = { ep -> go(Routes.player(group.seriesId, ep)) },
                                onLongClick = { menuSeries = group },
                            )
                        }
                    }
                }
            } else {
                if (done.isEmpty()) {
                    EmptyState("还没有已完成的缓存", note = "下载完成的剧集会出现在这里")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                        items(done, key = { it.seriesId }) { group ->
                            DoneGroupCard(
                                group = group,
                                onPlay = { ep -> go(Routes.player(group.seriesId, ep)) },
                                onLongClick = { menuSeries = group },
                            )
                        }
                    }
                }
            }
        }

        menuSeries?.let { g ->
            SeriesMenuDialog(
                group = g,
                onDelete = { deleteSeries = g; menuSeries = null },
                onComplete = { completeSeries = g; menuSeries = null },
                onDismiss = { menuSeries = null },
            )
        }
        deleteSeries?.let { g ->
            DeleteEpisodesDialog(group = g, onDismiss = { deleteSeries = null })
        }
        completeSeries?.let { g ->
            CompleteMissingDialog(group = g, onDismiss = { completeSeries = null })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActiveGroupCard(
    group: DlSeries,
    onClick: () -> Unit,
    onPlay: (Int) -> Unit,
    onLongClick: () -> Unit,
) {
    val c = IdjThemeColors
    var expanded by remember(group.seriesId) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card)
            .combinedClickable(
                onClick = { expanded = !expanded; onClick() },
                onLongClick = onLongClick,
            )
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = group.cover, contentDescription = null,
                modifier = Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(8.dp)).background(c.elevated),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(group.title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "已完成 ${group.completed}/${group.total} 集" + if (group.failed > 0) " · 失败 ${group.failed}" else "",
                    color = c.secondary, fontSize = 11.sp,
                )
                Text(
                    if (group.speed > 0) "${DownloadRoots.formatBytes(group.speed)}/s" else statusText(group),
                    color = c.accent, fontSize = 11.sp,
                )
                LinearProgressIndicator(
                    progress = { group.progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
                    color = c.accent, trackColor = c.hairline,
                )
            }
        }
        if (expanded) {
            Column(Modifier.padding(top = 8.dp)) {
                group.episodes.sortedBy { it.ep }.forEach { ep ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "第${ep.ep}集" + (ep.quality?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                            color = c.text, fontSize = 12.sp, modifier = Modifier.width(120.dp),
                        )
                        Text(
                            when (ep.status) {
                                DlStatus.DONE -> "已完成"
                                DlStatus.RUNNING -> "${(ep.progress * 100).toInt()}%"
                                DlStatus.QUEUED -> "排队中"
                                DlStatus.PAUSED -> "已暂停"
                                DlStatus.FAILED -> ep.error ?: "失败"
                            },
                            color = when (ep.status) {
                                DlStatus.FAILED -> c.danger
                                DlStatus.DONE -> c.ok
                                else -> c.secondary
                            },
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        // 用 completed 而不是裸 DONE：状态是 DONE 但文件没落成的记录不该给播放键。
                        if (ep.completed) {
                            Icon(
                                Icons.Rounded.PlayArrow, "播放",
                                Modifier.size(30.dp).clickable { onPlay(ep.ep) }.padding(6.dp), tint = c.text,
                            )
                        } else if (ep.status == DlStatus.FAILED) {
                            Icon(
                                Icons.Rounded.Refresh, "重试",
                                Modifier.size(30.dp).clickable { DownloadScheduler.retry(ep.key) }.padding(6.dp), tint = c.accent,
                            )
                        } else if (ep.status == DlStatus.RUNNING || ep.status == DlStatus.QUEUED) {
                            Icon(
                                Icons.Rounded.Pause, "暂停",
                                Modifier.size(30.dp).clickable { DownloadScheduler.pause(ep.key) }.padding(6.dp), tint = c.secondary,
                            )
                        } else if (ep.status == DlStatus.PAUSED) {
                            Icon(
                                Icons.Rounded.PlayArrow, "继续",
                                Modifier.size(30.dp).clickable { DownloadScheduler.resume(ep.key) }.padding(6.dp), tint = c.accent,
                            )
                        }
                        Icon(
                            Icons.Rounded.Delete, "删除",
                            Modifier.size(30.dp).clickable { DownloadScheduler.remove(ep.key) }.padding(6.dp), tint = c.secondary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DoneGroupCard(
    group: DlSeries,
    onPlay: (Int) -> Unit,
    onLongClick: () -> Unit,
) {
    val c = IdjThemeColors
    var expanded by remember(group.seriesId) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card)
            .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = onLongClick,
            )
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = group.cover, contentDescription = null,
                modifier = Modifier.size(52.dp, 70.dp).clip(RoundedCornerShape(8.dp)).background(c.elevated),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(group.title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("已缓存 ${group.completed} 集 · ${DownloadRoots.formatBytes(group.bytes)}", color = c.secondary, fontSize = 11.sp)
                Text(
                    if (group.episodes.any { it.kind == "hls" }) "部分集为本地播放列表（第三方播放器不可见）" else "标准 MP4，可直接用系统/第三方播放器打开",
                    color = c.secondary, fontSize = 10.sp,
                )
            }
            Icon(
                Icons.Rounded.PlayArrow, "连续播放",
                Modifier.size(40.dp).clickable { group.doneEpisodes.firstOrNull()?.let { onPlay(it.ep) } }.padding(9.dp),
                tint = c.accent,
            )
        }
        if (expanded) {
            Column(Modifier.padding(top = 8.dp)) {
                group.doneEpisodes.forEach { ep ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "第${ep.ep}集" + (ep.quality?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                            color = c.text, fontSize = 12.sp, modifier = Modifier.weight(1f),
                        )
                        Text(DownloadRoots.formatBytes(ep.sizeBytes), color = c.secondary, fontSize = 11.sp)
                        Icon(
                            Icons.Rounded.PlayArrow, "播放",
                            Modifier.size(30.dp).clickable { onPlay(ep.ep) }.padding(6.dp), tint = c.text,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesMenuDialog(
    group: DlSeries,
    onDelete: () -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = IdjThemeColors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(c.sheet)
                    .padding(16.dp),
            ) {
                Text(group.title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("已缓存 ${group.completed} 集 · ${DownloadRoots.formatBytes(group.bytes)}", color = c.secondary, fontSize = 11.sp)
                Spacer(Modifier.height(12.dp))
                GlassButton("选择删除", tone = ButtonTone.Danger, modifier = Modifier.fillMaxWidth()) { onDelete() }
                Spacer(Modifier.height(8.dp))
                GlassButton("补全缺集", tone = ButtonTone.Glass, modifier = Modifier.fillMaxWidth()) { onComplete() }
                Spacer(Modifier.height(8.dp))
                GlassButton("取消", tone = ButtonTone.Plain, modifier = Modifier.fillMaxWidth()) { onDismiss() }
            }
        }
    }
}

@Composable
private fun DeleteEpisodesDialog(group: DlSeries, onDismiss: () -> Unit) {
    val c = IdjThemeColors
    // 本地已有的文件 + 还没下完的记录都要能删：只按 localUri 过滤会让暂停/失败/排队的集选不中，
    // 用户在「下载中」长按看到「共 0 集」，却没有别的入口能清掉它们。
    val candidates = remember(group.episodes) {
        group.episodes
            .filter { !it.localUri.isNullOrEmpty() || it.status != DlStatus.DONE }
            .sortedBy { it.ep }
    }
    var selected by remember(group.seriesId) { mutableStateOf<Set<Int>>(emptySet()) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 600.dp)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(c.sheet)
                    .padding(16.dp),
            ) {
                Text("选择删除 · ${group.title}", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("共 ${candidates.size} 集，删除后同时清理系统媒体库与下载缓存", color = c.secondary, fontSize = 11.sp)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("全选", tone = ButtonTone.Glass) { selected = candidates.map { it.ep }.toSet() }
                    GlassButton("反选", tone = ButtonTone.Glass) { selected = candidates.map { it.ep }.toSet() - selected }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxWidth().height(300.dp).padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.ep }) { ep ->
                        val on = ep.ep in selected
                        Box(
                            Modifier.height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) c.danger.copy(alpha = 0.85f) else c.glass)
                                .clickable { selected = if (on) selected - ep.ep else selected + ep.ep },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${ep.ep}", color = if (on) androidx.compose.ui.graphics.Color.White else c.text, fontSize = 13.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("已选 ${selected.size} 集", color = c.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    GlassButton(
                        if (selected.isEmpty()) "取消" else "删除（${selected.size}）",
                        tone = if (selected.isEmpty()) ButtonTone.Plain else ButtonTone.Danger,
                    ) {
                        if (selected.isEmpty()) {
                            onDismiss()
                        } else {
                            val keys = group.episodes.filter { it.ep in selected }.map { it.key }
                            DownloadScheduler.removeSelected(keys)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompleteMissingDialog(group: DlSeries, onDismiss: () -> Unit) {
    val c = IdjThemeColors
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf(group.title) }
    // 先用已下记录里记下的整剧集数，没有才退成「已下载记录数」。
    var totalEps by remember { mutableStateOf(group.episodes.maxOfOrNull { it.totalEps }?.takeIf { it > 0 } ?: group.total) }
    var missing by remember { mutableStateOf<List<HGEpisode>>(emptyList()) }
    LaunchedEffect(group.seriesId) {
        busy = true
        error = null
        val detail = runCatching { Catalog.load(group.seriesId) }.getOrNull()
        if (detail == null) {
            error = "获取剧集列表失败，检查网络后再试"
            busy = false
            return@LaunchedEffect
        }
        val all = detail.episodes.ifEmpty { (1..detail.totalEps).map { HGEpisode(it, "") } }
        val have = DownloadStore.all().filter { it.seriesId == group.seriesId }.map { it.ep }.toSet()
        missing = all.filter { it.ep !in have && it.vid.isNotBlank() }.sortedBy { it.ep }
        title = detail.title.ifBlank { group.title }
        // 补下时也要带上整剧集数，否则这些新记录离线详情又会退化成「最大集号 = 总集数」。
        totalEps = maxOf(detail.totalEps, all.size)
        busy = false
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(c.sheet)
                    .padding(16.dp),
            ) {
                Text("补全缺集 · $title", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                val err = error
                when {
                    busy -> Text("正在读取剧集列表…", color = c.secondary, fontSize = 12.sp)
                    err != null -> Text(err, color = c.danger, fontSize = 12.sp)
                    missing.isEmpty() -> Text("没有缺集，本地已完整（共 ${group.total} 集记录）", color = c.ok, fontSize = 12.sp)
                    else -> {
                        Text("缺少 ${missing.size} 集", color = c.text, fontSize = 13.sp)
                        Text(
                            missing.take(30).joinToString("、") { "第${it.ep}集" } + if (missing.size > 30) "…" else "",
                            color = c.secondary, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (!busy && err == null && missing.isNotEmpty()) {
                    GlassButton("全部加入下载（${missing.size}）", tone = ButtonTone.Primary, modifier = Modifier.fillMaxWidth()) {
                        DownloadScheduler.enqueue(
                            missing.map { ep ->
                                DlEpisode(
                                    seriesId = group.seriesId,
                                    ep = ep.ep,
                                    vid = ep.vid,
                                    seriesTitle = title,
                                    cover = group.cover,
                                    totalEps = totalEps,
                                )
                            }
                        )
                        onDismiss()
                    }
                    Spacer(Modifier.height(8.dp))
                }
                GlassButton("关闭", tone = ButtonTone.Plain, modifier = Modifier.fillMaxWidth()) { onDismiss() }
            }
        }
    }
}

private fun statusText(group: DlSeries): String = when {
    group.failed > 0 -> "有 ${group.failed} 集失败，展开可重试"
    group.episodes.any { it.status == DlStatus.QUEUED } -> "等待下载"
    group.episodes.any { it.status == DlStatus.PAUSED } -> "已暂停"
    else -> "已完成"
}
