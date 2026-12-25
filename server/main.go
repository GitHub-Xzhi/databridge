// Package main 实现「数据桥」的本地 HTTP 服务（databridge-http）。
//
// 设计要点：
//   - 只监听回环地址（127.0.0.1），且通过 URL 前缀 /t/<token>/ 校验访问令牌；
//   - 把对外公开的路径前缀（默认 /storage/emulated/0）映射到真实根目录
//     （默认 /data/media/0），由 root 进程直接读盘，绕开 Android 11+ 的 FUSE 限制；
//   - 只有 Allow 白名单下的公开路径前缀（默认 /storage/emulated/0/Android/data）可访问；
//   - 文件用 http.ServeContent 输出，天然支持 Range / HEAD / If-Modified-Since。
package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"strings"
	"syscall"
	"time"
)

// version 是服务版本号，随发布更新。
const version = "1.0.0"

func main() {
	addr := flag.String("addr", "127.0.0.1:0", "监听地址（只允许回环地址；端口 0 表示随机端口）")
	token := flag.String("token", "", "URL 访问令牌（必填）")
	root := flag.String("root", "/data/media/0", "真实文件系统根目录")
	public := flag.String("public", "/storage/emulated/0", "URL 中对外暴露的路径前缀")
	allow := flag.String("allow", "/storage/emulated/0/Android/data", "允许访问的公开路径前缀，逗号分隔")
	showVersion := flag.Bool("version", false, "打印版本号后退出")
	flag.Parse()

	if *showVersion {
		fmt.Println("databridge-http " + version)
		return
	}
	if strings.TrimSpace(*token) == "" {
		fmt.Fprintln(os.Stderr, "错误：必须通过 -token 指定访问令牌")
		os.Exit(2)
	}

	logger := log.New(os.Stderr, "[databridge-http] ", log.LstdFlags)
	// shutdownCh 在收到 POST /t/<token>/__shutdown 时关闭，用于让 App 优雅停服。
	shutdownCh := make(chan struct{})

	handler, err := NewHandler(Options{
		Token:  *token,
		Root:   *root,
		Public: *public,
		Allow:  strings.Split(*allow, ","),
		OnShutdown: func() {
			select {
			case <-shutdownCh:
			default:
				close(shutdownCh)
			}
		},
	})
	if err != nil {
		logger.Fatalf("参数无效：%v", err)
	}

	ln, err := net.Listen("tcp", *addr)
	if err != nil {
		logger.Fatalf("监听失败：%v", err)
	}
	// 只允许回环监听，避免误把 Android/data 暴露到局域网。
	if tcpAddr, ok := ln.Addr().(*net.TCPAddr); !ok || !tcpAddr.IP.IsLoopback() {
		_ = ln.Close()
		logger.Fatalf("只允许监听回环地址，当前为 %s", ln.Addr())
	}

	// 输出实际监听地址，供 App 解析（-addr 端口为 0 时用来拿随机端口）。
	fmt.Printf("LISTEN %s\n", ln.Addr().String())

	server := &http.Server{
		Handler:           handler,
		ReadHeaderTimeout: 10 * time.Second,
		IdleTimeout:       60 * time.Second,
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	go func() {
		select {
		case <-ctx.Done():
		case <-shutdownCh:
		}
		_ = server.Shutdown(context.Background())
	}()

	if err := server.Serve(ln); err != nil && !errors.Is(err, http.ErrServerClosed) {
		logger.Fatalf("服务异常退出：%v", err)
	}
	logger.Print("已退出")
}
