package app.iduanju.download

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.IdjApp
import app.iduanju.ui.LocalNavigate
import app.iduanju.ui.Routes
import app.iduanju.ui.components.ButtonTone
import app.iduanju.ui.components.EmptyState
import app.iduanju.ui.components.GlassButton
import app.iduanju.ui.components.ToneChip
import app.iduanju.ui.theme.IdjTheme
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage

/**
 * 下载管理：顶部设置区（并发 / 目录 / 离线模式）+ 下载中 / 已完成两个 Tab。
 * 数据全部来自 [DownloadStore]，操作全部下发给 [DownloadScheduler]。
 */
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

        LaunchedEffect(Unit) { DownloadScheduler.attach(ctx) }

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
        val active = groups.filter { g -> g.episodes.any { it.status != DlStatus.DONE } }
        val done = groups.filter { g -> g.episodes.any { it.completed } }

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
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("下载目录", color = c.text, fontSize = 13.sp)
                            Text(dirLabel, color = c.secondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                "剩余 ${DownloadRoots.formatBytes(freeBytes)} · 每次打开 App 重新计算",
                                color = c.secondary, fontSize = 11.sp,
                            )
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

            TabRow(
                selectedTabIndex = tab,
                containerColor = c.bg,
                contentColor = c.text,
            ) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("下载中 ${active.count { g -> g.episodes.any { it.status == DlStatus.RUNNING } }}") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("已完成 ${done.size}") })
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
                            ActiveGroupCard(group) { ep -> go(Routes.player(group.seriesId, ep)) }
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
                                onDelete = { DownloadScheduler.removeSeries(group.seriesId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveGroupCard(group: DlSeries, onPlay: (Int) -> Unit) {
    val c = IdjThemeColors
    var expanded by remember(group.seriesId) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card)
            .clickable { expanded = !expanded }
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
                    "已完成 ${group.completed}/${group.total} 集" +
                        if (group.failed > 0) " · 失败 ${group.failed}" else "",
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
                        Text("第${ep.ep}集", color = c.text, fontSize = 12.sp, modifier = Modifier.width(64.dp))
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
                        if (ep.status == DlStatus.DONE) {
                            Icon(
                                Icons.Rounded.PlayArrow, "播放", Modifier.size(30.dp).clickable { onPlay(ep.ep) }.padding(6.dp), tint = c.text,
                            )
                        } else if (ep.status == DlStatus.FAILED) {
                            Icon(
                                Icons.Rounded.Refresh, "重试", Modifier.size(30.dp).clickable { DownloadScheduler.retry(ep.key) }.padding(6.dp), tint = c.accent,
                            )
                        }
                        Icon(
                            Icons.Rounded.Delete, "删除", Modifier.size(30.dp).clickable { DownloadScheduler.remove(ep.key) }.padding(6.dp), tint = c.secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DoneGroupCard(group: DlSeries, onPlay: (Int) -> Unit, onDelete: () -> Unit) {
    val c = IdjThemeColors
    var expanded by remember(group.seriesId) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp)).background(c.card)
            .clickable { expanded = !expanded }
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
            Icon(
                Icons.Rounded.Delete, "删除整部",
                Modifier.size(40.dp).clickable { onDelete() }.padding(9.dp),
                tint = c.secondary,
            )
        }
        if (expanded) {
            Column(Modifier.padding(top = 8.dp)) {
                group.doneEpisodes.forEach { ep ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("第${ep.ep}集", color = c.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(DownloadRoots.formatBytes(ep.sizeBytes), color = c.secondary, fontSize = 11.sp)
                        Icon(
                            Icons.Rounded.PlayArrow, "播放", Modifier.size(30.dp).clickable { onPlay(ep.ep) }.padding(6.dp), tint = c.text,
                        )
                    }
                }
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
