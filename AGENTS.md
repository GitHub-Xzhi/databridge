# AGENTS.md

给其他接手这个工程的 agent 看的说明。

## 工程是什么

- 名称：数据桥（DataBridge）
- 包名 / applicationId：`org.xzhi.databridge`
- 技术栈：Kotlin 原生 + Jetpack Compose + MIUIX（`top.yukonga.miuix.kmp` 0.9.4）
- 最低/目标 SDK：minSdk 29，targetSdk / compileSdk 37
- 版本名：`主版本.年份.月日`（如 `1.26.1225`），versionCode 自动派生（见 `app/build.gradle.kts`）
- 根目录：`/home/Xzhi/databridge`

## 目录速查

- `app/`：Android 工程
- `server/`：Go 本地 HTTP 服务源码（`GOOS=linux GOARCH=arm64 CGO_ENABLED=0` 静态编译，产物进 `app/src/main/jniLibs/arm64-v8a/`）
- `dist/`：发布 APK（主要交付物，不进 git）
- `keystore/`：发布签名（不进 git）

## 环境（云电脑固定路径）

- JDK 21：`/home/user/toolchain/jdk21`
- Gradle 9.7.1：`/home/user/toolchain/gradle-9.7.1/bin/gradle`（也可用 `./gradlew`）
- Android SDK：`/home/user/toolchain/sdk`（已写入 `local.properties`）
- Go 1.23：`/opt/go/bin/go`

构建 release：

```bash
export JAVA_HOME=/home/user/toolchain/jdk21
export PATH=$JAVA_HOME/bin:$PATH
/home/user/toolchain/gradle-9.7.1/bin/gradle :app:assembleRelease
```

## 约定

- 代码注释用中文；结构要优雅、可维护。
- Commit 用中文 Conventional Commits，**必须带 scope**：`type(scope): 描述`。
  常用 scope：`repo`、`server`、`bridge`、`prep`、`service`、`mx`、`ui`、`docs`。
- **一项（一个独立修改点）一个 commit**，不要打包多个功能；禁止 `git push`。
- 提交信息里不要写验证结果（如“构建通过”）。
- 未明确要求，不发布任何在线内容。