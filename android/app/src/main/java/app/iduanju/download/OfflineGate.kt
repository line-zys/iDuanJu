package app.iduanju.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 离线模式总闸。开启后：详情页只读本地索引、播放器只播已缓存集、取流/预取全部跳过，
 * 网络失败不再冒泡成错误弹窗（见 PlayerSession.load 与 DetailScreen 的 LaunchedEffect）。
 */
object OfflineGate {
    private val state = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = state

    fun set(on: Boolean) { state.value = on }

    fun isOn(): Boolean = state.value

    /** 离线模式下不允许发起任何在线解析。 */
    fun blocked(): Boolean = state.value
}
