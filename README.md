# 果多安卓版

红果短剧的第三方手机客户端，与 iOS 版果多、果多 TV 是同一套东西的安卓手机端。
一个安装包同时适配直板机、折叠屏和平板，按当前窗口自动排版，不需要按机型选包。

## 自动适配规则

界面只看两样东西：窗口有多大、有没有折痕（`ui/Posture.kt`）。不认机型。

| 窗口 | 导航 | 播放页 |
|---|---|---|
| 窄（宽度 < 600dp）：直板机竖屏、折叠屏合上 | 底部标签栏 | 整屏视频，信息和按钮叠在画面上 |
| 宽：折叠屏展开、平板、横过来的直板机 | 左侧竖栏 | 视频和操作栏分开放；横版的剧在偏方的屏幕上是视频在上，其余是视频在左。可以点「全屏」收起操作栏 |
| 半折叠，折痕竖着 | 左侧竖栏 | 视频在折痕左边，选集在右边，中间让出折痕 |
| 半折叠，折痕横着（立在桌上） | 左侧竖栏 | 视频在上半屏，操作在下半屏 |

开合、旋转、分屏时界面当场重排，播放不中断。

## 编译

需要 JDK 17 以上（Android Studio 自带的即可）和 Android SDK 36。

```
./gradlew :app:assembleDebug
```

产物在 `app/build/outputs/apk/debug/app-debug.apk`。

## 目录

- `app/src/main/java/me/rrmm/guoduo/`：手机界面（Kotlin、Compose）
- `app/src/main/java/ink/pengfei/lvguo/`：从果多 TV 原样搬来的取源、账号、存储代码
- `app/src/main/jniLibs/`：播放核心 `liblvguo_core.so`
- `core/`、`scripts/build_core.sh`：播放核心的上游提交号、本地补丁和编译脚本

## 免责声明

> 本声明说明项目意图与边界，**不构成法律意见，也不能免除法律责任**。

果多是非官方客户端，与红果短剧 / 字节跳动、西饭、河马及任何内容方**没有任何隶属、合作或授权关系**，不存储、不提供任何视频内容，片源均来自各平台接口。接口未公开，随时可能失效。仅供个人学习研究使用，请勿用于商业用途或传播，所有商标归各自权利人所有。

安装包只在 [dl.oneduo.app](https://dl.oneduo.app/guoduo/android/latest.json) 和本仓库发布，App 内「检查更新」会校验 SHA-256；其它渠道转发的安装包请自行判断风险。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。他人代码的来源和许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
