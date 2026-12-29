package me.rrmm.guoduo.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import ink.pengfei.lvguo.App

/**
 * 久看提醒（同电视版、同 iOS HGWatchCare）：连续观看每满 1 小时在画面顶上提示一次
 * （1、2、3 小时……逐次累加），不暂停。停了 10 分钟以上算休息过，重新计时。
 * 计时隔一会儿存一次偏好，换集、换剧、退出再进来都接着算。只在主线程用。
 */
object WatchCare {
    const val KEY = "watch_remind"
    private const val K_MS = "watch_care_ms"
    private const val K_TICK = "watch_care_tick"
    private const val K_SHOWN = "watch_care_shown"

    /** 每满这么多分钟提醒一次 */
    const val STEP_MIN = 60
    /** 停了超过这么久就算「休息过了」 */
    const val BREAK_MS = 10 * 60_000L
    /** 一次心跳最多算这么久：心跳被卡住再回来时，不会一下子跳过提醒点 */
    private const val MAX_DELTA_MS = 5_000L
    private const val SAVE_EVERY_MS = 10_000L

    /** 开关，默认开 */
    var on: Boolean
        get() = App.prefs().getBoolean(KEY, true)
        set(value) { App.prefs().edit().putBoolean(KEY, value).apply() }

    /** 每到一个提醒点加 1，播放页据此弹提示 */
    var fired by mutableIntStateOf(0); private set
    var message = ""; private set

    private var loaded = false
    private var accMs = 0L
    private var lastTick = 0L
    private var shown = 0
    private var savedAt = 0L

    class Step(val accMs: Long, val shown: Int, val dueMinutes: Int)

    /** 纯计算：这一下心跳之后的累计时长、已提醒到第几次、这次要不要提醒（0 = 不用） */
    fun advance(now: Long, lastTick: Long, accMs: Long, shown: Int, stepMin: Int): Step {
        var acc = accMs; var done = shown
        var delta = if (lastTick <= 0) 0 else now - lastTick
        // 停了很久，或者系统时间被往回调了：重新计时
        if (delta < 0 || delta > BREAK_MS) { acc = 0; done = 0; delta = 0 }
        acc += delta.coerceAtMost(MAX_DELTA_MS)
        if (stepMin <= 0) return Step(acc, done, 0)
        val reached = (acc / (stepMin * 60_000L)).toInt()
        return if (reached > done) Step(acc, reached, reached * stepMin) else Step(acc, done, 0)
    }

    /** 「1 小时 30 分钟」这样的时长 */
    fun durationLabel(minutes: Int): String {
        val h = minutes / 60; val m = minutes % 60
        return if (h == 0) "$m 分钟" else if (m == 0) "$h 小时" else "$h 小时 $m 分钟"
    }

    /** 播放器心跳里调，只在真的出着画面时调 */
    fun watching(now: Long = System.currentTimeMillis()) {
        val p = App.prefs()
        if (!loaded) {
            loaded = true
            accMs = p.getLong(K_MS, 0); lastTick = p.getLong(K_TICK, 0); shown = p.getInt(K_SHOWN, 0)
        }
        val step = advance(now, lastTick, accMs, shown, if (on) STEP_MIN else 0)
        accMs = step.accMs; shown = step.shown; lastTick = now
        if (step.dueMinutes > 0) {
            message = "已连续观看 ${durationLabel(step.dueMinutes)}，请适当休息"
            fired += 1
            android.util.Log.i("GuoDuo", "久看提醒 ${step.dueMinutes} 分钟")
        }
        if (step.dueMinutes > 0 || now - savedAt >= SAVE_EVERY_MS || now < savedAt) {
            savedAt = now
            p.edit().putLong(K_MS, accMs).putLong(K_TICK, now).putInt(K_SHOWN, shown).apply()
        }
    }
}
