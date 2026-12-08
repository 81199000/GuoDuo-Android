package ink.pengfei.lvguo;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 全局：设备身份、线程池、偏好设置。
 * 手机版的宿主类；core / net / store / media 这几个包原样取自果多 TV，它们只认这里的 ctx / prefs / io / pool。
 */
public final class App extends Application {

    private static App sInst;
    private static ExecutorService sPool;
    private static ExecutorService sIo;
    private SharedPreferences mPrefs;

    public static volatile String deviceId;
    public static volatile String iid;
    public static volatile String cdid;
    /** 核心没起来时的原因（界面直接显示给用户，不装作正常）。 */
    public static volatile String coreError;

    public static final String UA =
            "com.phoenix.read/74132 (Linux; U; Android 13; zh_CN; 22041211AC; "
                    + "Build/TKQ1.220807.001;tt-ok/3.12.13.20)";

    @Override
    public void onCreate() {
        super.onCreate();
        sInst = this;
        sPool = Executors.newFixedThreadPool(4);
        sIo = Executors.newFixedThreadPool(8);
        mPrefs = getSharedPreferences("lvguo", Context.MODE_PRIVATE);

        deviceId = mPrefs.getString("device_id", null);
        if (deviceId == null) {
            deviceId = String.valueOf(1000000000000000L + (long) (Math.random() * 8999999999999999L));
            mPrefs.edit().putString("device_id", deviceId).apply();
        }
        iid = deviceId;
        cdid = deviceId;
        try {
            ink.pengfei.lvguo.media.PlaybackCompatibility.initialize();
            ink.pengfei.lvguo.core.CoreBridge.init(this);
            if (ink.pengfei.lvguo.core.CoreBridge.mediaBaseUrl().isEmpty()) coreError = "取源核心没有启动成功";
            ink.pengfei.lvguo.net.LibrarySync.init();
        } catch (Throwable error) {
            coreError = "取源核心加载失败：" + error.getMessage();
            android.util.Log.e("GuoDuo", "core init failed", error);
        }
    }

    public static Context ctx() { return sInst; }

    public static ExecutorService pool() { return sPool; }

    /** IO 密集任务（网络、磁盘）。与 pool 分开，避免下载把接口请求饿死。 */
    public static ExecutorService io() { return sIo; }

    public static SharedPreferences prefs() { return sInst.mPrefs; }
}
