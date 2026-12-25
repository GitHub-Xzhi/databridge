# 数据桥（DataBridge）

> 本目录是「数据桥」的专属工作目录（任务目录索引）。

## 这个目录是干什么的

让 Android 11+ 上无法访问 `Android/data` 的播放器（主要面向 MX Player）重新拿到访问能力：

- **HTTP 桥**：用 root 启一个只监听 `127.0.0.1` 的本地 HTTP 服务，把 `/storage/emulated/0/Android/data` 暴露出来，MX Player 用网络流直接播放。
- **准备器**：用 root 把目录硬链接到 `Download/数据桥/...`，改写 m3u8 路径后经 FileProvider 交给 MX Player，不开服务也能播。

## 子目录

| 路径 | 放什么 |
|---|---|
| `app/` | Android 工程（Kotlin + Jetpack Compose + MIUIX） |
| `server/` | Go 写的本地 HTTP 服务源码（交叉编译成 arm64 静态二进制进 jniLibs） |
| `dist/` | **主要交付物**：发布签名的 APK，`dist/数据桥-<版本>.apk` |
| `keystore/` | 发布签名密钥（不进 git） |
| `README.md` / `AGENTS.md` | 本索引 / 给其他 agent 的工程说明 |

**主要交付物：`dist/数据桥-1.26.1225.apk`**（release 签名）。

## 版本规则

`主版本.年份.月日`，例如 `1.26.1225` = 1.x，2026 年 12 月 25 日；
versionCode 自动派生：`major * 1_000_000 + YY * 10_000 + MMDD`（`1.26.1225` → `1261225`）。

（详细构建说明与使用方式在后续提交里补全。）