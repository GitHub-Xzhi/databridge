#!/usr/bin/env bash
# 把 Go 本地 HTTP 服务交叉编译成 Android（arm64）用的静态二进制，
# 并以 libdatabridge_http.so 的名字放进 app 的 jniLibs（会被打包进 APK 的 lib/arm64-v8a/）。
set -euo pipefail

cd "$(dirname "$0")"

OUT_DIR="../app/src/main/jniLibs/arm64-v8a"
OUT_FILE="$OUT_DIR/libdatabridge_http.so"

mkdir -p "$OUT_DIR"
CGO_ENABLED=0 GOOS=linux GOARCH=arm64 \
    go build -trimpath -ldflags "-s -w" -o "$OUT_FILE" .

echo "已生成 $OUT_FILE"