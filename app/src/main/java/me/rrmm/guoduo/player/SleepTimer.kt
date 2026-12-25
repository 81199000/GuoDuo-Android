package me.rrmm.guoduo.player

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 定时关闭（同 iOS HGSleepTimer）：到点，或再看完几集后暂停。
 * 全局一份，换集、换剧、转屏、开合都不丢；不跨 App 重启。只在主线程用。
 */
object SleepTimer {
    val MINUTES = listOf(15, 30, 60, 90)
    val EPISODES = listOf(1, 2, 3, 5)

    sealed interface Mode {
        data object Off : Mode
        data class Minutes(val value: Int) : Mode
        data class Episodes(val value: Int) : Mode
    }

    var mode by mutableStateOf<Mode>(Mode.Off); private set
    var minutesLeft by mutableIntStateOf(0); private set
    var episodesLeft by mutableIntStateOf(0); private set
    /** 每触发一次加 1，播放页据此弹提示 */
    var fired by mutableIntStateOf(0); private set

    val active: Boolean get() = mode != Mode.Off
    val title: String get() = when (mode) {
        Mode.Off -> "定时关闭"
        is Mode.Minutes -> "剩 $minutesLeft 分"
        is Mode.Episodes -> if (episodesLeft == 1) "本集后停" else "剩 $episodesLeft 集"
    }
    fun episodeTitle(n: Int): String = if (n == 1) "本集" else "$n 集"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val holders = LinkedHashSet<PlayerHolder>()
    /** 专辑架盒面上放着的片段：到点一起停 */
    var pauseShelf: () -> Unit = {}

    fun register(h: PlayerHolder) { holders.add(h) }
    fun unregister(h: PlayerHolder) { holders.remove(h) }

    fun set(new: Mode) {
        job?.cancel(); job = null
        mode = new
        android.util.Log.i("GuoDuo", "定时关闭 设置 $new")
        when (new) {
            Mode.Off -> Unit
            is Mode.Episodes -> episodesLeft = new.value
            is Mode.Minutes -> {
                minutesLeft = new.value
                // 按开机时长算：改系统时间、息屏都不影响
                val end = SystemClock.elapsedRealtime() + new.value * 60_000L
                job = scope.launch {
                    while (true) {
                        val left = end - SystemClock.elapsedRealtime()
                        if (left <= 0) break
                        minutesLeft = ((left + 59_999) / 60_000).toInt()
                        delay(left.coerceAtMost(1000))
                    }
                    expire()
                }
            }
        }
    }

    /** 一集放完时调；返回 true = 该停了，别接着放下一集 */
    fun episodeEnded(): Boolean {
        if (mode !is Mode.Episodes) return false
        episodesLeft -= 1
        if (episodesLeft > 0) return false
        finish()
        return true
    }

    private fun expire() {
        pauseShelf()
        val sounding = holders.filter { it.sounding }
        // 本来就停着：安静地关掉，不打扰
        if (sounding.isEmpty()) { mode = Mode.Off; job = null; return }
        sounding.forEach { it.holdForSleep() }
        finish()
    }

    private fun finish() {
        mode = Mode.Off
        fired += 1
        android.util.Log.i("GuoDuo", "定时关闭 触发，暂停")
        job?.cancel(); job = null
    }
}
