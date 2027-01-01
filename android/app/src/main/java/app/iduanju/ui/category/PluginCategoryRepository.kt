package app.iduanju.ui.category

import androidx.compose.runtime.mutableStateMapOf
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.VideoCategory
import app.iduanju.ui.home.PluginEditorialCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 插件分类（榜单分类 / 子分类）的**唯一**来源。
 *
 * 之前分类同时散落在三处：`PluginEditorialCache.categories`、`CategoryState.rankCatsByPlugin`，
 * 以及 `PluginVideo.categories` 这个只在 `list("")` 时才填的字段。三份状态没有统一失效路径，
 * 于是出现「切源后榜单还是上一个源」「插件更新分类后永远看不到」这类问题。
 *
 * 规则收敛成三条：
 * 1. **按插件 id 分槽**：任何写入只影响自己的槽位，跨源永不互相覆盖；
 * 2. **加载有代次**（[generation]）：同一插件并发加载时只有最新一次的结果生效；
 * 3. **失效是显式的**（[invalidate] / [invalidateAll]），读取时还校验插件版本，
 *    插件升级或重新启用后自动重拉，不会永久停在旧分类。
 */
object PluginCategoryRepository {
    /** pluginId -> 分类列表。UI 可订阅。 */
    val byPlugin = mutableStateMapOf<String, List<VideoCategory>>()

    /** pluginId -> 产生这份缓存时的插件版本号；用于检测「插件已更换 / 已升级」。 */
    private val version = mutableStateMapOf<String, String>()

    /** pluginId -> 代次。每次发起加载自增，结果回来时代次不匹配就丢弃。 */
    private val generation = mutableStateMapOf<String, Int>()

    /** 本进程内已经发起过加载的插件（失败也算，避免网络抖动时无限重试）。 */
    private val attempted = mutableStateMapOf<String, Boolean>()

    /** 仓库自己的后台作用域：与任何页面生命周期无关，提前离开页面也能把结果收回缓存。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 缓存是否仍然是当前插件版本产生的（「已尝试加载且结果是空」也算就位，避免空状态永远不显示）。 */
    fun isResolved(id: String): Boolean = byPlugin.containsKey(id) || attempted[id] == true

    /** 缓存是否仍然是当前插件版本产生的。 */
    fun isFresh(id: String): Boolean {
        val cats = byPlugin[id] ?: return false
        val rec = IdjApp.instance.plugins.plugins.firstOrNull { it.id == id } ?: return false
        if (!rec.enabled) return false
        return cats.isNotEmpty() && version[id] == rec.version
    }

    /**
     * 读取分类；缓存不在当前版本、且本进程还没尝试过加载时，**后台拉一次**并回填。
     *
     * 绝不阻塞调用方（Compose 重组 / 排序 lambda），直接返回当前快照；
     * 新值通过 [byPlugin] 触发 UI 重组。
     */
    fun peek(id: String): List<VideoCategory> {
        val cats = byPlugin[id].orEmpty()
        if (!isFresh(id) && attempted[id] != true) prefetch(id)
        return cats
    }

    /** 同步等待的版本：需要「拉一次再读」的调用方（首次进入榜单页）用这个。 */
    suspend fun load(id: String, force: Boolean = false): List<VideoCategory> {
        val current = byPlugin[id].orEmpty()
        if (!force && isFresh(id)) return current
        val gen = begin(id)
        val cats = fetch(id)
        commit(id, cats, gen)
        return byPlugin[id].orEmpty()
    }

    /** 后台预热：不阻塞，失败也记一次 attempted，避免反复打插件。 */
    fun prefetch(id: String) {
        if (attempted[id] == true) return
        attempted[id] = true
        val gen = begin(id)
        scope.launch {
            runCatching { commit(id, fetch(id), gen) }
        }
    }

    /** 插件卸载 / 改数据 / 批量删除时调用：清掉该插件的一切分类状态。 */
    fun invalidate(id: String) {
        byPlugin.remove(id)
        version.remove(id)
        generation.remove(id)
        attempted.remove(id)
        PluginEditorialCache.categories.remove(id)
    }

    fun invalidateAll() {
        byPlugin.keys.toList().forEach(::invalidate)
        PluginEditorialCache.categories.keys.toList().forEach(::invalidate)
    }

    private suspend fun fetch(id: String): List<VideoCategory> {
        val plugin = IdjApp.instance.plugins.video(id)
        val direct = plugin.categories
        if (direct.isNotEmpty()) return direct
        // 插件在第一次 home 调用里才会吐出分类表，拉一次首页顺带填上。
        return withContext(Dispatchers.IO) {
            runCatching { plugin.list("", 1) }
            plugin.categories
        }
    }

    private fun begin(id: String): Int {
        val next = (generation[id] ?: 0) + 1
        generation[id] = next
        return next
    }

    private fun commit(id: String, cats: List<VideoCategory>, gen: Int) {
        // 代次不匹配 = 期间又发起过新加载或发生过失效，这份结果已经过时。
        if (generation[id] != gen) return
        val rec = IdjApp.instance.plugins.plugins.firstOrNull { it.id == id }
        if (rec == null || !rec.enabled) return
        byPlugin[id] = cats
        version[id] = rec.version
        // 首页顶栏 / 子分类仍读 PluginEditorialCache，保持同步，避免两套数据分叉。
        if (cats.isNotEmpty()) PluginEditorialCache.categories[id] = cats
    }
}
