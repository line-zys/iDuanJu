package app.iduanju.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 首页轮播的「每日推荐轮换」：
 * - dateKey = YYYYMMDD，同一天内稳定，跨天自动变化；
 * - 以 dateKey 做种子对候选池洗牌取前 5，排除下架/无封面/无标题，当天不重复；
 * - 题材去扎堆（同 tag 软配额）+ 至少 1 条高热度保底；
 * - 记录最近 3 天展示过的 ID 压低重复率；
 * - 回到前台或跨 0 点时 [maybeRefresh] 检查日期并通知首页重建。
 * 没有后端 banner 接口，纯本地日期种子实现。
 */
object DailyHero {
    /** 最近 N 天展示过的剧集 ID（含今天），压跨天重复率。 */
    private const val HISTORY_DAYS = 3
    /** 同一题材最多入選数，防止都市/玄幻扎堆。 */
    private const val TAG_QUOTA = 2
    /** 高热度保底条数（热度榜前 10 视为高热度）。 */
    private const val HOT_FLOOR = 1

    /** 今天展示的 5 部（HomeFeedViews 订阅它重建 hero）。 */
    var todayPicks by mutableStateOf<List<String>>(emptyList())
        private set

    /** 当前 dateKey，跨天会变。 */
    var dateKey by mutableStateOf(todayKey())
        private set

    // 展示历史：dateKey → 该日展示的 seriesId 集合（内存级即可，进程重启重新洗牌，结果一致）。
    private val history = LinkedHashMap<String, MutableSet<String>>()

    /** 当天已算好的结果（dateKey + 候选池指纹）：同一天重复进入首页返回同一组，不至于切 Tab 就换片。 */
    private var cacheKey = ""
    private var cacheIds = emptyList<String>()

    fun todayKey(now: LocalDate = LocalDate.now()): String = now.format(DateTimeFormatter.BASIC_ISO_DATE)

    /**
     * 回前台 / 每tick调用：日期变了就换 seed 重排并 bump 修订号（返回 true）。
     */
    fun maybeRefresh(): Boolean {
        val key = todayKey()
        if (key == dateKey && todayPicks.isNotEmpty()) return false
        dateKey = key
        return true
    }

    /**
     * 从候选池洗牌出今日 5 部。每天同结果（seed=dateKey）；与最近 3 天尽量不重复。
     * [candidates] 应该是上游榜单返回的已上架剧集（HomeFeedViews 传入 BoardCache.items）。
     */
    fun pick(candidates: List<app.iduanju.core.hongguo.HGSeries>): List<app.iduanju.core.hongguo.HGSeries> {
        // ① 过滤：无封面、无标题、下架（rank<0 视为下架标记）一律排除。
        val pool = candidates.filter { it.cover.isNotBlank() && it.title.isNotBlank() && it.rank >= 0 }
        if (pool.isEmpty()) return emptyList()

        // 同一批候选、同一天：直接复用当天结果。
        val fingerprint = "$dateKey|${pool.size}|${pool.first().seriesId}"
        if (cacheKey == fingerprint && cacheIds.isNotEmpty()) {
            val byId = pool.associateBy { it.seriesId }
            val restored = cacheIds.mapNotNull { byId[it] }
            if (restored.size == cacheIds.size) return restored
        }

        // ② 以 dateKey 洗牌（确定性：同日同序）。
        val shuffled = seededShuffle(pool, dateKey)

        // ③ 近 3 天展示过的排到队尾，降低重复概率。当天自己的记录要排除，
        // 否则今天重新计算时会把自己上一轮的结果全部排到队尾，等于换了一批。
        val recent = history.filterKeys { it != dateKey }.values.flatten().toSet()
        val ranked = shuffled.sortedByDescending { if (it.seriesId in recent) 0 else 1 }

        // ④ 题材软配额 + 高热度保底，取前 5。
        val chosen = mutableListOf<app.iduanju.core.hongguo.HGSeries>()
        val tagCount = HashMap<String, Int>()
        var hotTaken = 0
        // 保底：热度最高的 1 部优先进（除非最近刚展示过且还有替代）。
        val hotFirst = ranked.sortedByDescending { it.playCount }.take(1)
        val ordered = hotFirst + ranked.filter { it !in hotFirst }
        for (s in ordered) {
            if (chosen.size >= 5) break
            val primary = s.tags.firstOrNull() ?: ""
            val overQuota = primary.isNotEmpty() && (tagCount[primary] ?: 0) >= TAG_QUOTA
            val isHotReserve = hotTaken < HOT_FLOOR && s == hotFirst.firstOrNull()
            if (overQuota && !isHotReserve) continue
            chosen.add(s)
            if (s == hotFirst.firstOrNull()) hotTaken++
            if (primary.isNotEmpty()) tagCount[primary] = (tagCount[primary] ?: 0) + 1
        }
        // 配额卡太死凑不满 5 就放宽（保底条数之外忽略题材）。
        if (chosen.size < 5) {
            for (s in ranked) {
                if (chosen.size >= 5) break
                if (s !in chosen) chosen.add(s)
            }
        }

        // ⑤ 记录展示历史，只留最近 HISTORY_DAYS 天。
        history[dateKey] = chosen.map { it.seriesId }.toMutableSet()
        while (history.size > HISTORY_DAYS) history.remove(history.keys.first())

        todayPicks = chosen.map { it.seriesId }
        cacheKey = fingerprint
        cacheIds = todayPicks
        return chosen
    }

    /** dateKey 作为种子的确定性洗牌（Fisher–Yates，Random(seed=md5(dateKey))）。 */
    private fun <T> seededShuffle(list: List<T>, key: String): List<T> {
        val md = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        val seed = ((md[0].toLong() and 0xFF) or ((md[1].toLong() and 0xFF) shl 8) or
            ((md[2].toLong() and 0xFF) shl 16) or ((md[3].toLong() and 0xFF) shl 24))
        val rng = java.util.Random(seed)
        val out = list.toMutableList()
        for (i in out.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            out[i] = out[j].also { out[j] = out[i] }
        }
        return out
    }
}
