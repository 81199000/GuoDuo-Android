#!/bin/bash
# 发布果多安卓手机版：正式签名出包 → 隐私检查 → 安装包 + 对应源码传 R2 → 写 latest.json（App 里「检查更新」读它）
#   先在 app/build.gradle.kts 升 versionCode / versionName 并提交，再跑：
#   scripts/release_android.sh "· 更新内容一
# · 更新内容二"
# 安装包传 dl.oneduo.app；代码推 GitHub origin 并打 v<版本> tag（推失败不影响已发出的包，补推即可）。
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
python3 "$ROOT/scripts/sync_android_r2.py" "$APK" --source "$OUT/src.tar.gz" --notes "$NOTES"
mkdir -p "$ROOT/out" && cp "$APK" "$ROOT/out/guoduo-android-$SHA.apk"
echo "本机留档 out/guoduo-android-$SHA.apk（提交 ${SHA}）"
# 代码同步到 GitHub（origin），tag = v<versionName>，指向这次出包的提交
VER="$(sed -nE 's/^ *versionName = "([^"]+)".*/\1/p' app/build.gradle.kts | head -1)"
if git remote get-url origin >/dev/null 2>&1; then
  git rev-parse -q --verify "refs/tags/v$VER" >/dev/null || git tag -a "v$VER" -m "GuoDuo Android $VER" HEAD
  git push origin HEAD:main "v$VER" && echo "✅ 已推送 main + v$VER 到 $(git remote get-url origin)" || echo "⚠️ 推送失败，包已发出；稍后手动 git push origin main v$VER"
fi
# GitHub Release：挂安装包（0.1.6/0.1.7 曾漏挂，GitHub 上停在 0.1.5）。失败只提示，包已从 dl.oneduo.app 发出
if command -v gh >/dev/null && [[ -n "$VER" ]]; then
  REPO="$(git remote get-url origin | sed -E 's#.*github.com[/:]##; s#\.git$##')"
  APKSHA="$(shasum -a 256 "$APK" | cut -c1-64)"
  NAME="guoduo-android-$VER.apk"; cp "$APK" "$OUT/$NAME"
  BODY="## 果多安卓版 $VER

$(printf '%s\n' "$NOTES" | sed 's/^· /- /')

**下载**：手机浏览器打开 [oneduo.app/android](https://oneduo.app/android)，或下载下面的 \`$NAME\`（SHA-256 \`$APKSHA\`）。已装旧版的，打开 App 会提示更新。

Android 8.0 以上，一个安装包适配直板机 / 折叠屏 / 平板。"
  for i in 1 2 3 4 5; do git ls-remote -q origin "refs/tags/v$VER" | grep -q . && break; sleep 3; done
  gh release view "v$VER" -R "$REPO" >/dev/null 2>&1 || gh release create "v$VER" -R "$REPO" --verify-tag --title "果多安卓版 $VER" --notes "$BODY" --latest >/dev/null || true
  ok=0; for i in 1 2 3 4; do gh release upload "v$VER" -R "$REPO" "$OUT/$NAME" --clobber && { ok=1; break; }; echo "GitHub 上传重试 $i"; sleep 10; done
  [[ $ok = 1 ]] && echo "✅ GitHub Release v$VER 已挂 $NAME" || echo "⚠️ GitHub Release 没挂上，手动：gh release upload v$VER -R $REPO <apk> --clobber"
fi
