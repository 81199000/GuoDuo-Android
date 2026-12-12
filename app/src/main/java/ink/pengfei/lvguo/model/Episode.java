package ink.pengfei.lvguo.model;

/** 单集 */
public final class Episode {
    public int index;
    public String title;
    public String vid;
    public int durationSec;
    public String cover;
    /** 官方统计（App 详情接口）：本集点赞数 / 评论数；-1 = 接口没给 */
    public long likes = -1;
    public long comments = -1;
    /** RedFruit SaaS playback context. -1 means the album response omitted the field. */
    public int videoPlatform = -1;
    public int videoSeriesIdType = -1;
    public int contentType = -1;
}
