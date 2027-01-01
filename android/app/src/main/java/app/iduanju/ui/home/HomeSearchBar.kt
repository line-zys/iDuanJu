package app.iduanju.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.ui.components.LocalReduceMotion
import app.iduanju.ui.components.pressClick
import app.iduanju.ui.components.ymDockSurface
import app.iduanju.ui.theme.IdjThemeColors
import kotlinx.coroutines.delay

/**
 * 首页搜索框里的实时热搜词（每 5 秒轮换一条）。
 *
 * - 数据来自 [HotKeywords]（按当前片源预取，遵守成人过滤），搜索页的 `HotCache` 只是兜底；
 * - 5 秒轮换纯本地，不发请求；
 * - 开启「减少动态效果」时不滑动，只静默替换文字。
 */
@Composable
internal fun rememberHotKeywords(preferredPluginId: String?): List<String> {
    // 跟随当前片源：切到别的源就换那一组热词，拿不到才回落到默认源。
    LaunchedEffect(preferredPluginId) { HotKeywords.ensureLoaded(preferredPluginId) }
    return HotKeywords.words
}

/** 首页搜索框：占位文字按 5 秒轮换展示实时热搜词。 */
@Composable
internal fun HomeSearchBar(
    scopeLabel: String?,
    /** 当前片源对应的插件 id；热搜按它取。 */
    preferredPluginId: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = IdjThemeColors
    val reduceMotion = LocalReduceMotion.current
    val words = rememberHotKeywords(preferredPluginId)
    var idx by remember(words.size) { mutableIntStateOf(0) }
    LaunchedEffect(words.size, reduceMotion) {
        if (words.size <= 1) return@LaunchedEffect
        while (true) {
            delay(5000)
            idx = (idx + 1) % words.size
        }
    }
    val current = words.getOrNull(idx)

    Row(
        modifier
            .heightIn(min = 44.dp)
            // 搜索框要拉长，这里只留一个防塌缩下限。
            .widthIn(min = 96.dp)
            // 与底栏完全同一个材质函数：液态玻璃档走 real liquidGlass（采样同一 backdrop），
            // 毛玻璃档走磨砂，实色档走实色。不再是 ymControlSurface 那种黑底。
            .ymDockSurface(CircleShape, shadowElevation = 8.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = scopeLabel?.let { "在「$it」内搜索，正在热播：${current.orEmpty()}" }
                    ?: "搜索，正在热播：${current.orEmpty()}"
            }
            // 点整条永远进搜索页。热搜词只是**占位提示**（告诉用户当前源在火什么），
            // 不能替用户直接发起搜索 —— 之前点一下就带着轮到的词跳结果页，等于用户没输入就替他做了决定。
            .pressClick(0.97f, label = "搜索") { onClick() }
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = if (scopeLabel != null) c.accent else c.secondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(9.dp))
        if (scopeLabel != null) {
            // 文件夹内搜索：把范围写在最前面，避免用户误以为是全局
            Text(
                "「$scopeLabel」",
                color = c.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(c.accent.copy(alpha = 0.12f))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        if (current.isNullOrBlank()) {
            Text("搜索你想看的作品", color = c.secondary, fontSize = 14.5.sp, maxLines = 1)
        } else {
            // 热搜词：只做视觉轮换，不再单独 clickable。
            // 之前这里是「整条搜索框 clickable + 内层热词 clickable」的嵌套按钮，
            // 读屏会把同一个控件播报两遍，用户也无法判断点哪里是搜索、点哪里是搜热词。
            // 现在整条只有一个点击面：有热词就以热词搜索，没有就进普通搜索页。
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HotBadge()
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = current,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(tween(120)) togetherWith fadeOut(tween(90))
                            } else {
                                (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(200))) togetherWith
                                    (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)))
                            }
                        },
                        label = "hotWord",
                    ) { w ->
                        Text(
                            w,
                            color = c.text.copy(alpha = 0.88f),
                            fontSize = 14.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HotBadge() {
    val c = IdjThemeColors
    Box(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Brush.horizontalGradient(listOf(c.accent.copy(alpha = 0.9f), c.accentWarm.copy(alpha = 0.85f))))
            .padding(horizontal = 4.dp, vertical = 0.5.dp),
    ) {
        Text("热", color = c.onAccent, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
    }
}

/**
 * 搜索页热搜结果的快照，供首页在做不到自主预取时兜底。
 *
 * 用 `mutableStateOf` 而不是裸字段：写入方在 IO 线程（搜索页 / 预取），
 * 读取方在组合线程，裸字段没有发布保证，极端情况下首页会一直看到空列表。
 */
object HotCacheRef {
    var words: List<String> by androidx.compose.runtime.mutableStateOf(emptyList())
}

