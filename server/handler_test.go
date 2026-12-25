package main

import (
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// 测试里使用的公开路径前缀与令牌。
const (
	testToken  = "secret"
	testPublic = "/storage/emulated/0"
	testAllow  = "/storage/emulated/0/Android/data"
)

// newTestEnv 构建一个临时目录 + 处理器：
//
//	<root>/Android/data/cc.vod.mov/files/Video/Download/abc/video_0.ts
//	<root>/Android/data/cc.vod.mov/files/Video/Download/abc/index.m3u8
//	<root>/Android/data/other.txt
//	<root>/Download/out.txt                       （在白名单之外）
//	<root>/Android/data/cc.vod.mov/escape.txt     （指向白名单之外的符号链接）
//	<root>/Android/data/cc.vod.mov/inside.txt     （指向白名单之内的符号链接）
func newTestEnv(t *testing.T) (string, http.Handler, *bool) {
	t.Helper()
	root := t.TempDir()

	write := func(rel, content string) {
		t.Helper()
		p := filepath.Join(root, filepath.FromSlash(rel))
		if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(p, []byte(content), 0o644); err != nil {
			t.Fatal(err)
		}
	}

	write("Android/data/cc.vod.mov/files/Video/Download/abc/video_0.ts", "0123456789")
	write("Android/data/cc.vod.mov/files/Video/Download/abc/index.m3u8",
		"#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10.0,\n"+
			"/storage/emulated/0/Android/data/cc.vod.mov/files/Video/Download/abc/video_0.ts\n"+
			"#EXTINF:10.0,\nvideo_0.ts\n")
	write("Android/data/other.txt", "other")
	write("Download/out.txt", "out")

	if err := os.Symlink(filepath.Join(root, "Download/out.txt"),
		filepath.Join(root, "Android/data/cc.vod.mov/escape.txt")); err != nil {
		t.Fatal(err)
	}
	if err := os.Symlink(filepath.Join(root, "Android/data/other.txt"),
		filepath.Join(root, "Android/data/cc.vod.mov/inside.txt")); err != nil {
		t.Fatal(err)
	}

	shutdownCalled := new(bool)
	h, err := NewHandler(Options{
		Token:  testToken,
		Root:   root,
		Public: testPublic,
		Allow:  []string{testAllow},
		OnShutdown: func() {
			*shutdownCalled = true
		},
	})
	if err != nil {
		t.Fatalf("NewHandler 失败: %v", err)
	}
	return root, h, shutdownCalled
}

// do 发起一次请求并返回 ResponseRecorder。
func do(h http.Handler, method, target string, headers ...string) *httptest.ResponseRecorder {
	req := httptest.NewRequest(method, target, nil)
	for i := 0; i+1 < len(headers); i += 2 {
		req.Header.Set(headers[i], headers[i+1])
	}
	rec := httptest.NewRecorder()
	h.ServeHTTP(rec, req)
	return rec
}

// 白名单内文件的公开路径前缀。
const fileBase = "/t/" + testToken + testPublic + "/Android/data/cc.vod.mov"

func TestTokenValidation(t *testing.T) {
	_, h, _ := newTestEnv(t)
	target := testPublic + "/Android/data/other.txt"

	cases := []struct {
		name string
		path string
		want int
	}{
		{"无 token 前缀", target, http.StatusNotFound},
		{"错误 token", "/t/wrong" + target, http.StatusNotFound},
		{"token 后缺斜杠直接接路径", "/t/" + testToken + "storage/emulated/0/Android/data/other.txt", http.StatusNotFound},
		{"token 以正确值为前缀但不等", "/t/secretx" + target, http.StatusNotFound},
		{"正确 token", "/t/" + testToken + target, http.StatusOK},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := do(h, http.MethodGet, tc.path).Code; got != tc.want {
				t.Fatalf("GET %s 状态码 = %d，期望 %d", tc.path, got, tc.want)
			}
		})
	}
}

