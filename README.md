# 数据桥（DataBridge）

> 让 Android 手机上的 MX Player 重新访问 `Android/data` 的本地工具（需要 root）。

## 它解决什么问题

Android 11+ 用 FUSE 拦截了 `Android/data`：普通播放器（包括 MX Player）读不到里面的文件，直接打开会提示「无法播放此链接」。数据桥用 root 绕开这个限制，提供两种方式：

| 方式 | 原理 | 特点 |
|---|---|---|
| **HTTP 桥（主方案）** | 用 root 启动 Go 写的本地 HTTP 服务（只监听 `127.0.0.1`，地址带随机令牌），把 `/storage/emulated/0/Android/data` 映射成 HTTP 地址，MX Player 用网络流播放 | 点 m3u8 / 视频即可播放，不占额外空间，不复制文件 |
| **准备器（备选）** | 用 root 把 m3u8 引用的分片硬链接（失败则复制）到 `Download/数据桥/<名字>/`，并把播放列表改写成相对文件名；MX Player 直接按文件路径打开 | 不需要常驻服务，不开 HTTP 也能播 |

所有操作都只在本机进行：服务不联网、不对外监听，路径带随机令牌。

## 功能

- **首页**：服务状态、一键启动 / 停止、root 授权状态、使用步骤说明
- **浏览**：用 root 逐层浏览 `Android/data`（目录在前、文件在后，支持返回上级与刷新）
- **文件操作面板**：用 MX Player 播放（HTTP 桥）、复制 HTTP 地址、复制路径；`.m3u8` 额外提供「准备播放副本」
- **前台服务常驻通知**（Android 13+ 需授权通知权限），支持**开机自启**
- **设置**：监听端口（1024–65535）、允许范围（仅 `Android/data` 或整个内部存储）、开机自启、访问令牌（复制 / 重新生成）
- **关于**：作者 Xzhi、版本、源代码地址、开源协议（Apache License 2.0）

## 使用步骤

1. 安装 APK 并首次打开，允许 root 授权与通知权限。
2. 首页点「启动服务」（开启「开机自动启动」后会自动拉起）。
3. 到「浏览」进入 `Android/data/...`，找到 `.m3u8` 或视频文件并点击：
   - **用 MX Player 播放（HTTP 桥）**：自动拼出 `http://127.0.0.1:<端口>/t/<令牌>/storage/emulated/0/...` 并拉起 MX Player；服务未启动时会先自动启动。
   - m3u8 还可以选 **准备播放副本（硬链接到 Download）**，完成后用 MX Player 打开 `Download/数据桥/<名字>/<播放列表>.m3u8`。
4. 若 MX Player 提示无法读取 `Download/数据桥` 下的文件，请在系统设置里给 MX Player 开启「所有文件访问权限」。

> 修改端口、允许范围或重新生成令牌后，需要先停止再启动服务才会生效。

## 版本规则

`主版本.年份.月日`，例如 `1.26.1225` = 1.x，2026 年 12 月 25 日；
versionCode 自动派生：`major * 1_000_000 + YY * 10_000 + MMDD`（`1.26.1225` → `1261225`）。

## 目录结构

| 路径 | 说明 |
|---|---|
| `app/` | Android 工程（Kotlin + Jetpack Compose + MIUIX） |
| `server/` | Go 本地 HTTP 服务源码、单元测试与 `build.sh` |
| `dist/` | **主要交付物**：发布签名 APK，`dist/数据桥-<版本>.apk`（不进 git） |
| `keystore/` | 发布签名配置与密钥（不进 git） |
| `README.md` / `AGENTS.md` | 本索引 / 给其他 agent 的工程说明 |

**主要交付物：`dist/数据桥-1.26.1225.apk`**（release 签名）。

## 构建

```bash
export JAVA_HOME=/home/user/toolchain/jdk21
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=/home/user/toolchain/sdk
# 云电脑的 TLS 由代理签发，让 Gradle 使用系统 CA 信任库（仅本环境需要）
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts -Djavax.net.ssl.trustStorePassword=changeit"

# Go 服务（改了 server/ 后重新生成 jniLibs 里的 arm64 二进制）
sh server/build.sh

# Debug / Release
/home/user/toolchain/gradle-9.7.1/bin/gradle :app:assembleDebug
/home/user/toolchain/gradle-9.7.1/bin/gradle :app:assembleRelease
```

发布签名配置位于 `keystore/signing.properties`（字段：`storeFile`、`storePassword`、`keyAlias`、`keyPassword`，不进版本库）。

## 开源协议

[Apache License 2.0](LICENSE)