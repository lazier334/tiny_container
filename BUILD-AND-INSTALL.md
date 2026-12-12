# 小小容器17（tc417 mod）构建与安装说明

## 交付物

| 文件 | 说明 |
| --- | --- |
| `dist/TinyContainer17-4.2.3-mod.2-release.apk` | 已签名的 release APK，可直接安装 |
| `dist/tc417-release.jks` | 本 Mod 的签名证书（alias `tc417`，密码 `tc417modpass`），**后续升级必须用同一签名，请妥善保存** |

APK 信息：包名 `com.fct.tc417`，versionCode `6`，versionName `4.2.3-mod.2`，targetSdk `37`，minSdk `28`，仅 arm64-v8a。

## 安装

1. 把 APK 传到手机安装（系统会提示“未知来源”，按提示允许即可）。
2. 本版包名与原版不同，**可以和原版同时安装**，互不影响，但两者数据目录独立。
3. 首次启动（Android 17 及以上）会弹出“附近的设备 / 本地网络”授权框，**必须点允许**，否则容器里的 SSH / Web 服务只有手机本机能访问。
4. 如果没弹框或误点了拒绝：设置 → 应用 → 小小容器17 → 权限 → 附近的设备（部分机型显示为“本地网络”），手动打开。
5. 授权后建议重启容器内的服务（sshd / nginx 等），再让局域网其他设备访问。

## 迁移原版的容器

两版数据不互通。迁移步骤：

1. 在原版里对容器点“导出”，得到 `rootfs.tar.zst`（包含 `.tiny.yaml`）；
2. 在本版里“导入”该文件。

## 容器卡住时：强制停止

容器终端停在 `[进程已完成 - 按 Enter]`、或退出后重新启动一直起不来时：

1. 返回「容器管理」页面；
2. 点容器右上角的方形「强制停止」按钮，确认；
3. 看到“已强制停止，清理了 N 个进程”提示后，再点启动即可。

该按钮会杀掉容器的进程组以及仍残留在该容器目录下的进程（包括容器里启动的
sshd / web 服务 / 后台任务），因此容器内未保存的数据可能丢失。

## 验证局域网是否放行

手机端（容器内）：

```sh
ss -tlnp          # 确认 sshd / nginx 监听 0.0.0.0:端口
```

电脑端（同一局域网）：

```sh
ssh -p 2222 用户名@手机IP
curl -v http://手机IP:端口/
```

排查：`adb shell appops get com.fct.tc417 ACCESS_LOCAL_NETWORK` 应返回 `allow`；
`adb shell dumpsys package com.fct.tc417 | findstr ACCESS_LOCAL_NETWORK` 应看到 `granted=true`。

## 重新构建

环境：JDK 21、Android SDK platform `android-37.0`、build-tools `37.0.0`、NDK `28.2.13676358`、CMake `3.22.1`。

1. 从上游 release 下载 `jniLibs.zip`（v4.2.2 可用），解压到 `app/src/main/jniLibs/arm64-v8a`；
2. 在 `local.properties` 写入 `sdk.dir=<SDK 路径>`；
3. 构建：

```bat
gradlew.bat :app:assembleRelease
```

4. 签名（未签名产物：`app/build/outputs/apk/release/app-release-unsigned.apk`）：

```bat
apksigner sign --ks keystore\tc417-release.jks --ks-key-alias tc417 ^
  --ks-pass pass:tc417modpass --key-pass pass:tc417modpass ^
  --out dist/TinyContainer17-<版本>.apk ^
  app/build/outputs/apk/release/app-release-unsigned.apk
```

## 关于自动更新

本 Mod 默认关闭了自动更新检查（`Global.autoCheckUpdate` 默认 `false`），
`UpdateChecker.API_URL` 与更新提示链接是占位地址。若你把本 Mod 发布到自己的仓库，
把这两处改成你的仓库地址即可。
