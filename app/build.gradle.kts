// 正式签名：GUODUO_SIGNING_ENV 指向一个 env 文件（LVGUO_KEYSTORE / LVGUO_STORE_PASSWORD / LVGUO_KEY_ALIAS / LVGUO_KEY_PASSWORD），
// 文件和 keystore 都不入库。没配时 assembleRelease 只出未签名包，发版脚本会拦下。
val signingEnv: Map<String, String> = System.getenv("GUODUO_SIGNING_ENV")
    ?.let { File(it) }?.takeIf { it.isFile }?.readLines()
    ?.mapNotNull { line -> line.split("=", limit = 2).takeIf { it.size == 2 && !line.trimStart().startsWith("#") }?.let { it[0].trim() to it[1].trim() } }
    ?.toMap() ?: emptyMap()

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "me.rrmm.guoduo"
    compileSdk = 36

    defaultConfig {
        applicationId = "me.rrmm.guoduo"
        minSdk = 26
        targetSdk = 35
        // -Pgd.versionCode=N 只给验更新流程用：出一个版本号更低的包，装上后看它能不能自己更新上来
        versionCode = (findProperty("gd.versionCode") as String?)?.toInt() ?: 16
        versionName = "2.4.0"
        // -Pgd.plazaBase=http://… 只给本机测试壁纸广场后台用
        buildConfigField("String", "PLAZA_BASE", "\"${findProperty("gd.plazaBase") ?: "https://oneduo.app"}\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    signingConfigs {
        if (signingEnv["LVGUO_KEYSTORE"] != null) create("release") {
            storeFile = file(signingEnv.getValue("LVGUO_KEYSTORE"))
            storePassword = signingEnv["LVGUO_STORE_PASSWORD"]
            keyAlias = signingEnv["LVGUO_KEY_ALIAS"]
            keyPassword = signingEnv["LVGUO_KEY_PASSWORD"]
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    // 核心库沿用果多 TV 的装载方式：解压到 nativeLibraryDir 再 System.loadLibrary
    packaging { jniLibs { useLegacyPackaging = true } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.google.zxing:core:3.5.3")   // 短信二维码（同 TV，Apache-2.0）
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.window:window:1.3.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")   // 我的片源：直播台、NAS 转码
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")   // 听书：锁屏 / 通知栏的播放控制 + 后台保活
    implementation("androidx.media3:media3-transformer:1.5.1")   // 电视壁纸：竖屏视频补成横屏、上传前转码
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")   // 扫电视上的二维码（Apache-2.0）
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
