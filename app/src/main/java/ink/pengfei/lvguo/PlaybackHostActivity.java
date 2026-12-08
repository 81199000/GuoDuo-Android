package ink.pengfei.lvguo;

/**
 * 只为让原样搬来的 media/CompatMediaPlayer.java 能编译：它调了 TV 播放页的一条日志。
 * 手机版播放页在 me.rrmm.guoduo.ui.PlayerScreen，不用这个类。
 */
public final class PlaybackHostActivity {
    private PlaybackHostActivity() {}

    public static void swLog(String message) {
        android.util.Log.d("TVPlayback", message);
    }
}
