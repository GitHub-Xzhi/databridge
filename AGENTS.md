# AGENTS.md

给其他接手这个工程的 agent 看的说明。

## 工程是什么

- 名称：数据桥（DataBridge）
- 包名 / applicationId：`org.xzhi.databridge`
- 技术栈：Kotlin 原生 + Jetpack Compose + MIUIX（`top.yukonga.miuix.kmp` 0.9.4），root 命令用 libsu 6.0.0（`com.github.topjohnwu.libsu:core`，来自 JitPack）
- 最低/目标 SDK：minSdk 29，targetSdk / compileSdk 37
- 版本名：`主版本.年份.月日`（如 `1.26.1225`），versionCode 自动派生（见 `app/build.gradle.kts`）
- 根目录：`/home/user/Xzhi/databridge`（持久盘，跨环境重置保留）

## 目录速查

- `app/`：Android 工程
  - `app/src/main/java/org/xzhi/databridge/`
    - `DataBridgeApp.kt`：Application（初始化 libsu 默认 Shell、清空 StrictMode VM 策略以允许 `file://` 交给 MX Player）
    - `MainActivity.kt` / `MainViewModel.kt`：入口与界面状态（浏览、设置、准备器、播放）
    - `ui/`：Compose 界面（`App.kt` 壳与底部导航、`HomeScreen`、`BrowserScreen`、`SettingsScreen`、`AboutScreen`、`PrepDialogs`）
    - `bridge/`：`BridgeManager`（Go 服务进程管理 + 状态 StateFlow）、`BridgeUrl`（URL 拼装纯函数）
    - `service/`：`BridgeService`（前台服务 + 常驻通知）、`BootReceiver`（开机自启）
    - `root/RootShell.kt`：libsu 封装（`run` / `listDir` / `readText` / `runScript` / `quote`）
    - `prep/`：`M3u8Rewriter`（纯函数重写 m3u8、可单测）、`PrepManager`（硬链接到 `Download/数据桥`）
    - `mx/MxPlayer.kt`：查找已安装的 MX Player（Pro 优先）并按 MIME 拉起
    - `data/BridgePrefs.kt`：SharedPreferences（端口、令牌、允许范围、开机自启）
- `server/`：Go 本地 HTTP 服务源码（`GOOS=linux GOARCH=arm64 CGO_ENABLED=0` 静态编译，产物进 `app/src/main/jniLibs/arm64-v8a/libdatabridge_http.so`）
- `dist/`：发布 APK（主要交付物，不进 git）
- `keystore/`：发布签名（不进 git）

## 运行机制要点

- Go 服务打包成 `libdatabridge_http.so`，`packaging.jniLibs.useLegacyPackaging=true` 保证安装后解压到 `applicationInfo.nativeLibraryDir` 才能被 `su` 执行。
- `BridgeManager.start` 用 `ProcessBuilder("su", "-c", "exec <bin> -addr 127.0.0.1:<port> -token <token> -allow <dir>")` 起进程，读 stdout 的 `LISTEN host:port` 得到实际端口；`stop` 先 `POST /t/<token>/__shutdown`，再兜底 `destroy()` / `destroyForcibly()`。
- 服务接口：`/t/<token>/<public path>`（`/storage/emulated/0` → `/data/media/0` 映射，白名单按目录边界 + EvalSymlinks 防逃逸）、`GET /t/<token>/__ping`、`POST /t/<token>/__shutdown`。
- `BridgeService` 是 `specialUse` 类型前台服务（Android 14+ 需要 `FOREGROUND_SERVICE_SPECIAL_USE` 权限与 subtype property），状态变化时刷新通知文案。
- 准备器：走 `/data/media/0/...` 真实路径；分片 `ln` 失败退回复制；重写后的 m3u8 先写应用 cache 再 `cp` 到 `Download/数据桥/<m3u8 名>/`；拉起 MX Player 用 `file://` URI（因此 `DataBridgeApp` 清空了 StrictMode VM 策略）。
- 修改端口/允许范围/令牌后需重启服务才生效，VM 里只提示不自动重启。
- Android 11+ 包可见性：`AndroidManifest.xml` 的 `<queries>` 声明了 MX Player 两个包名。

## 环境（云电脑固定路径）

- JDK 21：`/home/user/toolchain/jdk21`
- Gradle 9.7.1：`/home/user/toolchain/gradle-9.7.1/bin/gradle`（也可用 `./gradlew`）
- Android SDK：`/home/user/toolchain/sdk`（已写入 `local.properties`）
- Go 1.23：`/opt/go/bin/go`
- 本环境 TLS 由代理签发，Gradle 需带系统 CA 信任库：

```bash
export JAVA_HOME=/home/user/toolchain/jdk21
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=/home/user/toolchain/sdk
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts -Djavax.net.ssl.trustStorePassword=changeit"
```

构建与测试：

```bash
sh server/build.sh
/home/user/toolchain/gradle-9.7.1/bin/gradle :app:testDebugUnitTest :app:assembleDebug
/home/user/toolchain/gradle-9.7.1/bin/gradle :app:assembleRelease
```

## 约定

- 代码注释用中文；结构要优雅、可维护。
- Commit 用中文 Conventional Commits，**必须带 scope**：`type(scope): 描述`。
  常用 scope：`repo`、`server`、`bridge`、`prep`、`service`、`mx`、`ui`、`docs`。
- **一项（一个独立修改点）一个 commit**，不要打包多个功能；禁止 `git push`。
- 提交信息里不要写验证结果（如“构建通过”）。
- 未明确要求，不发布任何在线内容。