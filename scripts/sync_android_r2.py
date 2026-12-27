#!/usr/bin/env python3
"""把果多安卓手机版的安装包、对应源码和清单同步到 Cloudflare R2（dl.oneduo.app），
App 里的「检查更新」读这份清单。做法同果多 TV 的 scripts/sync_tv_r2.py。

  python3 scripts/sync_android_r2.py /path/to/app-release.apk [--source 源码.tar.gz] [--notes "更新说明"]

流程：读 APK 的包名 / 版本（aapt2）→ 校验是正式签名（不是 debug）→ 算 SHA256 →
上传 guoduo/android/v<版本>/guoduo-android-<版本>.apk（不可变缓存）→ 上传同版本源码包 →
上传 guoduo/android/latest.json → 用公网地址回读校验 SHA256。

R2 布局：
  guoduo/android/latest.json                              清单 {version, versionCode, url, sha256, size, notes, source}
  guoduo/android/v<版本>/guoduo-android-<版本>.apk         安装包
  guoduo/android/v<版本>/guoduo-android-<版本>-src.tar.gz  对应源码（GPL-3.0：安装包发出去就带源码）
凭据（不入库）：ONEDUO_CF_TOKEN 或 ~/.config/oneduo/cf_token。
正式签名 keystore 不入库，丢了就没法再更新已装用户，务必备份。
"""
import argparse
import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys
import tempfile
import urllib.request

HOME = pathlib.Path.home()


def secret(env, name, what):
    v = os.environ.get(env)
    f = HOME / ".config/oneduo" / name
    if not v and f.exists():
        v = f.read_text().strip()
    if not v:
        sys.exit(f"没有 {what}（{env} 或 ~/.config/oneduo/{name}）")
    return v


BUCKET = os.environ.get("ONEDUO_R2_BUCKET", "oneduo-dl")
PUBLIC = "https://dl.oneduo.app"
PREFIX = "guoduo/android"
PACKAGE = "me.rrmm.guoduo"
SDK = pathlib.Path(os.environ.get("ANDROID_SDK_ROOT") or HOME / "Android/sdk")
JAVA_HOME = os.environ.get("JAVA_HOME", "/Applications/Android Studio.app/Contents/jbr/Contents/Home")
UA = "GuoDuo-sync/1"


def build_tools():
    root = SDK / "build-tools"
    found = sorted(p for p in root.glob("*") if (p / "aapt2").exists()) if root.exists() else []
    if not found:
        sys.exit(f"找不到 Android build-tools：{root}")
    return found[-1]


def apk_info(apk):
    out = subprocess.run([str(build_tools() / "aapt2"), "dump", "badging", str(apk)],
                         capture_output=True, text=True, check=True).stdout
    m = re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", out)
    if not m:
        sys.exit("读不出 APK 的包名/版本")
    return m.group(1), int(m.group(2)), m.group(3), "application-debuggable" in out


def signer_dn(apk):
    env = dict(os.environ, JAVA_HOME=JAVA_HOME, PATH=f"{JAVA_HOME}/bin:" + os.environ["PATH"])
    r = subprocess.run([str(build_tools() / "apksigner"), "verify", "--print-certs", str(apk)],
                       capture_output=True, text=True, env=env)
    if r.returncode != 0:
        sys.exit("APK 签名校验失败：" + (r.stdout + r.stderr).strip()[:200])
    m = re.search(r"certificate DN: (.+)", r.stdout)
    return m.group(1).strip() if m else ""


def put(api, tok, key, data: bytes, ctype, cache):
    # 用 curl 传：urllib 传大文件很慢，常常超时。令牌走标准输入，不出现在进程列表里
    last = None
    with tempfile.NamedTemporaryFile() as f:
        f.write(data)
        f.flush()
        for i in range(4):
            r = subprocess.run(["curl", "-sS", "-m", "600", "-K", "-", "-X", "PUT", "-A", UA,
                                "-H", "Content-Type: " + ctype, "-H", "Cache-Control: " + cache,
                                "--data-binary", "@" + f.name, api + key],
                               input='header = "Authorization: Bearer ' + tok + '"\n', capture_output=True, text=True)
            try:
                if json.loads(r.stdout).get("success"):
                    print(f"  ↑ {key}  ({len(data):,} B)", flush=True)
                    return
            except ValueError:
                pass
            last = r.stderr.strip() or r.stdout[:120]
            print(f"  上传失败重试 {i + 1}：{key} {last}", flush=True)
    sys.exit(f"上传失败：{key} {last}")


