package app.iduanju.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.iduanju.IdjApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首页搜索框轮换使用的「实时热搜词」。
 *
 * 设计约束（都是踩过的坑）：
 * - **跟随当前片源**：用户切到别的源，搜索框就该显示那个源的热词；只有当前源拿不到时才回落到默认源。
 * - **遵守成人过滤**：`adultVisible` 关闭时，18+ 插件的剧名一个都不许出现在首页。
 * - **可失效**：插件卸载 / 禁用 / 清数据 / 恢复备份时必须把本地状态一起重置，
 *   否则首页会一直轮播一个已经不存在的源的剧名。
 * - **不阻塞、不重复**：同一插件同一时刻只有一个请求；失败也标记已尝试，避免重组时反复打接口。
 */
object HotKeywords {
    /** 供 Compose 订阅的热搜词。 */
    var words: List<String> by mutableStateOf(emptyList())
        private set

    /** 当前词对应的插件 id；切源时用来判断是否需要重新拉。 */
    private var sourceId: String? = null

    /** 正在加载的插件 id（同一时刻只允许一个）。 */
    private var loadingFor: String? = null

    /** 本进程内已经尝试过的 `pluginId/adult` 组合，失败也不再重试。 */
    private val attempted = mutableSetOf<String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 首页进入 / 切源时调用。[preferredPluginId] 是当前片源对应的插件。 */
    fun ensureLoaded(preferredPluginId: String? = null) {
        // 预置的插件 id 可能是 "plugin:xxx" 形式（首页 key），统一归一成短 id 再参与缓存判定，
        // 否则同一个源在「归一前 / 归一后」会被当成两个不同的源，来回重新拉取。
        val preferred = preferredPluginId?.removePrefix("plugin:")
        val plugin = pickPlugin(preferred) ?: run {
            words = emptyList(); sourceId = null; return
        }
        val key = "${plugin.id}/${IdjApp.instance.settings.adultVisible}"
        if (!adultMatches(plugin)) return
        if (sourceId == plugin.id && words.isNotEmpty()) return
        if (loadingFor == plugin.id) return
        if (attempted.contains(key) && words.isNotEmpty()) return
        attempted += key
        loadingFor = plugin.id
        scope.launch {
            try {
                val fetched = fetch(plugin.id)
                if (fetched.isNotEmpty()) {
                    words = fetched
                    sourceId = plugin.id
                    HotCacheRef.words = fetched
                }
            } finally {
                loadingFor = null
            }
        }
    }

    /** 用户明确要求刷新（下拉刷新 / 插件变更后）。 */
    fun invalidate() {
        words = emptyList()
        sourceId = null
        loadingFor = null
        attempted.clear()
        HotCacheRef.words = emptyList()
    }

    /** 成人插件只有在全局 18+ 开关打开时才允许贡献热词（否则 18+ 剧名会直接出现在首页）。 */
    private fun adultMatches(plugin: app.iduanju.plugin.PluginStore.Installed): Boolean =
        !plugin.adult || IdjApp.instance.settings.adultVisible

    /**
     * 选源优先级：当前片源 → 其他非成人视频插件 → 任意非成人插件 → 任意插件（仅当成人可见时）。
     * 成人插件仅在 `adultVisible` 打开时才可能被选中。
     */
    private fun pickPlugin(preferredPluginId: String?): app.iduanju.plugin.PluginStore.Installed? {
        val ia = IdjApp.instance
        val adult = ia.settings.adultVisible
        val all = ia.plugins.videoPlugins(adult).filter { it.enabled }
        if (all.isEmpty()) return null
        preferredPluginId?.let { id -> all.firstOrNull { it.id == id }?.let { return it } }
        return all.filter { !it.adult }.firstOrNull() ?: all.firstOrNull()
    }

    private suspend fun fetch(pluginId: String): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val prov = IdjApp.instance.plugins.video(pluginId)
            val hotCat = prov.categories.firstOrNull { it.id.contains("hot_search") }
                ?: prov.categories.firstOrNull { it.isRank }
            val page = if (hotCat != null) {
                prov.listBoard(hotCat.id, page = 1)
            } else {
                // 插件只在第一次 home 调用里吐出分类，这里顺带把热榜分类找出来。
                prov.list("", 1)
                val cat2 = prov.categories.firstOrNull { it.id.contains("hot_search") }
                    ?: prov.categories.firstOrNull { it.isRank }
                if (cat2 != null) prov.listBoard(cat2.id, page = 1) else prov.list("", 1)
            }
            page.items.map { it.title.trim() }.filter { it.isNotEmpty() }.distinct().take(20)
        }.getOrDefault(emptyList())
    }
}
