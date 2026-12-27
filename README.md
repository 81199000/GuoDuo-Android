<p align="center"><img src="docs/brand/app-icon.png" width="112" alt="果多 · 安卓版图标"></p>

<h1 align="center">果多 · 安卓版</h1>

<p align="center">红果短剧第三方客户端，原生 Jetpack Compose，一个安装包通用手机、折叠屏和平板。<br>开源免费，非官方。</p>

<p align="center"><a href="https://oneduo.app/android"><b>下载 APK</b></a> · <a href="#功能"><b>功能</b></a> · <a href="#常见问题"><b>常见问题</b></a></p>

<p align="center"><a href="https://github.com/81199000/GuoDuo-Android/releases"><img src="https://img.shields.io/github/v/release/81199000/GuoDuo-Android?label=%E7%89%88%E6%9C%AC" alt="最新版本"></a> <a href="LICENSE"><img src="https://img.shields.io/badge/%E8%AE%B8%E5%8F%AF-GPL--3.0-blue" alt="许可 GPL-3.0"></a></p>

<p align="center"><img src="docs/screenshots/home-shelf.jpg" width="320" alt="果多安卓版首页：专辑架"></p>

## 功能

- 专辑架首页，看到哪接着放；也能换成奈飞式首页
- 竖滑追剧，弹幕、分集评论、黑边环境光、画中画、听书模式
- 登录红果账号后，推荐按你的账号来，并同步观看记录和收藏
- 「更多 → 投到电视」：投到果多 TV，从同一集接着播
- 折叠屏半折自动分屏，开合、旋转时播放不中断

<details>
<summary><b>完整功能列表</b></summary>

**首页**
- 专辑架（2.0 起默认）：一排影碟盒左右翻，停下就在盒面上静音放片段；底部胶囊切换继续观看 / 我的追剧 / 各榜单。盒面放到哪，点进去就从哪接着播；退出播放页，盒面从停下的地方接着放。
- 奈飞式首页（设置里可切回）：大海报，整页底色跟着封面主色变；下面一排排横向滑动：继续观看、我的追剧、今日热播 Top 10、各个榜单，每行都能「查看全部」。
- 顶部分区：全部 / 真人剧 / 漫剧 / AI 剧 / 系列剧 / 西饭 / 河马。放不下的收进「类别」菜单。

**搜索**
- 没输入时显示「热门搜索」和「为你推荐」。
- 边打字边出联想；红果 / 西饭 / 河马三个片源切着搜。

**推荐**
- 底部「推荐」页签：竖滑一屏一部，刷到喜欢的直接接着看。

**播放**
- 上下滑切集，左右滑快进快退，长按 2 倍速，双击点赞；双指捏合切「铺满 / 完整画面」，双指左滑进剧集详情，双指右滑回到视频。
- 清晰度：自动 / 1080P / 720P / 480P / 360P，这台设备播不了的档位自动降。
- 黑边环境光：竖屏剧把画面边缘实时延展到两侧（关 / 亮 / 中 / 暗）。
- 「更多」面板：选集、弹幕、倍速、清晰度、沉浸式、画中画、投到电视。
- 弹幕：密度、不透明度、字号、显示行数、显示位置都能调。
- 点赞、评论按钮显示这一集的点赞数和评论数；分集评论滑到底自动加载更多。
- 听书模式：退出 App 后继续出声，通知栏和锁屏可以控制播放（默认关）。

**账号**
- 扫码登录（用另一台手机的红果 App 扫）或手机号登录红果账号。
- 登录后推荐按你的红果账号来，并同步观看记录和收藏（只读，不会改动账号）。

**电视联动（果多 TV）**
- 播放页「更多 → 投到电视」：自动发现同一 Wi‑Fi 里的果多 TV，也能手动填电视上显示的地址；电视从同一集接着播，手机可以接着看别的。
- 绑过的电视记在「设置」里，随时移除。

