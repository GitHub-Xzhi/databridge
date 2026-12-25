package main

import (
	"crypto/subtle"
	"fmt"
	"html"
	"io"
	"io/fs"
	"mime"
	"net/http"
	"net/url"
	"os"
	"path"
	"path/filepath"
	"strconv"
	"strings"
)

// Options 是 HTTP 服务的可配置项。
type Options struct {
	// Token 是 URL 中 /t/<token>/ 的访问令牌（必填）。
	Token string
	// Root 是真实文件系统的根目录（例如 /data/media/0）。
	Root string
	// Public 是 URL 中对外暴露的路径前缀（例如 /storage/emulated/0）。
	Public string
	// Allow 是允许访问的公开路径前缀列表（在 Public 之下，例如 /storage/emulated/0/Android/data）。
	Allow []string
	// OnShutdown 在收到 POST /t/<token>/__shutdown 时调用，可为 nil。
	OnShutdown func()
}

// handler 是 http.Handler 的实现。
type handler struct {
	opts         Options
	public       string
	allows       []string
	token        []byte
	rootResolved string
}

// NewHandler 校验参数并返回 HTTP 处理器。
func NewHandler(opts Options) (http.Handler, error) {
	if opts.Token == "" {
		return nil, fmt.Errorf("token 不能为空")
	}
	if !filepath.IsAbs(opts.Root) {
		return nil, fmt.Errorf("root 必须是绝对路径: %q", opts.Root)
	}
	if !strings.HasPrefix(opts.Public, "/") {
		return nil, fmt.Errorf("public 必须是绝对路径: %q", opts.Public)
	}
	rootResolved, err := filepath.EvalSymlinks(opts.Root)
	if err != nil {
		return nil, fmt.Errorf("解析 root 失败: %w", err)
	}

	public := path.Clean(opts.Public)
	allows := make([]string, 0, len(opts.Allow))
	for _, a := range opts.Allow {
		a = path.Clean(strings.TrimSpace(a))
		if a == "." || a == "/" {
			continue
		}
		if !hasPathPrefix(a, public) {
			return nil, fmt.Errorf("allow 前缀 %q 不在 public %q 之下", a, public)
		}
		allows = append(allows, a)
	}
	if len(allows) == 0 {
		return nil, fmt.Errorf("至少需要一个有效的 allow 前缀")
	}
	return &handler{
		opts:         opts,
		public:       public,
		allows:       allows,
		token:        []byte(opts.Token),
		rootResolved: rootResolved,
	}, nil
}

// ServeHTTP 处理所有请求。URL 形如：
//
//	/t/<token>/<public 路径>[/...][?query]
//
// 其中 <public 路径> 以 Public 前缀开头（默认 /storage/emulated/0/Android/data/...）。
func (h *handler) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodGet, http.MethodHead, http.MethodPost:
	default:
		w.Header().Set("Allow", "GET, HEAD")
		http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
		return
	}

	cleanPath := path.Clean(r.URL.Path)

	// 先校验 /t/<token>/ 前缀。
	if !strings.HasPrefix(cleanPath, "/t/") {
		h.notFound(w)
		return
	}
	rest := strings.TrimPrefix(cleanPath, "/t/")
	token, tail, ok := strings.Cut(rest, "/")
	if !ok || subtle.ConstantTimeCompare([]byte(token), h.token) != 1 {
		h.notFound(w)
		return
	}

	// 管理接口：只认 GET 的 __ping 与 POST 的 __shutdown。
	switch tail {
	case "__ping":
		if r.Method == http.MethodPost {
			h.methodNotAllowed(w, "GET, HEAD")
			return
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = io.WriteString(w, "ok")
		return
	case "__shutdown":
		if r.Method != http.MethodPost {
			h.methodNotAllowed(w, "POST")
			return
		}
		w.Header().Set("Content-Type", "text/plain; charset=utf-8")
		_, _ = io.WriteString(w, "bye")
		if h.opts.OnShutdown != nil {
			h.opts.OnShutdown()
		}
		return
	}

	// 其余只允许读请求。
	if r.Method == http.MethodPost {
		h.methodNotAllowed(w, "GET, HEAD")
		return
	}

	publicPath := "/" + tail
	realPath, ok := h.resolve(publicPath)
	if !ok {
		h.notFound(w)
		return
	}

	info, err := os.Stat(realPath)
	if err != nil {
		h.notFound(w)
		return
	}
	if info.IsDir() {
		h.serveDir(w, r, realPath, publicPath)
		return
	}
	h.serveFile(w, r, realPath, info, token)
}