def fetch(url):
    req = urllib.request.Request(url + ("&" if "?" in url else "?") + "t=" + str(os.getpid()),
                                 headers={"User-Agent": UA, "Cache-Control": "no-cache"})
    with urllib.request.urlopen(req, timeout=180) as r:
        return r.read()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("apk")
    ap.add_argument("--source", help="对应源码包（git archive 出的 tar.gz）")
    ap.add_argument("--notes", default="")
    ap.add_argument("--github-manifest", help="把下载地址指向 GitHub Release 的清单写到这个文件（发版脚本拿去挂附件）")
    a = ap.parse_args()
    apk = pathlib.Path(a.apk).resolve()
    if not apk.is_file():
        sys.exit(f"没有这个文件：{apk}")

    pkg, code, ver, debuggable = apk_info(apk)
    if pkg != PACKAGE:
        sys.exit(f"包名不对：{pkg}（应为 {PACKAGE}）")
    dn = signer_dn(apk)
    if "Android Debug" in dn:
        sys.exit("这个 APK 是 debug 签名。debug 签名的包以后没法给用户更新，请用正式 keystore 重新出包。")
    if debuggable:
        sys.exit("这个 APK 是可调试的 debug 包，发出去的要用 assembleRelease 出的包。")

    data = apk.read_bytes()
    sha = hashlib.sha256(data).hexdigest()
    base = f"{PREFIX}/v{ver}/guoduo-android-{ver}"
    manifest = {"version": ver, "versionCode": code, "url": f"{PUBLIC}/{base}.apk", "sha256": sha,
                "size": len(data), "notes": a.notes}
    print(f"包 {pkg} {ver} ({code})  签名 {dn}  sha256 {sha[:16]}…")

    account = secret("ONEDUO_CF_ACCOUNT", "cf_account", "Cloudflare 账号 ID")
    tok = secret("ONEDUO_CF_TOKEN", "cf_token", "Cloudflare token")
    api = f"https://api.cloudflare.com/client/v4/accounts/{account}/r2/buckets/{BUCKET}/objects/"

    # 同一个版本号的安装包地址是不可变缓存：线上已有同版本但内容不同，就得先升版本号
    try:
        old = json.loads(fetch(f"{PUBLIC}/{PREFIX}/latest.json"))
        if old.get("versionCode", 0) > code:
            sys.exit(f"线上已经是 {old.get('version')}（{old.get('versionCode')}），比这个包新，没发")
        if old.get("versionCode") == code and old.get("sha256") != sha:
            sys.exit(f"线上已有 {ver}（{code}）但内容不同。先升 versionCode 再发，否则已装的人收不到。")
    except SystemExit:
        raise
    except Exception:  # noqa: BLE001  第一次发，线上还没有清单
        pass

    put(api, tok, base + ".apk", data, "application/vnd.android.package-archive", "public, max-age=31536000, immutable")
    if a.source:
        src = pathlib.Path(a.source).resolve().read_bytes()
        put(api, tok, base + "-src.tar.gz", src, "application/gzip", "public, max-age=31536000, immutable")
        manifest["source"] = f"{PUBLIC}/{base}-src.tar.gz"
    body = json.dumps(manifest, ensure_ascii=False, indent=2).encode()
    put(api, tok, f"{PREFIX}/latest.json", body, "application/json; charset=utf-8", "public, max-age=60")

    # 用公网地址回读校验：清单、安装包都要和本地一致
    got = json.loads(fetch(f"{PUBLIC}/{PREFIX}/latest.json"))
    if got.get("sha256") != sha:
        sys.exit(f"❌ 公网清单不是刚传的：{got.get('version')}")
    if hashlib.sha256(fetch(manifest["url"])).hexdigest() != sha:
        sys.exit("❌ 公网下载的安装包 SHA256 对不上")
    print(f"✅ {PUBLIC}/{PREFIX}/latest.json  → {ver}（{code}），安装包公网回读 SHA256 一致")
    print(f"   安装包 {manifest['url']}")

    if a.github_manifest:
        gh = dict(manifest, url=f"https://github.com/81199000/GuoDuo-Android/releases/download/v{ver}/guoduo-android-{ver}.apk")
        gh.pop("source", None)
        pathlib.Path(a.github_manifest).write_text(json.dumps(gh, ensure_ascii=False, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()