**电视桌面和壁纸（设置里）**
- **电视桌面**：给安卓电视装第三方开源桌面 [Aerial](https://github.com/pengchujin/aerial-tv)（MIT）。每次从它的官网下载最新版，核对官方签名后再装；设为默认桌面和恢复原桌面都要你确认。电视要先打开 ADB 调试。
- **电视壁纸**：扫一次 Aerial「个性化」里的二维码，就能把手机相册里的图片、视频传到电视桌面；也可以粘贴抖音 / 抖多复制的链接，直接设成壁纸。只在你点「粘贴」时读剪贴板，手机直接访问抖音的公开分享页，不登录、不经过我们的服务器。
- **壁纸广场**：大家上传的横屏、竖屏图片和视频壁纸，点一下传到电视；上传的先审核再公开。也可以分享抖音链接，不用审核，点进去直接播放，看中就设成壁纸；这时链接会发到 oneduo.app 并公开，服务器只保存链接、标题、尺寸、时长和封面，别人观看时由对方手机直接向抖音读取。打开广场时会向 oneduo.app 发送一个本机随机编号（不是硬件号），用来防止重复点赞、限制每天上传数和显示「我上传的」。

**折叠屏 / 平板**

界面只看两样东西：窗口有多大、有没有折痕，不认机型。开合、旋转、分屏时当场重排，播放不中断。

| 窗口 | 导航 | 播放页 |
|---|---|---|
| 窄（宽度 < 600dp）：直板机竖屏、折叠屏合上 | 底部标签栏 | 整屏视频，信息和按钮叠在画面上 |
| 宽：折叠屏展开、平板、横过来的直板机 | 左侧竖栏 | 视频和操作栏分开放；横版的剧在偏方的屏幕上是视频在上，其余是视频在左。可以点「全屏」收起操作栏 |
| 半折叠，折痕竖着（书本） | 左侧竖栏 | 视频在折痕左边，选集在右边，中间让出折痕 |
| 半折叠，折痕横着（立在桌上） | 左侧竖栏 | 视频在上半屏，下半屏是操作台；弹幕可以放到下半屏 |

**我的 / 设置**
- 历史 / 收藏 / 点赞三个页签，历史能只看「看 10 集以上」的剧。
- 设置：默认清晰度、铺满全屏、环境光、听书模式、自动沉浸式、弹幕、绑定的电视、缓存管理。
- 关于：检查更新、这一版的源码下载、取源核心版本、开源致谢。
- 问题反馈：在 App 里提 Bug 或建议，可附截图、录屏和操作日志；「我的反馈」能看处理进度和开发者回复，没复现的可以补充说明。

每个版本的改动见 [Releases](https://github.com/81199000/GuoDuo-Android/releases)，App 里「设置 → 检查更新」也会显示。

</details>

## 下载安装

支持 **Android 8.0 及以上**，一个安装包通用直板机、折叠屏和平板（64 位 / 32 位 ARM）。

1. 手机浏览器打开官网 **[oneduo.app](https://oneduo.app/#android)**，点「下载 APK」（或直接打开 `oneduo.app/android`）。
2. 下载完点安装；第一次装会提示「允许安装未知应用」，按提示给浏览器打开权限。
3. 以后有新版，App 会提示更新，也可以在「设置 → 检查更新」里手动检查。安装包会校验 SHA-256，观看记录和收藏保留。

> 安装包只在 [oneduo.app](https://oneduo.app) / [dl.oneduo.app](https://dl.oneduo.app/guoduo/android/latest.json) 和本仓库发布，其它渠道转发的安装包请自行判断风险。

### 电视版果多 TV

安卓电视 / 盒子用的版本，项目主页 **[GuoDuo TV](https://github.com/81199000/GuoDuo-TV)**。电视上用浏览器或「下载器」打开 `oneduo.app/tv` 下载安装。装好后在手机播放页「更多 → 投到电视」里连接。

## 常见问题

- **某部剧放不了**：部分集数只有 ByteVC2 编码，手机系统解码器不一定支持；或在红果需要解锁。
- **推荐 / 取源全部失败**：红果接口变了。取源核心的修复会自动下发到 App（重开一次 App 即可），不用等新版本；仍不行再等果多更新。
- **占用空间大**：「设置 → 清理缓存」，只清封面缓存，不影响观看记录。
- **找不到电视**：手机和电视要连同一个 Wi‑Fi，电视上的果多 TV 要开着；也可以在「投到电视」里手动输入电视上显示的地址。
- **西饭 / 河马的剧没有弹幕**：这两个片源本身没有弹幕。

## 同系列项目

| 项目 | 说明 | 平台 |
| --- | --- | --- |
| [一键签](https://github.com/81199000/OneDuo) | 把 App 免费装到 iPhone / iPad，到期自动续签 | Windows / Mac |
| [抖多](https://github.com/81199000/DouDuo) | 第三方抖音客户端 | iPhone / iPad |
| [抖多 TV](https://github.com/81199000/DouDuo-TV) | 用遥控器刷抖音 | 安卓电视 / 盒子 |
| [果多](https://github.com/81199000/GuoDuo) | 红果短剧第三方客户端 | iPhone / iPad |
| **果多安卓版**（本项目） | 红果短剧第三方客户端 | 安卓手机 / 折叠屏 / 平板 |
| [果多 TV](https://github.com/81199000/GuoDuo-TV) | 用遥控器看红果短剧 | 安卓电视 / 盒子 / 投影仪 |
| [音多](https://github.com/81199000/YinDuo) | 多平台音乐聚合播放器 | iPhone / Mac |
| [音多安卓版](https://github.com/81199000/YinDuo-Android) | 多平台音乐聚合播放器，目前需要自己构建 | 安卓手机 / 折叠屏 |

所有安装包都在官网 **[oneduo.app](https://oneduo.app)**，这是长期固定入口。觉得好用，欢迎点个 Star。

## 开发

<details>
<summary><b>构建</b></summary>

需要 JDK 17 以上（Android Studio 自带的即可）和 Android SDK 36。

```sh
git clone https://github.com/81199000/GuoDuo-Android.git && cd GuoDuo-Android
./gradlew :app:assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。播放核心 `liblvguo_core.so` 已随仓库提供；想自己从源码编，见 `scripts/build_core.sh`（需要 Rust 和 Android NDK）。

</details>

<details>
<summary><b>目录结构</b></summary>

- `app/src/main/java/me/rrmm/guoduo/`：手机界面（Kotlin、Compose），`ui/Posture.kt` 是窗口和折痕判断
- `app/src/main/java/ink/pengfei/lvguo/`：从果多 TV 原样搬来的取源、账号、存储代码
- `app/src/main/jniLibs/`：播放核心 `liblvguo_core.so`（arm64-v8a / armeabi-v7a）
- `core/`、`scripts/build_core.sh`：播放核心的上游提交号、本地补丁和编译脚本

</details>

## 免责声明

> 本声明说明项目意图与边界，**不构成法律意见，也不能免除法律责任**。

果多是非官方客户端，与红果短剧 / 字节跳动、西饭、河马及任何内容方**没有任何隶属、合作或授权关系**，不存储、不提供任何视频内容，片源均来自各平台接口。接口未公开，随时可能失效。仅供个人学习研究使用，请勿用于商业用途或传播，所有商标归各自权利人所有。

安装包只在 [dl.oneduo.app](https://dl.oneduo.app/guoduo/android/latest.json) 和本仓库发布，App 内「检查更新」会校验 SHA-256；其它渠道转发的安装包请自行判断风险。

## 致谢、上游与许可

果多安卓版参考和使用了以下上游项目，感谢原作者：

- **播放核心**：[Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core)（绿果核心，GPL-3.0）。签名、取流、解密由它的 Rust 核心完成，编译成 `liblvguo_core.so`；对应的上游提交见 `core/LVGUO_CORE_COMMIT`，本地改动见 `core/patches/`，编译脚本 `scripts/build_core.sh`。
- **取源与账号**：`ink/pengfei/lvguo/` 原样取自 [果多 TV](https://github.com/81199000/GuoDuo-TV)，它基于 [Amor5207/lvguo-tv](https://github.com/Amor5207/lvguo-tv)（绿果 TV，GPL-3.0）修改；西饭、河马片源照 [GuoDuo](https://github.com/81199000/GuoDuo) 移植。
- 请求签名与手机号登录参考了 [aston314/hongguo-tv](https://github.com/aston314/hongguo-tv)、[N3urda/hongguoTV](https://github.com/N3urda/hongguoTV)（GPL-3.0）。

完整清单和各依赖的许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

本项目以 [GPL-3.0](LICENSE) 协议开源：你可以自由使用、修改和再分发，但衍生作品同样必须以 GPL-3.0 开源。