// resolve 把公开路径映射为真实路径；不在允许范围（含符号链接逃逸）时返回 false。
func (h *handler) resolve(publicPath string) (string, bool) {
	publicPath = path.Clean(publicPath)
	if !hasPathPrefix(publicPath, h.public) || !h.allowed(publicPath) {
		return "", false
	}

	rel := strings.TrimPrefix(strings.TrimPrefix(publicPath, h.public), "/")
	realPath := filepath.Join(h.opts.Root, filepath.FromSlash(rel))
	if !pathWithin(realPath, h.opts.Root) {
		return "", false
	}

	// 解析符号链接，防止借链接跳出允许范围。
	resolved, err := filepath.EvalSymlinks(realPath)
	if err != nil || !pathWithin(resolved, h.rootResolved) {
		return "", false
	}

	// 用解析后的真实路径反推公开路径，再核对一次白名单。
	relResolved, err := filepath.Rel(h.rootResolved, resolved)
	if err != nil {
		return "", false
	}
	resolvedPublic := path.Join(h.public, filepath.ToSlash(relResolved))
	if !h.allowed(resolvedPublic) {
		return "", false
	}
	return resolved, true
}

// allowed 判断公开路径是否命中任一 allow 前缀（按目录边界匹配）。
func (h *handler) allowed(publicPath string) bool {
	for _, a := range h.allows {
		if hasPathPrefix(publicPath, a) {
			return true
		}
	}
	return false
}

// serveFile 输出普通文件：MIME 由扩展名决定，Range 等由 http.ServeContent 处理。
// m3u8/m3u 会先改写站内绝对路径并补上令牌前缀，再整段输出。
func (h *handler) serveFile(w http.ResponseWriter, r *http.Request, realPath string, info fs.FileInfo, token string) {
	f, err := os.Open(realPath)
	if err != nil {
		h.notFound(w)
		return
	}
	defer f.Close()

	w.Header().Set("Content-Type", contentTypeFor(realPath))
	w.Header().Set("X-Content-Type-Options", "nosniff")

	if ext := strings.ToLower(path.Ext(realPath)); ext == ".m3u8" || ext == ".m3u" {
		data, err := io.ReadAll(f)
		if err != nil {
			h.notFound(w)
			return
		}
		out := rewritePlaylistPaths(data, token)
		w.Header().Set("Content-Length", strconv.Itoa(len(out)))
		if r.Method == http.MethodHead {
			return
		}
		_, _ = w.Write(out)
		return
	}

	http.ServeContent(w, r, info.Name(), info.ModTime(), f)
}

// rewritePlaylistPaths 给 m3u8/m3u 中以 "/" 开头的资源行补上 /t/<token> 前缀。
// 播放列表里的分片常写成 /storage/emulated/0/... 这样的站内绝对路径，播放器按主机根
// 解析时会丢掉令牌前缀而 404；相对路径行无需改动，会相对当前播放列表地址（已含令牌）解析。
func rewritePlaylistPaths(data []byte, token string) []byte {
	lines := strings.Split(string(data), "\n")
	changed := false
	for i, raw := range lines {
		line := strings.TrimSuffix(raw, "\r")
		if line == "" || strings.HasPrefix(line, "#") || !strings.HasPrefix(line, "/") {
			continue
		}
		if strings.HasPrefix(line, "/t/") {
			continue
		}
		lines[i] = "/t/" + token + line + raw[len(line):]
		changed = true
	}
	if !changed {
		return data
	}
	return []byte(strings.Join(lines, "\n"))
}

