// Package main 实现「数据桥」的本地 HTTP 服务（databridge-http）。
//
// 设计要点：
//   - 只监听回环地址（127.0.0.1），且通过 URL 前缀 /t/<token>/ 校验访问令牌；
//   - 把对外公开的路径前缀（默认 /storage/emulated/0）映射到真实根目录
//     （默认 /data/media/0），由 root 进程直接读盘，绕开 Android 11+ 的 FUSE 限制；
//   - 只有 Allow 白名单下的公开路径前缀（默认 /storage/emulated/0/Android/data）可访问；
//   - 文件用 http.ServeContent 输出，天然支持 Range / HEAD / If-Modified-Since；
//   - 可选 -daemon 守护进程模式：拉起并看护真正的 HTTP 服务子进程，子进程异常退出后自动重启，
//     手动停服（__shutdown / SIGTERM）时随子进程一起退出。
package main

import (
	"bufio"
	"context"
	"errors"
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
)

// version 是服务版本号，随发布更新。
const version = "1.0.0"

// serverConfig 是 HTTP 服务本体需要的启动参数。
type serverConfig struct {
	addr      string
	token     string
	root      string
	public    string
	allow     string
	parentPID int
}

// childArgs 生成给守护进程子进程（HTTP 服务本体）的参数，不包含 -daemon 以免递归守护。
func (c serverConfig) childArgs() []string {
	args := []string{
		"-addr", c.addr,
		"-token", c.token,
		"-root", c.root,
		"-public", c.public,
		"-allow", c.allow,
	}
	if c.parentPID > 0 {
		args = append(args, "-parent", strconv.Itoa(c.parentPID))
	}
	return args
}

func main() {
	addr := flag.String("addr", "127.0.0.1:0", "监听地址（只允许回环地址；端口 0 表示随机端口）")
	token := flag.String("token", "", "URL 访问令牌（必填）")
	root := flag.String("root", "/data/media/0", "真实文件系统根目录")
	public := flag.String("public", "/storage/emulated/0", "URL 中对外暴露的路径前缀")
	allow := flag.String("allow", "/storage/emulated/0/Android/data", "允许访问的公开路径前缀，逗号分隔")
	daemon := flag.Bool("daemon", false, "守护进程模式：看护 HTTP 服务并在异常退出时自动重启")
	parent := flag.Int("parent", 0, "父进程 PID；非 0 时父进程退出后服务自动停止（非守护模式下随 App 退出）")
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

	// App 进程被划掉后，stdout/stderr 管道会断开；忽略 SIGPIPE，避免后续写日志时被直接杀掉。
	signal.Ignore(syscall.SIGPIPE)

	cfg := serverConfig{
		addr:      *addr,
		token:     *token,
		root:      *root,
		public:    *public,
		allow:     *allow,
		parentPID: *parent,
	}
	if *daemon {
		os.Exit(runSupervisor(cfg))
	}
	os.Exit(runServer(cfg))
}

// runServer 启动真正的 HTTP 服务本体，直到手动停服或收到终止信号。
func runServer(cfg serverConfig) int {
	logger := log.New(os.Stderr, "[databridge-http] ", log.LstdFlags)
	// shutdownCh 在收到 POST /t/<token>/__shutdown 或父进程退出时关闭，用于让 App 优雅停服。
	shutdownCh := make(chan struct{})
	var shutdownOnce sync.Once
	requestShutdown := func() {
		shutdownOnce.Do(func() { close(shutdownCh) })
	}

	handler, err := NewHandler(Options{
		Token:      cfg.token,
		Root:       cfg.root,
		Public:     cfg.public,
		Allow:      strings.Split(cfg.allow, ","),
		OnShutdown: requestShutdown,
	})
	if err != nil {
		logger.Fatalf("参数无效：%v", err)
	}

	ln, err := net.Listen("tcp", cfg.addr)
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
	// 非守护模式随 App 存活：父进程（App）被系统回收或强杀后，服务自行退出，避免留下孤儿进程。
	if cfg.parentPID > 0 {
		go watchParent(cfg.parentPID, logger, requestShutdown)
	}

	if err := server.Serve(ln); err != nil && !errors.Is(err, http.ErrServerClosed) {
		logger.Fatalf("服务异常退出：%v", err)
	}
	logger.Print("已退出")
	return 0
}

// runSupervisor 是守护进程入口：反复拉起 HTTP 服务子进程并转发它的输出。
//   - 子进程正常退出（exit 0，例如收到 __shutdown 或 SIGTERM）→ 守护进程退出；
//   - 子进程还没开始监听就失败（例如端口被占用）→ 直接返回子进程退出码，不反复重启；
//   - 子进程监听成功后异常退出 → 1 秒后自动重启。
func runSupervisor(cfg serverConfig) int {
	exe, err := os.Executable()
	if err != nil {
		fmt.Fprintf(os.Stderr, "[databridge-daemon] 无法定位可执行文件：%v\n", err)
		return 1
	}
	// 脱离 App 的会话与进程组，App 退出或任务被划掉后守护进程仍能继续在后台运行。
	_, _ = syscall.Setsid()

	sigCh := make(chan os.Signal, 1)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)

	args := cfg.childArgs()
	for {
		cmd := exec.Command(exe, args...)
		cmd.Stderr = os.Stderr
		stdout, err := cmd.StdoutPipe()
		if err != nil {
			fmt.Fprintf(os.Stderr, "[databridge-daemon] 创建输出管道失败：%v\n", err)
			return 1
		}
		if err := cmd.Start(); err != nil {
			fmt.Fprintf(os.Stderr, "[databridge-daemon] 启动子服务失败：%v\n", err)
			return 1
		}

		var started atomic.Bool
		scanDone := make(chan struct{})
		go func() {
			defer close(scanDone)
			scanner := bufio.NewScanner(stdout)
			for scanner.Scan() {
				line := scanner.Text()
				if strings.HasPrefix(line, "LISTEN ") {
					started.Store(true)
				}
				fmt.Println(line)
			}
		}()

		stopping := false
		waiting := true
		for waiting {
			select {
			case sig := <-sigCh:
				stopping = true
				_ = cmd.Process.Signal(sig)
			case <-scanDone:
				waiting = false
			}
		}
		waitErr := cmd.Wait()

		if waitErr == nil || stopping {
			return 0
		}
		if !started.Load() {
			if exitErr, ok := waitErr.(*exec.ExitError); ok {
				return exitErr.ExitCode()
			}
			return 1
		}
		fmt.Fprintf(os.Stderr, "[databridge-daemon] 子服务异常退出（%v），1 秒后自动重启\n", waitErr)
		select {
		case sig := <-sigCh:
			// 等待重启期间收到停止信号，直接结束守护进程。
			_ = sig
			return 0
		case <-time.After(time.Second):
		}
	}
}

// processAlive 判断指定 PID 的进程是否仍然存在。
func processAlive(pid int) bool {
	if pid <= 0 {
		return false
	}
	err := syscall.Kill(pid, 0)
	return err == nil || errors.Is(err, syscall.EPERM)
}

// watchParent 每隔一秒检查父进程是否存活；父进程消失后调用 onGone 停止服务。
func watchParent(pid int, logger *log.Logger, onGone func()) {
	ticker := time.NewTicker(time.Second)
	defer ticker.Stop()
	for range ticker.C {
		if !processAlive(pid) {
			logger.Printf("父进程 %d 已退出，服务随之停止", pid)
			onGone()
			return
		}
	}
}
