package app.iduanju.ui.category

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.graphicsLayer
import app.iduanju.core.hongguo.HGFilterOption
import app.iduanju.core.hongguo.HGFilterRow
import app.iduanju.ui.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.iduanju.IdjApp
import app.iduanju.core.hongguo.HGPanel
import app.iduanju.core.hongguo.HGRankGenre
import app.iduanju.core.hongguo.HGRankSub
import app.iduanju.core.hongguo.HGSeries
import app.iduanju.ui.home.HomeFmt
import app.iduanju.ui.home.rootBottomInset
import app.iduanju.ui.theme.IdjThemeColors
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope

/** ui-redesign 01–03 (iOS CategoryView twin): 榜单 = segmented 剧种 + chips + top-3 posters + ranked rows;
 *  筛选找片 = card panel that collapses into a sticky glass strip. */
@Composable
fun CategoryScreen(onOpenDetail: (String) -> Unit, onSearch: (() -> Unit)? = null) {
    val c = IdjThemeColors
    val ia = IdjApp.instance
    val go = app.iduanju.ui.LocalNavigate.current
    val vm: CategoryState = androidx.lifecycle.viewmodel.compose.viewModel()
    val scope = vm.scope
    var filterMode by vm.filterMode
    var selectedRankPluginId by vm.rankPluginId
    var selectedFilterPluginId by vm.filterPluginId
    var selectedGroup by vm.selectedGroup
    var selectedCatId by vm.selectedCatId
    // 当前选中片源的榜单分类。仓库按插件分槽，并在插件版本变化时自动重拉。
    val rankCats: List<app.iduanju.core.hongguo.VideoCategory> =
        PluginCategoryRepository.peek(selectedRankPluginId)
    var panel by vm.panel
    var panelErr by vm.panelErr
    val selected = vm.selected
    val names = vm.names
    val items = vm.items
    var nextOffset by vm.nextOffset
    var session by vm.session
    var hasMore by vm.hasMore
    var loading by vm.loading
    var err by vm.err
    var gen by vm.gen
    var panelGen by vm.panelGen

    val adult = ia.settings.adultVisible
    val videoPlugins by remember(adult) {
        derivedStateOf {
            ia.plugins.videoPlugins(adult).sortedByDescending { p ->
                (if (!p.adult) 4 else 0) + (if (ia.plugins.hasCapability(p.id, "peopleRank")) 2 else 0) + (if (p.type == "shortdrama") 1 else 0)
            }
        }
    }
    // 只读仓库快照：以前这里对每个插件调 videoPluginCats()，缓存未命中时会同步打网络，
    // 而它位于 derivedStateOf 里，等于在测量/重组阶段做 IO。
    val rankPlugins by remember(adult) {
        derivedStateOf {
            val ranked = videoPlugins.filter { p ->
                PluginCategoryRepository.peek(p.id).any { it.isRank }
            }
            if (ranked.isNotEmpty()) ranked else videoPlugins
        }
    }
    val filterPlugins by remember(adult) {
        derivedStateOf { ia.plugins.videoPlugins(adult, "filterPanel").sortedBy { it.adult } }
    }
    // 换源名单与首页片源列表保持一致：首页的每个插件源都应能在这里切换榜单。
    val allRankPlugins by remember(adult) { derivedStateOf { ia.plugins.videoPlugins(adult) } }
    val activeRankPlugin = rankPlugins.firstOrNull { it.id == selectedRankPluginId }
        ?: allRankPlugins.firstOrNull { it.id == selectedRankPluginId }
        ?: rankPlugins.firstOrNull()
    val activeFilterPlugin = filterPlugins.firstOrNull { it.id == selectedFilterPluginId } ?: filterPlugins.firstOrNull()

    // 纯计算，不需要 derivedStateOf：rankCats 已经是仓库里的稳定快照，key 变化时重算即可。
    val effectiveRankCats = remember(selectedRankPluginId, rankCats) {
        val ranked = rankCats.filter { it.isRank }
        if (ranked.isNotEmpty()) ranked else rankCats
    }

    // key 必须跟随片源，否则切源后 rankGroups 还停留在上一个源的分类组。
    // 只做筛选/分组这类纯计算，不再包 derivedStateOf：仓库给的是稳定快照，
    // 之前包一层 derivedStateOf + joinToString 签名，等于每次重组都全量扫一遍分类表。
    val rankGroups = remember(selectedRankPluginId, effectiveRankCats) {
        run {
            val cats = effectiveRankCats
            val hasExplicit = cats.any { !it.group.isNullOrBlank() }
            val out = ArrayList<String>()
            if (hasExplicit) {
                for (cat in cats) {
                    val g = cat.group?.trim().orEmpty()
                    if (g.isNotEmpty() && g !in out) out.add(g)
                }
            } else {
                for (cat in cats) {
                    val dot = cat.name.indexOf('·')
                    if (dot > 0) {
                        val g = cat.name.substring(0, dot)
                        if (g !in out) out.add(g)
                    }
                }
            }
            out
        }
    }
    val visibleRankSubs = remember(selectedRankPluginId, effectiveRankCats, rankGroups, selectedGroup) {
        val cats = effectiveRankCats
        if (rankGroups.isEmpty()) cats
        else {
            val g = if (selectedGroup in rankGroups) selectedGroup else rankGroups.firstOrNull().orEmpty()
            if (cats.any { !it.group.isNullOrBlank() }) cats.filter { it.group?.trim() == g }
            else cats.filter { it.name.startsWith("$g·") }
        }
    }
    val activeRankCat = visibleRankSubs.firstOrNull { it.id == selectedCatId } ?: visibleRankSubs.firstOrNull()
    /**
     * 当前片源的默认榜单分类。
     *
     * 分类是异步到达的：分类还没到时直接返回 null，让首次请求走 `listBoard("")`（插件默认榜单），
     * 避免先闪一下「无榜单」提示。这里只读缓存，不额外触发网络。
     */
    val rankCatOrFallback: app.iduanju.core.hongguo.VideoCategory? = activeRankCat
        ?: effectiveRankCats.firstOrNull()
        ?: rankCats.firstOrNull { it.id.contains("hot_search") || it.isRank }
    fun shortLabel(cat: app.iduanju.core.hongguo.VideoCategory): String =
        if (rankGroups.isNotEmpty() && '·' in cat.name) cat.name.substringAfter('·') else cat.name

    fun load(reset: Boolean) {
        // 只有 paging 需要防抖；reset 一定放行（分类/源/筛选变化都要立刻换数据）。
        if (loading && !reset) return
        if (reset) { items.clear(); nextOffset = 0; session = null; hasMore = false; gen++ }
        val myGen = gen
        val isFilter = filterMode
        val selectedIds = selected.values.filter { it.isNotEmpty() }.sorted()
        val seenIds = items.mapNotNull { app.iduanju.core.plugin.PluginVideo.parseSid(it.seriesId)?.second }
        val requestOffset = nextOffset
        val requestSession = session
        val rPid = activeRankPlugin?.id
        val fPid = activeFilterPlugin?.id
        val catId = rankCatOrFallback?.id.orEmpty()
        if (!isFilter && rPid == null) return
        if (isFilter && fPid == null) return
        loading = true; err = null
        scope.launch {
            try {
                val p = withContext(Dispatchers.IO) {
                    if (!isFilter) {
                        val prov = ia.plugins.video(rPid!!)
                        val pageNo = if (reset) 1 else maxOf(2, seenIds.size / 12 + 1)
                        // 分类缓存由 PluginCategoryRepository 统一写入，这里只取数据。
                        prov.listBoard(catId, page = pageNo, offset = if (reset) null else requestOffset, sessionId = requestSession, seenIds = seenIds)
                    } else {
                        ia.plugins.video(fPid!!).filteredList(selectedIds, requestOffset, requestSession, seenIds)
                    }
                }
                if (myGen != gen) return@launch
                val seen = items.mapTo(HashSet()) { it.seriesId }
                val fresh = p.items.filter { seen.add(it.seriesId) }
                items.addAll(fresh)
                nextOffset = p.nextOffset ?: (nextOffset + fresh.size)
                session = p.sessionId
                hasMore = p.hasMore && fresh.isNotEmpty()
            } catch (e: Exception) { if (myGen == gen) err = e.message ?: "加载失败" }
            if (myGen == gen) loading = false
        }
    }

    suspend fun ensureRankCategories(pid: String) {
        val loaded = PluginCategoryRepository.load(pid)
        // 加载期间用户可能已经切到别的源：这份分类属于旧源，不能拿它去改当前源的选中项。
        if (pid != activeRankPlugin?.id) return
        val eff = loaded.filter { it.isRank }.ifEmpty { loaded }
        val hasExplicit = eff.any { !it.group.isNullOrBlank() }
        val groups = ArrayList<String>()
        if (hasExplicit) {
            for (cat in eff) {
                val g = cat.group?.trim().orEmpty()
                if (g.isNotEmpty() && g !in groups) groups.add(g)
            }
        } else {
            for (cat in eff) {
                val dot = cat.name.indexOf('·')
                if (dot > 0) {
                    val g = cat.name.substring(0, dot)
                    if (g !in groups) groups.add(g)
                }
            }
        }
        if (groups.isNotEmpty() && selectedGroup !in groups) selectedGroup = groups.first()
        val subs = if (groups.isEmpty()) eff else if (hasExplicit) eff.filter { it.group?.trim() == selectedGroup } else eff.filter { it.name.startsWith("${selectedGroup}·") }
        if (subs.isNotEmpty() && subs.none { it.id == selectedCatId }) selectedCatId = subs.first().id
    }

    suspend fun loadPanel() {
        val fPid = activeFilterPlugin?.id ?: run { panel = null; return }
        val selectedGenre = selected["genre"] ?: ""
        val token = ++panelGen
        panelErr = null
        try {
            val fresh = withContext(Dispatchers.IO) { ia.plugins.video(fPid).filterPanel(selectedGenre) }
            // 三重校验：代次（新请求）、流派（新筛选）、**插件 id**（切源）。
            // 之前缺插件校验，切到 B 源时 A 源飞行中的 filterPanel 会直接落到 panel 上，
            // 出现「B 的标题 + A 的筛选面板」。
            if (token == panelGen &&
                selectedGenre == (selected["genre"] ?: "") &&
                fPid == activeFilterPlugin?.id
            ) {
                panel = fresh
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            if (token == panelGen && fPid == activeFilterPlugin?.id) panelErr = e.message
        }
    }

    /**
     * 首页当前源变化时同步过来（首页切源 → 榜单跟着切）。
     *
     * key 用「插件 id 列表的拼接串」而不是 `allRankPlugins` 本身：
     * 那是一个 `derivedStateOf { videoPlugins(adult) }`，每次求值都会 `filter{}.sortedBy{}`
     * 造一个新 List，以它为 key 会让 effect 在插件列表微调时反复重启，
     * 重启瞬间 `selectedRankPluginId` 可能正被上一次改写，出现「覆盖→重启→再覆盖」的窗口。
     */
    val rankPluginIds = remember(adult) {
        derivedStateOf { ia.plugins.videoPlugins(adult).map { it.id } }
    }
    // 记下上一次看到的首页源，用来区分「首页换源」和「本页自己的写入触发的重组」。
    var lastHomeSource by remember { mutableStateOf(app.iduanju.ui.home.HomeActiveSource.pluginId) }
    LaunchedEffect(app.iduanju.ui.home.HomeActiveSource.pluginId, rankPluginIds.value) {
        val home = app.iduanju.ui.home.HomeActiveSource.pluginId
        // 首页换了源 = 用户明确换了上下文，允许重新跟随。
        // 之前拆成两个 effect 都监听同一个 key，执行先后不确定，
        // 会出现「清零 → 跟随」和「跟随 → 清零」两种结果，行为不稳定。这里合并成一处。
        if (home != lastHomeSource) {
            lastHomeSource = home
            vm.userPickedRankSource = false
        }
        if (home == null) return@LaunchedEffect
        if (home !in rankPluginIds.value) return@LaunchedEffect
        if (home == selectedRankPluginId) return@LaunchedEffect
        // 用户在本页手动换过源就尊重他的选择，不再被首页覆盖。
        if (vm.userPickedRankSource) return@LaunchedEffect
        selectedRankPluginId = home
        selectedGroup = ""
        selectedCatId = ""
        vm.loadedKey = null
    }

    /**
     * 榜单加载的**唯一**入口。
     *
     * 分类先就位、再按分类发第一次请求，所以首屏只有一次网络请求：
     * 旧写法用 `rankCatOrFallback == null` 先拉 `listBoard("")`，分类回来后再换 key 拉第二次，
     * 第一次只能靠 gen 在结果层作废，底层请求照跑不误。
     *
     * `ensureRankCategories` 放在这里而不是另外的 effect 里：两处并行会让「分类到位」和
     * 「发请求」的先后顺序依赖调度，偶发回退成两次请求。
     */
    LaunchedEffect(activeRankPlugin?.id, activeFilterPlugin?.id) {
        val pid = activeRankPlugin?.id ?: return@LaunchedEffect
        if (selectedRankPluginId != pid) {
            // 切源只重置选择状态；重新加载交给下面的 loadedKey 驱动，避免新分类到达前后白屏两次。
            selectedRankPluginId = pid
            selectedGroup = ""
            selectedCatId = ""
        }
        if (!filterMode && !PluginCategoryRepository.isFresh(pid)) ensureRankCategories(pid)
        if (filterMode) {
            val fPid = activeFilterPlugin?.id ?: return@LaunchedEffect
            if (selectedFilterPluginId != fPid) {
                selectedFilterPluginId = fPid
                selected.clear(); names.clear(); panel = null
                vm.loadedKey = null
            }
        }
    }

    LaunchedEffect(filterMode, activeRankPlugin?.id, activeFilterPlugin?.id, selectedGroup, rankCatOrFallback?.id) {
        val activePid = if (filterMode) activeFilterPlugin?.id else activeRankPlugin?.id
        if (activePid == null) return@LaunchedEffect
        val key = "$filterMode/$activePid/$selectedGroup/${rankCatOrFallback?.id}"
        if (vm.loadedKey == key) return@LaunchedEffect
        if (filterMode && panel == null) loadPanel()
        if (!filterMode || panel != null) {
            vm.loadedKey = key
            load(true)
        }
    }
    val grid = vm.grid
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (hasMore && !loading && last >= grid.layoutInfo.totalItemsCount - 4) load(false)
        }
    }
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 6 } }
    val collapsed by remember { derivedStateOf { filterMode && panel != null && grid.firstVisibleItemIndex >= 2 } }

    fun selectOption(row: HGFilterRow, value: String) {
        if (row.type == "genre") {
            selected.clear(); names.clear(); if (value.isNotEmpty()) { selected["genre"] = value; names["genre"] = row.items.firstOrNull { it.id == value }?.name ?: "" }
            gen++; items.clear(); hasMore = false; panel = null
            scope.launch { loadPanel(); if (panel != null) load(true) }
        } else {
            if (value.isEmpty()) { selected.remove(row.type); names.remove(row.type) }
            else { selected[row.type] = value; names[row.type] = row.items.firstOrNull { it.id == value }?.name ?: "" }
            load(true)
        }
    }
    fun resetAll() { selected.clear(); names.clear(); gen++; items.clear(); panel = null; scope.launch { loadPanel(); if (panel != null) load(true) } }
    val picks by remember { derivedStateOf {
        panel?.rows?.mapNotNull { r -> selected[r.type]?.takeIf { it.isNotEmpty() }?.let { id -> r.type to (r.items.firstOrNull { it.id == id }?.name ?: names[r.type] ?: "") } }?.filter { it.second.isNotEmpty() } ?: emptyList()
    } }
    val cols = LocalLayoutMetrics.current.posterCols
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    DSPage(glow = !scrolled) {
        LazyVerticalGrid(GridCells.Fixed(cols), Modifier.fillMaxSize().statusBarsPadding(), state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = rootBottomInset() + 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            item("tabs", full, "tabs") {
                // 榜单模式下允许切到任意已安装插件（不只是「有榜单分类」的那几个）；
                // 筛选模式下仍然只有支持 filterPanel 的插件才有意义。
                val switcherPlugins: List<app.iduanju.plugin.PluginStore.Installed> =
                    if (filterMode) filterPlugins else {
                        val head = listOfNotNull(activeRankPlugin)
                        (head + allRankPlugins.filter { it.id != activeRankPlugin?.id }).distinctBy { it.id }
                    }
                val currentPlugin = if (filterMode) activeFilterPlugin else activeRankPlugin
                var menuOpen by remember { mutableStateOf(false) }
                var showAllSources by remember(menuOpen) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnderlineTabs(listOf(false, true), filterMode, { if (it) "筛选找片" else "榜单" }, onSelect = { if (it != filterMode) filterMode = it },
                        modifier = Modifier.padding(start = 4.dp).weight(1f))
                    if (switcherPlugins.size > 1 && currentPlugin != null) {
                        // 换源入口改用首页同款胶囊（原来是一个普通 GlassButton + 原生 DropdownMenu，
                        // 与首页顶栏、其余页面的材质和层级都不统一）。
                        Box {
                            app.iduanju.ui.home.HomePickerCapsule(
                                title = currentPlugin.name,
                                subLabel = if (switcherPlugins.size > 1) "${switcherPlugins.size} 个片源" else null,
                                onClick = { menuOpen = true },
                                onOpenList = { menuOpen = true },
                                // 本页位于根 backdrop 录制区内部，不能回退采样根 backdrop（会自采）。
                                // 列表页的换源胶囊用静态烟熏玻璃，和其它控件观感一致。
                                liveLiquid = false,
                            )
                            GlassMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                // 插件多时菜单会撑出屏幕：限高 + 可滚动。
                                scroll = true,
                            ) {
                                // 超过 8 个先折叠，避免一次性构建几十个菜单项（与首页顶栏一致）。
                                val shown = if (showAllSources || switcherPlugins.size <= 8) switcherPlugins else switcherPlugins.take(8)
                                shown.forEachIndexed { i, p ->
                                    val on = p.id == currentPlugin.id
                                    GlassMenuItem(
                                        text = p.name,
                                        selected = on,
                                        staggerIndex = i,
                                        onClick = {
                                            menuOpen = false
                                            if (on) return@GlassMenuItem
                                            if (filterMode) selectedFilterPluginId = p.id else {
                                                selectedRankPluginId = p.id
                                                selectedGroup = ""
                                                selectedCatId = ""
                                                vm.loadedKey = null
                                                // 用户主动选了源，之后首页切源不再覆盖这个选择。
                                                vm.userPickedRankSource = true
                                            }
                                        },
                                    )
                                }
                                if (!showAllSources && switcherPlugins.size > 8) {
                                    GlassMenuItem(
                                        text = "显示全部 ${switcherPlugins.size} 个片源",
                                        staggerIndex = shown.size,
                                        onClick = { showAllSources = true },
                                    )
                                }
                            }
                        }
                    }
                    if (onSearch != null) RoundIconButton(Icons.Rounded.Search, "搜索", size = 40.dp, onClick = onSearch)
                }
            }
            val count = items.size
            if (!filterMode) {
                if (rankPlugins.isEmpty()) {
                    item("emptyPlugins", full, "empty") {
                        Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            EmptyState("暂未安装片源插件", note = "App 不再内置第三方片源，请先到「我的 → 插件」安装视频或短剧插件。", icon = Icons.Rounded.FilterList)
                            GlassButton("前往插件管理") { go("plugins") }
                        }
                    }
                } else {
                    item("rankhead", full, "rankhead") {
                        Column {
                            if (rankGroups.isNotEmpty()) {
                                SegmentedTabs(rankGroups, if (selectedGroup in rankGroups) selectedGroup else rankGroups.first(), { it }, { g ->
                                    selectedGroup = g
                                    val eff = effectiveRankCats
                                    val subs = if (eff.any { !it.group.isNullOrBlank() }) eff.filter { it.group?.trim() == g } else eff.filter { it.name.startsWith("$g·") }
                                    if (subs.isNotEmpty()) selectedCatId = subs.first().id
                                }, Modifier.padding(top = 22.dp))
                            }
                            // 分类已就位但一个榜单都没有，或加载结束仍没有分类：
                            // 两种情况都说明「这个源没有榜单」，必须给出可操作的提示，否则页面一片空白。
                            val noRankHere = visibleRankSubs.isEmpty() && !loading && err == null &&
                                (rankCats.isNotEmpty() || PluginCategoryRepository.isResolved(activeRankPlugin?.id.orEmpty()))
                            if (noRankHere) {
                                Text(
                                    "「${activeRankPlugin?.name ?: ""}」没有提供榜单分类，可在右侧切换其他片源。",
                                    color = c.secondary, fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 14.dp),
                                )
                            }
                            if (visibleRankSubs.isNotEmpty()) {
                                ChipRow(visibleRankSubs, activeRankCat ?: visibleRankSubs.first(), { shortLabel(it) }, { selectedCatId = it.id }, start = 0.dp, modifier = Modifier.padding(top = if (rankGroups.isEmpty()) 18.dp else 12.dp))
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                    if (count > 0) {
                        item("top3", full, "top3") {
                            val topCount = minOf(count, 3)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (i in 0 until topCount) {
                                    Box(Modifier.weight(1f)) { PosterCell(items[i], i + 1, onOpen = onOpenDetail) }
                                }
                                repeat(3 - topCount) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    items((count - 3).coerceAtLeast(0), key = { items[it + 3].seriesId }, span = { full() }, contentType = { "rank" }) { i ->
                        Column(Modifier.padding(top = if (i == 0) 12.dp else 0.dp)) {
                            if (i > 0) Hairline()
                            RankRow(items[i + 3], i + 4, onOpenDetail)
                        }
                    }
                    if (count == 0 && err == null && (loading || vm.loadedKey == null)) {
                        items(cols, key = { "skeleton$it" }, contentType = { "skeleton" }) { PosterSkeleton(Modifier.padding(bottom = 12.dp)) }
                        items(5, key = { "rowSkeleton$it" }, span = { full() }, contentType = { "rowSkeleton" }) { RowSkeleton(thumb = 62.dp) }
                    }
                }
            } else {
                if (filterPlugins.isEmpty()) {
                    item("emptyFilterPlugins", full, "empty") {
                        Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            EmptyState("暂无支持筛选找片的插件", note = "安装支持多维筛选（filterPanel）的插件后即可在此按题材找片。", icon = Icons.Rounded.FilterList)
                            GlassButton("前往插件管理") { go("plugins") }
                        }
                    }
                } else {
                    item("panel", full, "panel") {
                        Column(Modifier.padding(top = 22.dp, bottom = 16.dp)) {
                            val p = panel
                            when {
                                p != null -> FilterPanel(p, selected, picks, ::selectOption, onRemove = { t -> p.rows.firstOrNull { it.type == t }?.let { selectOption(it, "") } }, onReset = ::resetAll)
                                panelErr != null -> ErrorState("加载失败", note = panelErr) { scope.launch { loadPanel(); if (panel != null) load(true) } }
                                else -> SkeletonBlock(Modifier.fillMaxWidth().height(230.dp), 20.dp)
                            }
                        }
                    }
                    items(count, key = { items[it].seriesId }, contentType = { "poster" }) { i ->
                        val s = items[i]
                        PosterCell(s, null, s.tags.take(2).joinToString(" · ").ifEmpty { null }, onOpenDetail, Modifier.padding(bottom = 16.dp))
                    }
                    if (count == 0 && loading) items(cols * 2, key = { "skeleton$it" }, contentType = { "skeleton" }) { PosterSkeleton(Modifier.padding(bottom = 16.dp)) }
                }
            }
            item("footer", full, "footer") {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    when {
                        err != null && items.isEmpty() -> ErrorState("加载失败", note = err) { load(true) }
                        loading -> if (items.isNotEmpty()) GlassSpinner(size = 24.dp)
                        err != null -> GlassTextButton("$err · 点击重试", color = c.secondary, fontSize = 13.sp) { load(false) }
                        !hasMore && items.isNotEmpty() -> Text("没有更多了", color = c.tertiary, fontSize = 12.sp)
                    }
                }
            }
        }
        // `.topfade`
        Box(Modifier.statusBarsPadding().fillMaxWidth().height(if (collapsed) 70.dp else 24.dp).graphicsLayer { alpha = if (scrolled) 1f else 0f }
            .background(remember(c.bg) { Brush.verticalGradient(0f to c.bg, 0.42f to c.bg, 1f to c.bg.copy(alpha = 0f)) }))
        AnimatedVisibility(collapsed, Modifier.statusBarsPadding().padding(horizontal = 12.dp).padding(top = 2.dp),
            enter = slideInVertically(DS.panel()) { -it } + fadeIn(Motion.fade()), exit = slideOutVertically(DS.panel()) { -it } + fadeOut(Motion.fade())) {
            StickyStrip(picks.map { it.second }) { scope.launch { grid.animateScrollToItem(0) } }
        }
    }
}

