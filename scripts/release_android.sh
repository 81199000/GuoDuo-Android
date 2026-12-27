#!/bin/bash
# 发布果多安卓手机版：正式签名出包 → 隐私检查 → 传 R2（2.3.0 及更早版本从这里更新）→ GitHub Release 挂安装包 + latest.json（新版 App 从这里更新）
#   先在 app/build.gradle.kts 升 versionCode / versionName 并提交，再跑：
#   scripts/release_android.sh "· 更新内容一
# · 更新内容二"
# 过渡期两边都发。代码推 GitHub origin 并打 v<版本> tag；GitHub 这边任何一步失败都会报错退出，修好后重跑即可。
set -euo pipefail
NOTES="${1:-}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
# 只打已提交的代码（防止半成品进正式包）
git diff --quiet && git diff --cached --quiet || { echo "工作区有未提交改动，先提交再发布"; exit 1; }
# 正式签名：GUODUO_SIGNING_ENV 指向一个 env 文件（LVGUO_KEYSTORE / LVGUO_STORE_PASSWORD / LVGUO_KEY_ALIAS / LVGUO_KEY_PASSWORD），不入库
export GUODUO_SIGNING_ENV="${GUODUO_SIGNING_ENV:-$HOME/.config/oneduo/guoduo-android-signing.env}"
[[ -f "$GUODUO_SIGNING_ENV" ]] || { echo "没配置正式签名（$GUODUO_SIGNING_ENV）"; exit 1; }
# 固定用 Android Studio 自带的 JDK 21：环境里的 JAVA_HOME 可能是更新的 JDK，这个工程的 Gradle 认不出它的版本号，一上来就失败
export JAVA_HOME="${GUODUO_JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
[[ -x "$JAVA_HOME/bin/java" ]] || { echo "找不到 JDK：$JAVA_HOME（可用 GUODUO_JAVA_HOME 指定 JDK 17–21）"; exit 1; }
OUT="${TMPDIR:-/tmp}/guoduo-android-release"; rm -rf "$OUT"; mkdir -p "$OUT"
./gradlew :app:assembleRelease -q --console=plain > "$OUT/build.log" 2>&1 || { echo "❌ 编译失败："; grep -v "^$" "$OUT/build.log" | head -12; exit 1; }
APK="$ROOT/app/build/outputs/apk/release/app-release.apk"
[[ -f "$APK" ]] || { echo "❌ 没出包：$APK"; exit 1; }
SHA="$(git rev-parse --short HEAD)"
git archive --format=tar.gz --prefix="guoduo-android-$SHA/" -o "$OUT/src.tar.gz" HEAD
python3 "${ONEDUO_RELEASE_DIR:-$HOME/Projects/oneduo-release}/privacy_check.py" --repo "$ROOT" --package "$APK" || { echo "❌ 隐私检查没过，没发版"; exit 1; }
python3 "$ROOT/scripts/sync_android_r2.py" "$APK" --source "$OUT/src.tar.gz" --notes "$NOTES" --github-manifest "$OUT/latest.json"
mkdir -p "$ROOT/out" && cp "$APK" "$ROOT/out/guoduo-android-$SHA.apk"
echo "本机留档 out/guoduo-android-$SHA.apk（提交 ${SHA}）"
# 代码同步到 GitHub（origin），tag = v<versionName>，指向这次出包的提交
VER="$(sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' app/build.gradle.kts | head -1)"
REPO=81199000/GuoDuo-Android
git rev-parse -q --verify "refs/tags/v$VER" >/dev/null || git tag -a "v$VER" -m "GuoDuo Android $VER" HEAD
git push origin HEAD:main "v$VER" || { echo "❌ 推送 GitHub 失败，新版 App 收不到更新；修好后重跑"; exit 1; }
SHA256="$(shasum -a 256 "$APK" | cut -c1-64)"
NAME="guoduo-android-$VER.apk"; cp "$APK" "$OUT/$NAME"
BODY="## 果多安卓版 $VER

$(printf '%s\n' "$NOTES" | sed 's/^· /- /')

**下载**：下载下面的 \`$NAME\` 安装（SHA-256 \`$SHA256\`）。已装旧版的，打开 App 会提示更新。

Android 8.0 以上，一个安装包适配直板机 / 折叠屏 / 平板。"
for i in 1 2 3 4 5; do git ls-remote -q origin "refs/tags/v$VER" | grep -q . && break; sleep 3; done
# 附件跟 Release 一起建：gh 会等附件传完才公开，不会出现「最新版没有清单」的空档
gh release view "v$VER" -R "$REPO" >/dev/null 2>&1 || gh release create "v$VER" "$OUT/$NAME" "$OUT/latest.json" -R "$REPO" --verify-tag --title "果多安卓版 $VER" --notes "$BODY" --latest >/dev/null || true
HAVE="$(gh release view "v$VER" -R "$REPO" --json assets -q '[.assets[].name]|join(" ")' || true)"
[[ " $HAVE " == *" $NAME "* && " $HAVE " == *" latest.json "* ]] || for i in 1 2 3 4; do gh release upload "v$VER" -R "$REPO" "$OUT/$NAME" "$OUT/latest.json" --clobber && break; echo "GitHub 上传重试 $i"; sleep 10; done
# 验收：新版 App 读的就是这个地址，清单和安装包都要对得上
ok=0
for i in 1 2 3 4 5 6; do
  M="$(curl -fsSL -m 30 "https://github.com/$REPO/releases/latest/download/latest.json?t=$(date +%s)" || true)"
  U="$(printf '%s' "$M" | python3 -c 'import json,sys; m=json.load(sys.stdin); print(m["url"] if m["sha256"]==sys.argv[1] else "")' "$SHA256" 2>/dev/null || true)"
  [[ -n "$U" && "$(curl -fsSL -m 300 "$U" | shasum -a 256 | cut -c1-64)" == "$SHA256" ]] && { ok=1; break; }
  echo "GitHub 清单还没对上，重试 $i"; sleep 10
done
[[ $ok = 1 ]] && echo "✅ GitHub 更新渠道 → ${VER}，清单和安装包校验一致" || { echo "❌ GitHub 更新渠道没对上，新版 App 收不到更新"; exit 1; }
