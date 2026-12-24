package app.iduanju.download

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGEpisode
import app.iduanju.ui.components.ButtonTone
import app.iduanju.ui.components.GlassButton
import app.iduanju.ui.components.ToneChip
import app.iduanju.ui.theme.IdjThemeColors

private const val SEGMENT = 50

/**
 * 详情页「缓存」半屏面板：按 50 集一段的横滑 Chip 批量勾选、逐集点选，
 * 已下载 / 下载中的集数带角标且不可重复入队。
 */
@Composable
fun DownloadPickerSheet(
    seriesId: String,
    seriesTitle: String,
    cover: String,
    episodes: List<HGEpisode>,
    onDismiss: () -> Unit,
) {
    val c = IdjThemeColors
    val downloads by DownloadStore.items.collectAsState()
    val existing = remember(downloads, seriesId) {
        downloads.filter { it.seriesId == seriesId }.associateBy { it.ep }
    }
    var selected by remember(seriesId) { mutableStateOf<Set<Int>>(emptySet()) }
    val settings = IdjApp.instance.settings
    var quality by remember { mutableStateOf(settings.downloadQuality) }

    val available = remember(episodes, existing) { episodes.filter { existing[it.ep]?.completed != true } }
    val segments = remember(episodes.size) {
        if (episodes.isEmpty()) emptyList()
        else (0 until episodes.size step SEGMENT).map { start ->
            val end = minOf(start + SEGMENT, episodes.size) - 1
            start to end
        }
    }

    fun toggleRange(start: Int, end: Int) {
        val range = episodes.subList(start, end + 1).filter { existing[it.ep]?.completed != true }
        if (range.isEmpty()) return
        val allSelected = range.all { it.ep in selected }
        selected = if (allSelected) selected - range.map { it.ep }.toSet()
        else selected + range.map { it.ep }.toSet()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(c.sheet)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("下载选集", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "共 ${episodes.size} 集 · 已下载 ${episodes.count { existing[it.ep]?.completed == true }} 集",
                            color = c.secondary, fontSize = 11.sp,
                        )
                    }
                    Text("关闭", color = c.secondary, fontSize = 13.sp, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("画质", color = c.secondary, fontSize = 11.sp)
                    listOf("1080p" to "1080p", "720p" to "720p", "540p" to "540p", "best" to "最高").forEach { (value, label) ->
                        ToneChip(label, quality == value, small = true) {
                            quality = value
                            settings.downloadQuality = value
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    segments.forEach { (start, end) ->
                        // 用真实集号：插件源可能不是从第 1 集开始（分页/非连续编号），
                        // 按下标显示会出现「1-50」但实际是 101-150 集的错位。
                        val label = "${episodes[start].ep}-${episodes[end].ep}"
                        val rangeEps = episodes.subList(start, end + 1).filter { existing[it.ep]?.completed != true }
                        val on = rangeEps.isNotEmpty() && rangeEps.all { it.ep in selected }
                        ToneChip(label, on, small = true) { toggleRange(start, end) }
                    }
                }

                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("全选未下载", tone = ButtonTone.Glass) {
                        selected = available.map { it.ep }.toSet()
                    }
                    GlassButton("清空已选", tone = ButtonTone.Glass) { selected = emptySet() }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.fillMaxWidth().height(300.dp).padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(episodes, key = { it.ep }) { ep ->
                        val state = existing[ep.ep]
                        val done = state?.completed == true
                        val running = state?.status == DlStatus.RUNNING || state?.status == DlStatus.QUEUED
                        val on = ep.ep in selected
                        Box(
                            Modifier.height(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        done -> c.elevated
                                        on -> c.accent
                                        else -> c.glass
                                    }
                                )
                                .clickable(enabled = !done) {
                                    selected = if (on) selected - ep.ep else selected + ep.ep
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${ep.ep}",
                                color = if (on && !done) c.onAccent else if (done) c.secondary else c.text,
                                fontSize = 13.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            )
                            if (done || running) {
                                Text(
                                    if (done) "✓" else "↓",
                                    color = if (done) c.ok else c.accent,
                                    fontSize = 9.sp,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "已选 ${selected.size} 集",
                        color = c.text, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        if (selected.isEmpty()) "选择集数" else "开始缓存（${selected.size}）",
                        tone = ButtonTone.Primary,
                    ) {
                        if (selected.isEmpty()) return@GlassButton
                        val tasks = episodes.filter { it.ep in selected }.map { ep ->
                            DlEpisode(
                                seriesId = seriesId,
                                ep = ep.ep,
                                vid = ep.vid,
                                seriesTitle = seriesTitle,
                                cover = cover,
                                fileName = DownloadRoots.episodeFileName(ep.ep),
                                totalEps = episodes.size,
                            )
                        }
                        DownloadScheduler.enqueue(tasks)
                        onDismiss()
                    }
                }
            }
        }
    }
}