// serveDir 输出一个最简目录页，方便在浏览器里核对（App 自己的列表走 root ls）。
func (h *handler) serveDir(w http.ResponseWriter, r *http.Request, realPath, publicPath string) {
	entries, err := os.ReadDir(realPath)
	if err != nil {
		h.notFound(w)
		return
	}
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	if r.Method == http.MethodHead {
		return
	}

	base := r.URL.EscapedPath()
	if !strings.HasSuffix(base, "/") {
		base += "/"
	}
	title := html.EscapeString(publicPath)
	fmt.Fprintf(w, "<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\">"+
		"<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"+
		"<title>%s</title></head><body><h1>%s</h1><ul>\n", title, title)
	for _, e := range entries {
		name := e.Name()
		suffix := ""
		if e.IsDir() {
			suffix = "/"
		}
		fmt.Fprintf(w, "<li><a href=\"%s%s\">%s%s</a></li>\n",
			url.PathEscape(name), suffix, html.EscapeString(name), suffix)
	}
	fmt.Fprint(w, "</ul></body></html>\n")
}

// notFound 统一返回 404，不暴露路径是否存在、token 是否正确。
func (h *handler) notFound(w http.ResponseWriter) {
	http.Error(w, "not found", http.StatusNotFound)
}

// methodNotAllowed 统一返回 405。
func (h *handler) methodNotAllowed(w http.ResponseWriter, allow string) {
	w.Header().Set("Allow", allow)
	http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
}

// hasPathPrefix 判断 p 是否等于 prefix 或位于 prefix 目录之下。
func hasPathPrefix(p, prefix string) bool {
	return p == prefix || strings.HasPrefix(p, prefix+"/")
}

// pathWithin 判断 p 是否位于 root 之内（含 root 本身）。
func pathWithin(p, root string) bool {
	rel, err := filepath.Rel(root, p)
	if err != nil {
		return false
	}
	return rel == "." || (rel != ".." && !strings.HasPrefix(rel, ".."+string(filepath.Separator)))
}

// 常见音视频扩展名的 MIME 覆盖表（m3u8 / ts 是重点）。
var customContentTypes = map[string]string{
	".m3u8": "application/vnd.apple.mpegurl",
	".m3u":  "audio/x-mpegurl",
	".ts":   "video/mp2t",
	".m4s":  "video/iso.segment",
	".mpd":  "application/dash+xml",
	".mp4":  "video/mp4",
	".m4v":  "video/mp4",
	".mkv":  "video/x-matroska",
	".webm": "video/webm",
	".avi":  "video/x-msvideo",
	".mov":  "video/quicktime",
	".flv":  "video/x-flv",
	".rmvb": "application/vnd.rn-realmedia-vbr",
	".mp3":  "audio/mpeg",
	".m4a":  "audio/mp4",
	".aac":  "audio/aac",
	".flac": "audio/flac",
	".wav":  "audio/wav",
	".ogg":  "audio/ogg",
	".jpg":  "image/jpeg",
	".jpeg": "image/jpeg",
	".png":  "image/png",
	".webp": "image/webp",
	".gif":  "image/gif",
	".srt":  "application/x-subrip",
	".ass":  "text/x-ssa",
	".vtt":  "text/vtt",
}

// contentTypeFor 按扩展名返回 Content-Type，未知类型回退到 application/octet-stream。
func contentTypeFor(name string) string {
	ext := strings.ToLower(path.Ext(name))
	if ct, ok := customContentTypes[ext]; ok {
		return ct
	}
	if ct := mime.TypeByExtension(ext); ct != "" {
		return ct
	}
	return "application/octet-stream"
}