@Composable
private fun FilterPanel(p: HGPanel, selected: Map<String, String>, picks: List<Pair<String, String>>, onSelect: (HGFilterRow, String) -> Unit,
                        onRemove: (String) -> Unit, onReset: () -> Unit) {
    val c = IdjThemeColors
    Column(Modifier.fillMaxWidth().dsCard(20.dp).padding(start = 14.dp, top = 14.dp)) {
        p.rows.firstOrNull { it.type == "genre" }?.let { row ->
            val opts = listOf(HGFilterOption("", "全部")) + row.items
            SegmentedTabs(opts, opts.firstOrNull { it.id == (selected["genre"] ?: "") } ?: opts[0], { it.name }, { onSelect(row, it.id) },
                Modifier.padding(end = 14.dp, bottom = 8.dp))
        }
        p.rows.filter { it.type != "genre" }.forEach { row ->
            val opts = listOf(HGFilterOption("", "全部")) + row.items
            val cur = opts.firstOrNull { it.id == (selected[row.type] ?: "") } ?: opts[0]
            val useDropdown = row.type == "year" || row.name.contains("年份") || row.name.contains("年代")
            Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(row.name, color = c.tertiary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.widthIn(min = 36.dp).padding(end = 6.dp))
                if (useDropdown) {
                    var open by remember(row.type) { mutableStateOf(false) }
                    val isAll = cur.id.isEmpty()
                    Box {
                        Row(
                            Modifier.heightIn(min = 32.dp).clip(CircleShape)
                                .background(if (isAll) c.glass else c.accent)
                                .pressClick(label = "选择${row.name}") { open = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text(if (isAll) "全部${row.name}" else cur.name, color = if (isAll) c.text else c.onAccent, fontSize = 13.sp, fontWeight = if (isAll) FontWeight.Medium else FontWeight.SemiBold)
                            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = if (isAll) c.secondary else c.onAccent)
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = open,
                            onDismissRequest = { open = false },
                            modifier = Modifier.heightIn(max = 360.dp),
                        ) {
                            opts.forEach { opt ->
                                val label = if (opt.id.isEmpty()) "全部${row.name}" else opt.name
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(label, color = if (opt.id == cur.id) c.accent else c.text, fontWeight = if (opt.id == cur.id) FontWeight.SemiBold else FontWeight.Normal) },
                                    onClick = { open = false; onSelect(row, opt.id) },
                                )
                            }
                        }
                    }
                    if (!isAll) {
                        Box(Modifier.padding(start = 4.dp).size(28.dp).clip(CircleShape).pressClick(label = "清除${row.name}") { onSelect(row, "") }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, null, Modifier.size(14.dp), tint = c.tertiary)
                        }
                    }
                } else {
                    ChipRow(opts, cur, { it.name }, { onSelect(row, it.id) },
                        neutral = { it.id.isEmpty() }, start = 0.dp)
                }
            }
        }
        Hairline(Modifier.padding(top = 6.dp))
        Row(Modifier.heightIn(min = 48.dp).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("已选", color = c.tertiary, fontSize = 13.sp)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (picks.isEmpty()) Text("全部剧集", color = c.tertiary, fontSize = 13.sp)
                picks.forEach { (t, name) ->
                    Row(Modifier.heightIn(min = 28.dp).clip(CircleShape).background(c.glass).testTag("filter.pick.$name").pressClick(label = "移除 $name") { onRemove(t) }
                        .padding(start = 9.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(name, color = c.text, fontSize = 12.sp)
                        Icon(Icons.Rounded.Close, null, Modifier.size(10.dp), tint = c.tertiary)
                    }
                }
            }
            Row(Modifier.graphicsLayer { alpha = if (picks.isEmpty()) 0.4f else 1f }.testTag("filter.reset").pressClick(enabled = picks.isNotEmpty(), label = "重置", onClick = onReset)
                .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Rounded.Refresh, null, Modifier.size(14.dp), tint = c.accent)
                Text("重置", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun StickyStrip(names: List<String>, onExpand: () -> Unit) {
    val c = IdjThemeColors
    Row(Modifier.fillMaxWidth().ymControlSurface(RoundedCornerShape(23.dp), floating = true).pointerInput(Unit) {}.heightIn(min = 46.dp).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.FilterList, null, Modifier.size(17.dp), tint = c.accent)
        Text(if (names.isEmpty()) "全部剧集" else names.joinToString(" · "), Modifier.weight(1f, fill = false), color = c.text, fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (names.isNotEmpty()) Box(Modifier.defaultMinSize(18.dp, 18.dp).clip(CircleShape).background(c.accent).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
            Text("${names.size}", color = c.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.heightIn(min = 32.dp).clip(CircleShape).background(c.glass).testTag("filter.expand").pressClick(label = "展开筛选", onClick = onExpand).padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("展开", color = c.secondary, fontSize = 13.sp)
            Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(16.dp), tint = c.secondary)
        }
    }
}

/** Grid / shelf cell (`.cell`): poster + 14 sp title + 12 sp subtitle. */
@Composable
internal fun PosterCell(s: HGSeries, rank: Int?, subtitle: String? = null, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = IdjThemeColors
    Column(modifier.pressClick(0.97f, label = s.title) {
        app.iduanju.data.Catalog.rememberPreview(s.seriesId, s.title, s.cover)
        onOpen(s.seriesId)
    }) {
        PosterArt(s.cover, Modifier.fillMaxWidth().aspectRatio(3f / 4f), rank = rank, badge = HomeFmt.progress(s)?.let { DS.spaced(it) })
        Text(s.title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
        val sub = subtitle ?: if (s.playCount > 0) DS.count(s.playCount) + "热度" else HomeFmt.meta(s)
        if (sub.isNotEmpty()) Text(sub, color = c.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Ranked row from #4 (`.rrow`): numeral · 62×84 poster · title, tags, episodes + heat. */
@Composable
internal fun RankRow(s: HGSeries, rank: Int, onOpen: (String) -> Unit) {
    val c = IdjThemeColors
    Row(Modifier.fillMaxWidth().pressClick(0.98f, label = s.title) {
        app.iduanju.data.Catalog.rememberPreview(s.seriesId, s.title, s.cover)
        onOpen(s.seriesId)
    }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { RankNumeral(rank) }
        Box(Modifier.size(62.dp, 84.dp).clip(RoundedCornerShape(9.dp)).background(c.glass)) {
            AsyncImage(s.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f)) {
            Text(s.title, color = c.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val tags = (s.tags + if (s.isNew) listOf("新剧") else emptyList()).take(3)
            if (tags.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { tags.forEach { DSTag(it) } }
            Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                HomeFmt.progress(s)?.let { Text(DS.spaced(it), color = c.secondary, fontSize = 12.sp) }
                if (s.playCount > 0) {
                    Icon(Icons.Rounded.LocalFireDepartment, null, Modifier.size(12.dp), tint = c.accentWarm)
                    Text(DS.count(s.playCount), color = c.accentWarm, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Board grids (BoardScreen) use the same redesigned cell. */
@Composable
internal fun NumberedPosterCell(s: HGSeries, rank: Int?, onOpen: (String) -> Unit) = PosterCell(s, rank, null, onOpen, Modifier.padding(bottom = 16.dp))


class CategoryState : androidx.lifecycle.ViewModel() {
    val scope get() = viewModelScope
    val filterMode = mutableStateOf(app.iduanju.BuildConfig.DEBUG && app.iduanju.ui.UiEvidence.page == "filter")
    val rankPluginId = mutableStateOf("")
    /** 用户是否在榜单页里手动换过源；换过之后就不再被首页源覆盖。 */
    var userPickedRankSource = false
    val filterPluginId = mutableStateOf("")
    val selectedGroup = mutableStateOf("")
    val selectedCatId = mutableStateOf("")
    val panel = mutableStateOf<HGPanel?>(null)
    val panelErr = mutableStateOf<String?>(null)
    val selected = androidx.compose.runtime.mutableStateMapOf<String, String>()
    val names = androidx.compose.runtime.mutableStateMapOf<String, String>()
    val items = androidx.compose.runtime.mutableStateListOf<HGSeries>()
    val nextOffset = androidx.compose.runtime.mutableIntStateOf(0)
    val session = mutableStateOf<String?>(null)
    val hasMore = mutableStateOf(false)
    val loading = mutableStateOf(false)
    val err = mutableStateOf<String?>(null)
    val gen = androidx.compose.runtime.mutableIntStateOf(0)
    val panelGen = androidx.compose.runtime.mutableIntStateOf(0)
    var loadedKey: String? = null
    val grid = androidx.compose.foundation.lazy.grid.LazyGridState()
}
