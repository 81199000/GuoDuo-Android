# 第三方组件与来源

果多安卓版以 GPL-3.0 发布（见 `LICENSE`）。下面是这个安装包里实际包含的他人代码。

## 以 GPL-3.0 取得、随本项目继续以 GPL-3.0 发布的部分

| 内容 | 位置 | 来源 |
|---|---|---|
| 取源、账号、存储、播放兼容等 Java 代码 | `app/src/main/java/ink/pengfei/lvguo/` | 原样取自果多 TV（提交号见 `TV_BASE_COMMIT`）。果多 TV 基于 [Amor5207/lvguo-tv](https://github.com/Amor5207/lvguo-tv)（绿果 TV，GPL-3.0）修改 |
| 播放核心 `liblvguo_core.so`（签名、取流、解密） | `app/src/main/jniLibs/` | [Amor5207/lvguo-core](https://github.com/Amor5207/lvguo-core)（GPL-3.0）。对应的上游提交见 `core/LVGUO_CORE_COMMIT`，本地改动见 `core/patches/`，编译脚本见 `scripts/build_core.sh` |
| 西饭、河马片源（`net/OtherSources.java`） | 同上 Java 代码内 | 照姊妹项目 [GuoDuo](https://github.com/81199000/GuoDuo) 的 `core/upstream/xifan.js`、`hema.js` 移植（GPL-3.0） |
| 请求签名与手机号登录的实现参考 | 同上 Java 代码内 | [aston314/hongguo-tv](https://github.com/aston314/hongguo-tv)、[N3urda/hongguoTV](https://github.com/N3urda/hongguoTV)（GPL-3.0） |

为了让核心的 JNI 符号对得上，这部分代码保留了原包名 `ink.pengfei.lvguo`。
手机界面（`app/src/main/java/me/rrmm/guoduo/`）是本项目新写的。

## Apache License 2.0 的依赖

许可证全文见 `third_party/Apache-2.0.txt`。

- AndroidX（Activity、Core、Lifecycle、Compose、Material 3、Window 1.3.0、Media3 1.5.1 等）
  Copyright The Android Open Source Project — https://android.googlesource.com/platform/frameworks/support/ ，Media3 见 https://github.com/androidx/media
- Kotlin 标准库与 kotlinx.coroutines，Copyright JetBrains s.r.o. — https://github.com/JetBrains/kotlin
- Coil 2.7.0，Copyright Coil Contributors — https://github.com/coil-kt/coil
- Accompanist（Coil 带入），Copyright Google LLC — https://github.com/google/accompanist
- OkHttp 4.12.0、Okio，Copyright Square, Inc. — https://github.com/square/okhttp
- ZXing Android Embedded 4.3.0，Copyright ZXing authors, Journey Mobile — https://github.com/journeyapps/zxing-android-embedded
- ZXing core（上一项带入），Copyright ZXing authors — https://github.com/zxing/zxing
- Guava（Media3 带入），Copyright Google Inc. — https://github.com/google/guava

安装包里没有内置 LibVLC 或其他软件解码器，播放用的是系统解码器。
