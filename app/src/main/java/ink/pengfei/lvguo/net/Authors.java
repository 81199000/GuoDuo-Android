package ink.pengfei.lvguo.net;

import ink.pengfei.lvguo.core.CoreBridge;
import ink.pengfei.lvguo.model.Series;

import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

/** 作者（出品方）主页：资料、作品列表、关注。 */
public final class Authors {
    private Authors() {}

    public static final class Profile {
        public String name = "", avatar = "", intro = "";
        public long fans, likes;
        public boolean canFollow = true, followed;
    }
    public static final class Works {
        public List<Series> items;
        public String cursor = "";
        public boolean more;
    }

    public static Profile profile(String userId) throws Exception {
        JSONObject res = CoreBridge.call("user.profile", new JSONObject().put("userId", userId).put("forceRefresh", true));
        JSONObject box = res.optJSONObject("profile");
        JSONObject user = box == null ? null : box.optJSONObject("ugc_user");
        if (user == null) throw new IOException("作者资料为空");
        Profile p = new Profile();
        JSONObject base = user.optJSONObject("base_info");
        if (base != null) {
            p.name = text(base, "user_name");
            p.avatar = text(base, "expand_user_avatar");
            p.intro = text(base, "description");
        }
        JSONObject rel = user.optJSONObject("user_relation");
        if (rel != null) {
            p.fans = rel.optLong("fans_num");
            p.likes = rel.optLong("recv_digged_count");
            p.canFollow = rel.optBoolean("can_follow", true);
            int type = rel.optInt("relation_type", 1);
            p.followed = type > 1;   // 1 = 没有关系
            android.util.Log.i("Authors", "relation_type=" + type);
        }
        return p;
    }

    public static Works works(String userId, String cursor) throws Exception {
        JSONObject res = CoreBridge.call("user.works", new JSONObject().put("userId", userId).put("cursor", cursor));
        Works w = new Works();
        w.items = Repo.parseSeriesList(res.optJSONArray("items"));
        w.cursor = res.optString("cursor");
        w.more = res.optBoolean("hasMore") && !w.cursor.isEmpty() && !w.cursor.equals(cursor);
        return w;
    }

    public static void follow(String userId, boolean follow) throws Exception {
        CoreBridge.call("user.follow", new JSONObject().put("userId", userId).put("follow", follow));
    }

    private static String text(JSONObject o, String key) { return o.isNull(key) ? "" : o.optString(key).trim(); }
}