func TestServeFileAndContentType(t *testing.T) {
	_, h, _ := newTestEnv(t)

	rec := do(h, http.MethodGet, fileBase+"/files/Video/Download/abc/video_0.ts")
	if rec.Code != http.StatusOK {
		t.Fatalf("状态码 = %d，期望 200", rec.Code)
	}
	if got := rec.Body.String(); got != "0123456789" {
		t.Fatalf("响应体 = %q，期望 %q", got, "0123456789")
	}
	if ct := rec.Header().Get("Content-Type"); !strings.HasPrefix(ct, "video/mp2t") {
		t.Fatalf("ts 的 Content-Type = %q，期望 video/mp2t", ct)
	}

	rec = do(h, http.MethodGet, fileBase+"/files/Video/Download/abc/index.m3u8")
	if ct := rec.Header().Get("Content-Type"); !strings.HasPrefix(ct, "application/vnd.apple.mpegurl") {
		t.Fatalf("m3u8 的 Content-Type = %q，期望 application/vnd.apple.mpegurl", ct)
	}
}

func TestM3u8AbsolutePathRewrite(t *testing.T) {
	_, h, _ := newTestEnv(t)
	target := fileBase + "/files/Video/Download/abc/index.m3u8"

	rec := do(h, http.MethodGet, target)
	if rec.Code != http.StatusOK {
		t.Fatalf("状态码 = %d，期望 200", rec.Code)
	}
	body := rec.Body.String()
	wantAbs := "/t/" + testToken + testPublic + "/Android/data/cc.vod.mov/files/Video/Download/abc/video_0.ts"
	if !strings.Contains(body, "\n"+wantAbs+"\n") {
		t.Fatalf("绝对分片路径应补上令牌前缀，实际：%q", body)
	}
	if strings.Contains(body, "/t/"+testToken+"/t/") {
		t.Fatalf("已经是令牌路径的行不应重复加前缀，实际：%q", body)
	}
	if !strings.Contains(body, "\nvideo_0.ts\n") {
		t.Fatalf("相对分片路径应保持原样，实际：%q", body)
	}
	if !strings.HasPrefix(body, "#EXTM3U\n") {
		t.Fatalf("注释与头部应保持原样，实际：%q", body)
	}
	if got := do(h, http.MethodGet, wantAbs).Code; got != http.StatusOK {
		t.Fatalf("改写后的分片地址状态码 = %d，期望 200", got)
	}

	head := do(h, http.MethodHead, target)
	if head.Code != http.StatusOK || head.Body.Len() != 0 {
		t.Fatalf("HEAD 播放列表应返回 200 且无响应体，实际 %d，长度 %d", head.Code, head.Body.Len())
	}

	// 纯函数边界：CRLF、无令牌路径、已是 /t/ 前缀的行。
	got := string(rewritePlaylistPaths([]byte("#EXTM3U\r\n/storage/a.ts\r\n/t/x/b.ts\r\n"), "tok"))
	want := "#EXTM3U\r\n/t/tok/storage/a.ts\r\n/t/x/b.ts\r\n"
	if got != want {
		t.Fatalf("rewritePlaylistPaths = %q，期望 %q", got, want)
	}
}

func TestRangeAndHead(t *testing.T) {
	_, h, _ := newTestEnv(t)
	target := fileBase + "/files/Video/Download/abc/video_0.ts"

	rec := do(h, http.MethodGet, target, "Range", "bytes=2-5")
	if rec.Code != http.StatusPartialContent {
		t.Fatalf("Range 请求状态码 = %d，期望 206", rec.Code)
	}
	if got := rec.Body.String(); got != "2345" {
		t.Fatalf("Range 响应体 = %q，期望 %q", got, "2345")
	}
	if cr := rec.Header().Get("Content-Range"); cr != "bytes 2-5/10" {
		t.Fatalf("Content-Range = %q，期望 bytes 2-5/10", cr)
	}

	rec = do(h, http.MethodHead, target)
	if rec.Code != http.StatusOK {
		t.Fatalf("HEAD 状态码 = %d，期望 200", rec.Code)
	}
	if rec.Body.Len() != 0 {
		t.Fatalf("HEAD 不应返回响应体，实际长度 %d", rec.Body.Len())
	}
}

func TestAllowlistAndTraversal(t *testing.T) {
	_, h, _ := newTestEnv(t)

	cases := []struct {
		name   string
		target string
		want   int
	}{
		{"白名单之外", "/t/" + testToken + testPublic + "/Download/out.txt", http.StatusNotFound},
		{"直接 .. 越界", "/t/" + testToken + testPublic + "/Android/data/../Download/out.txt", http.StatusNotFound},
		{"编码的 .. 越界", "/t/" + testToken + testPublic + "/Android/data/%2e%2e/Download/out.txt", http.StatusNotFound},
		{"白名单边界（datax 不是 data）", "/t/" + testToken + testPublic + "/Android/datax/other.txt", http.StatusNotFound},
		{"白名单目录本身可列出", "/t/" + testToken + testAllow, http.StatusOK},
		{"public 根不在白名单", "/t/" + testToken + testPublic, http.StatusNotFound},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := do(h, http.MethodGet, tc.target).Code; got != tc.want {
				t.Fatalf("GET %s 状态码 = %d，期望 %d", tc.target, got, tc.want)
			}
		})
	}
}

func TestSymlinkEscape(t *testing.T) {
	_, h, _ := newTestEnv(t)

	if got := do(h, http.MethodGet, fileBase+"/escape.txt").Code; got != http.StatusNotFound {
		t.Fatalf("指向白名单之外的符号链接应返回 404，实际 %d", got)
	}
	rec := do(h, http.MethodGet, fileBase+"/inside.txt")
	if rec.Code != http.StatusOK || rec.Body.String() != "other" {
		t.Fatalf("指向白名单之内的符号链接应可访问，实际状态码 %d，响应体 %q", rec.Code, rec.Body.String())
	}
}

func TestDirectoryListing(t *testing.T) {
	_, h, _ := newTestEnv(t)
	rec := do(h, http.MethodGet, fileBase+"/files")
	if rec.Code != http.StatusOK {
		t.Fatalf("目录请求状态码 = %d，期望 200", rec.Code)
	}
	if ct := rec.Header().Get("Content-Type"); !strings.HasPrefix(ct, "text/html") {
		t.Fatalf("目录 Content-Type = %q，期望 text/html", ct)
	}
	if body := rec.Body.String(); !strings.Contains(body, "Video/") {
		t.Fatalf("目录页应包含子目录 Video/，实际：%s", body)
	}
}

func TestPingAndShutdown(t *testing.T) {
	_, h, shutdownCalled := newTestEnv(t)

	rec := do(h, http.MethodGet, "/t/"+testToken+"/__ping")
	if rec.Code != http.StatusOK || rec.Body.String() != "ok" {
		t.Fatalf("__ping 响应异常：%d %q", rec.Code, rec.Body.String())
	}
	if got := do(h, http.MethodPost, "/t/"+testToken+"/__ping").Code; got != http.StatusMethodNotAllowed {
		t.Fatalf("POST __ping 状态码 = %d，期望 405", got)
	}
	if *shutdownCalled {
		t.Fatal("尚未调用 __shutdown，OnShutdown 不应被触发")
	}
	if got := do(h, http.MethodGet, "/t/"+testToken+"/__shutdown").Code; got != http.StatusMethodNotAllowed {
		t.Fatalf("GET __shutdown 状态码 = %d，期望 405", got)
	}
	if got := do(h, http.MethodPost, "/t/"+testToken+"/__shutdown").Code; got != http.StatusOK {
		t.Fatalf("POST __shutdown 状态码 = %d，期望 200", got)
	}
	if !*shutdownCalled {
		t.Fatal("POST __shutdown 后应触发 OnShutdown")
	}
}

func TestMethodNotAllowed(t *testing.T) {
	_, h, _ := newTestEnv(t)
	if got := do(h, http.MethodPut, fileBase+"/files").Code; got != http.StatusMethodNotAllowed {
		t.Fatalf("PUT 状态码 = %d，期望 405", got)
	}
}

func TestNewHandlerValidation(t *testing.T) {
	root := t.TempDir()
	cases := []struct {
		name string
		opts Options
	}{
		{"空 token", Options{Root: root, Public: testPublic, Allow: []string{testAllow}}},
		{"相对 root", Options{Token: "t", Root: "relative", Public: testPublic, Allow: []string{testAllow}}},
		{"allow 不在 public 下", Options{Token: "t", Root: root, Public: testPublic, Allow: []string{"/etc"}}},
		{"没有 allow", Options{Token: "t", Root: root, Public: testPublic}},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if _, err := NewHandler(tc.opts); err == nil {
				t.Fatalf("期望 NewHandler 返回错误")
			}
		})
	}
}
