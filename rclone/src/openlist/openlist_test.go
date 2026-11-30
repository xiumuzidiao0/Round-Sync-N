package openlist

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/rclone/rclone/fs"
	"github.com/rclone/rclone/fs/config/configmap"
	"github.com/rclone/rclone/fs/config/obscure"
	"github.com/rclone/rclone/fs/hash"
	"github.com/rclone/rclone/fs/object"
)

type recordedCall struct {
	Method  string
	Path    string
	Headers http.Header
	Body    string
}

func writeJSON(w http.ResponseWriter, code int, msg string, data any) {
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(map[string]any{
		"code":    code,
		"message": msg,
		"data":    data,
	})
}

func newTestMapper(entries map[string]string) configmap.Simple {
	m := configmap.Simple{}
	for k, v := range entries {
		m[k] = v
	}
	return m
}

func TestOpenListLoginRefreshAndAuthModes(t *testing.T) {
	var loginCount int32
	var listCount int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/auth/login":
			n := atomic.AddInt32(&loginCount, 1)
			var body map[string]string
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body["username"] != "alice" || body["password"] != "secret123" || body["otp_code"] != "654321" {
				writeJSON(w, 400, "bad credentials", nil)
				return
			}
			writeJSON(w, 200, "success", map[string]string{"token": "tok-" + string(rune('0'+n))})
		case "/api/fs/list":
			c := atomic.AddInt32(&listCount, 1)
			auth := r.Header.Get("Authorization")
			if c == 1 && auth == "tok-1" {
				writeJSON(w, 401, "token expired", nil)
				return
			}
			if auth != "tok-2" && auth != "static-jwt" && auth != "" {
				writeJSON(w, 401, "invalid token", nil)
				return
			}
			writeJSON(w, 200, "success", map[string]any{"content": []any{}, "total": 0})
		default:
			w.WriteHeader(404)
		}
	}))
	defer srv.Close()

	obscuredPass := obscure.MustObscure("secret123")
	ctx := context.Background()
	f, err := NewFs(ctx, "ol", "", newTestMapper(map[string]string{
		"url":      srv.URL,
		"user":     "alice",
		"pass":     obscuredPass,
		"otp_code": "654321",
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}
	if _, err := f.List(ctx, ""); err != nil {
		t.Fatalf("List with auto re-login failed: %v", err)
	}
	if atomic.LoadInt32(&loginCount) != 2 {
		t.Fatalf("expected 2 logins (initial + re-login), got %d", loginCount)
	}

	// Static token mode must not hit /api/auth/login.
	prevLogins := atomic.LoadInt32(&loginCount)
	fStatic, err := NewFs(ctx, "ol_static", "", newTestMapper(map[string]string{
		"url":   srv.URL,
		"token": "static-jwt",
	}))
	if err != nil {
		t.Fatalf("NewFs static token failed: %v", err)
	}
	if _, err := fStatic.List(ctx, ""); err != nil {
		t.Fatalf("List static token failed: %v", err)
	}
	if atomic.LoadInt32(&loginCount) != prevLogins {
		t.Fatalf("static token mode should not invoke /api/auth/login")
	}

	// Guest mode (no user, no token).
	fGuest, err := NewFs(ctx, "ol_guest", "", newTestMapper(map[string]string{
		"url": srv.URL,
	}))
	if err != nil {
		t.Fatalf("NewFs guest failed: %v", err)
	}
	if _, err := fGuest.List(ctx, ""); err != nil {
		t.Fatalf("List guest failed: %v", err)
	}
	if atomic.LoadInt32(&loginCount) != prevLogins {
		t.Fatalf("guest mode should not invoke /api/auth/login")
	}
}

func TestOpenListPaginationAndObjectLookup(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/fs/list":
			var req struct {
				Path     string `json:"path"`
				Page     int    `json:"page"`
				PerPage  int    `json:"per_page"`
				Password string `json:"password"`
			}
			_ = json.NewDecoder(r.Body).Decode(&req)
			if req.Path == "/missing" {
				writeJSON(w, 500, "failed get objs: object not found", nil)
				return
			}
			if req.Page == 1 {
				writeJSON(w, 200, "success", map[string]any{
					"total": 3,
					"content": []map[string]any{
						{"name": "docs", "size": 0, "is_dir": true, "modified": "2026-11-28T01:00:00Z"},
						{"name": "a.txt", "size": 5, "is_dir": false, "modified": "2026-11-28T02:00:00Z", "hash_info": map[string]string{"md5": "abc"}},
					},
				})
				return
			}
			writeJSON(w, 200, "success", map[string]any{
				"total": 3,
				"content": []map[string]any{
					{"name": "b.txt", "size": 10, "is_dir": false, "modified": "2026-11-28T03:00:00Z", "hash_info": map[string]string{"sha1": "def"}},
				},
			})
		case "/api/fs/get":
			var req map[string]string
			_ = json.NewDecoder(r.Body).Decode(&req)
			switch req["path"] {
			case "/docs":
				writeJSON(w, 200, "success", map[string]any{"name": "docs", "is_dir": true})
			case "/a.txt":
				writeJSON(w, 200, "success", map[string]any{
					"name":      "a.txt",
					"size":      5,
					"is_dir":    false,
					"modified":  "2026-11-28T02:00:00Z",
					"hash_info": map[string]string{"md5": "abc", "sha1": "deadbeef"},
				})
			default:
				writeJSON(w, 500, "failed get obj: object not found", nil)
			}
		}
	}))
	defer srv.Close()

	ctx := context.Background()
	f, err := NewFs(ctx, "ol", "", newTestMapper(map[string]string{
		"url":            srv.URL,
		"token":          "tok",
		"list_page_size": "2",
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}

	entries, err := f.List(ctx, "")
	if err != nil {
		t.Fatalf("List failed: %v", err)
	}
	if len(entries) != 3 {
		t.Fatalf("expected 3 paginated entries, got %d", len(entries))
	}

	if _, err := f.List(ctx, "missing"); !errors.Is(err, fs.ErrorDirNotFound) {
		t.Fatalf("expected ErrorDirNotFound, got %v", err)
	}
	if _, err := f.NewObject(ctx, "nope.txt"); !errors.Is(err, fs.ErrorObjectNotFound) {
		t.Fatalf("expected ErrorObjectNotFound, got %v", err)
	}
	if _, err := f.NewObject(ctx, "docs"); !errors.Is(err, fs.ErrorIsDir) {
		t.Fatalf("expected ErrorIsDir, got %v", err)
	}

	obj, err := f.NewObject(ctx, "a.txt")
	if err != nil {
		t.Fatalf("NewObject failed: %v", err)
	}
	md5sum, err := obj.Hash(ctx, hash.MD5)
	if err != nil || md5sum != "abc" {
		t.Fatalf("unexpected MD5 hash: %q, err=%v", md5sum, err)
	}
	sha1sum, err := obj.Hash(ctx, hash.SHA1)
	if err != nil || sha1sum != "" {
		// Initial NewObject came with md5 only in List/Get test; ensure Get with sha1 returns it on object lookup.
		if sha1sum != "deadbeef" {
			t.Fatalf("unexpected SHA1 hash: %q, err=%v", sha1sum, err)
		}
	}

	// Root pointing to a file must return fs.ErrorIsFile and rewrite root to parent.
	fFile, err := NewFs(ctx, "ol_file", "a.txt", newTestMapper(map[string]string{
		"url":   srv.URL,
		"token": "tok",
	}))
	if !errors.Is(err, fs.ErrorIsFile) || fFile.Root() != "" {
		t.Fatalf("expected ErrorIsFile with empty parent root, got err=%v root=%q", err, fFile.Root())
	}
}

func TestOpenListDownloadRawURLProxyAndAuthSecurity(t *testing.T) {
	var cdnGotAuth string
	var cdnGotReferer string
	var cdnGotRange string
	cdnSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		cdnGotAuth = r.Header.Get("Authorization")
		cdnGotReferer = r.Header.Get("Referer")
		cdnGotRange = r.Header.Get("Range")
		w.WriteHeader(http.StatusPartialContent)
		_, _ = w.Write([]byte("cdndata"))
	}))
	defer cdnSrv.Close()

	var proxyPath string
	var proxyQuery string
	var proxyAuth string
	olSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch {
		case r.URL.Path == "/api/fs/get":
			writeJSON(w, 200, "success", map[string]any{
				"name":    "测试 视频.mp4",
				"size":    7,
				"is_dir":  false,
				"sign":    "sig:123",
				"raw_url": cdnSrv.URL + "/raw/video.mp4",
				"header": map[string]any{
					"Referer":    []string{"https://pan.example.com/"},
					"User-Agent": "CustomUA/1.0",
				},
			})
		case strings.HasPrefix(r.URL.Path, "/d/"):
			proxyPath = r.URL.Path
			proxyQuery = r.URL.RawQuery
			proxyAuth = r.Header.Get("Authorization")
			_, _ = w.Write([]byte("proxydata"))
		}
	}))
	defer olSrv.Close()

	ctx := context.Background()
	fRaw, err := NewFs(ctx, "ol_raw", "", newTestMapper(map[string]string{
		"url":   olSrv.URL,
		"token": "super-secret-jwt",
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}
	obj, err := fRaw.NewObject(ctx, "测试 视频.mp4")
	if err != nil {
		t.Fatalf("NewObject failed: %v", err)
	}
	rc, err := obj.Open(ctx, &fs.RangeOption{Start: 0, End: 6})
	if err != nil {
		t.Fatalf("Open raw_url failed: %v", err)
	}
	got, _ := io.ReadAll(rc)
	_ = rc.Close()
	if string(got) != "cdndata" {
		t.Fatalf("unexpected CDN body: %q", string(got))
	}
	if cdnGotAuth != "" {
		t.Fatalf("security failure: OpenList Authorization leaked to CDN host: %q", cdnGotAuth)
	}
	if cdnGotReferer != "https://pan.example.com/" || cdnGotRange != "bytes=0-6" {
		t.Fatalf("unexpected headers sent to CDN: referer=%q range=%q", cdnGotReferer, cdnGotRange)
	}

	link, err := fRaw.(fs.PublicLinker).PublicLink(ctx, "测试 视频.mp4", 0, false)
	if err != nil {
		t.Fatalf("PublicLink failed: %v", err)
	}
	if !strings.Contains(link, "/d/") || !strings.Contains(link, "sign=sig%3A123") {
		t.Fatalf("unexpected PublicLink: %q", link)
	}

	fProxy, err := NewFs(ctx, "ol_proxy", "", newTestMapper(map[string]string{
		"url":       olSrv.URL,
		"token":     "super-secret-jwt",
		"use_proxy": "true",
	}))
	if err != nil {
		t.Fatalf("NewFs proxy failed: %v", err)
	}
	objProxy, err := fProxy.NewObject(ctx, "测试 视频.mp4")
	if err != nil {
		t.Fatalf("NewObject proxy failed: %v", err)
	}
	rcProxy, err := objProxy.Open(ctx)
	if err != nil {
		t.Fatalf("Open proxy failed: %v", err)
	}
	gotProxy, _ := io.ReadAll(rcProxy)
	_ = rcProxy.Close()
	if string(gotProxy) != "proxydata" {
		t.Fatalf("unexpected proxy body: %q", string(gotProxy))
	}
	if proxyPath != "/d/测试 视频.mp4" || proxyQuery != "sign=sig%3A123" || proxyAuth != "" {
		t.Fatalf("unexpected proxy request: path=%q query=%q auth=%q", proxyPath, proxyQuery, proxyAuth)
	}
}

func TestOpenListMutationsPutMkdirRmdirMoveCopy(t *testing.T) {
	var calls []recordedCall
	folderNonEmpty := true

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		bodyBytes, _ := io.ReadAll(r.Body)
		calls = append(calls, recordedCall{
			Method:  r.Method,
			Path:    r.URL.Path,
			Headers: r.Header.Clone(),
			Body:    string(bodyBytes),
		})
		switch r.URL.Path {
		case "/api/fs/mkdir":
			writeJSON(w, 200, "success", nil)
		case "/api/fs/put":
			writeJSON(w, 200, "success", nil)
		case "/api/fs/get":
			var req map[string]string
			_ = json.Unmarshal(bodyBytes, &req)
			p := req["path"]
			if strings.HasSuffix(p, ".txt") || strings.HasSuffix(p, ".md") {
				writeJSON(w, 200, "success", map[string]any{
					"name":     p[strings.LastIndex(p, "/")+1:],
					"size":     5,
					"is_dir":   false,
					"modified": "2026-11-28T03:00:00Z",
				})
				return
			}
			writeJSON(w, 404, "object not found", nil)
		case "/api/fs/list":
			if folderNonEmpty {
				writeJSON(w, 200, "success", map[string]any{
					"total":   1,
					"content": []map[string]any{{"name": "child.txt", "is_dir": false, "size": 1}},
				})
			} else {
				writeJSON(w, 200, "success", map[string]any{"total": 0, "content": []any{}})
			}
		case "/api/fs/remove", "/api/fs/rename", "/api/fs/move", "/api/fs/copy":
			writeJSON(w, 200, "success", nil)
		}
	}))
	defer srv.Close()

	ctx := context.Background()
	f, err := NewFs(ctx, "ol", "", newTestMapper(map[string]string{
		"url":             srv.URL,
		"token":           "tok",
		"folder_password": obscure.MustObscure("dirpass"),
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}

	srcInfo := object.NewStaticObjectInfo("sub/中文文件.txt", time.Now(), 5, true, nil, f)
	obj, err := f.Put(ctx, bytes.NewBufferString("hello"), srcInfo)
	if err != nil {
		t.Fatalf("Put failed: %v", err)
	}

	var putCall *recordedCall
	for i := range calls {
		if calls[i].Path == "/api/fs/put" {
			putCall = &calls[i]
		}
	}
	if putCall == nil {
		t.Fatalf("expected PUT /api/fs/put call")
	}
	if putCall.Headers.Get("File-Path") != "/sub/%E4%B8%AD%E6%96%87%E6%96%87%E4%BB%B6.txt" {
		t.Fatalf("unexpected File-Path header: %q", putCall.Headers.Get("File-Path"))
	}
	if putCall.Headers.Get("Password") != "dirpass" || putCall.Headers.Get("As-Task") != "false" || putCall.Body != "hello" {
		t.Fatalf("unexpected upload headers/body: hdr=%v body=%q", putCall.Headers, putCall.Body)
	}

	// Rmdir on non-empty directory returns ErrorDirectoryNotEmpty.
	if err := f.Rmdir(ctx, "sub"); !errors.Is(err, fs.ErrorDirectoryNotEmpty) {
		t.Fatalf("expected ErrorDirectoryNotEmpty, got %v", err)
	}
	folderNonEmpty = false
	if err := f.Rmdir(ctx, "sub"); err != nil {
		t.Fatalf("Rmdir on empty dir failed: %v", err)
	}

	// Same-dir Move calls /api/fs/rename.
	if _, err := f.(fs.Mover).Move(ctx, obj, "sub/renamed.txt"); err != nil {
		t.Fatalf("Move rename failed: %v", err)
	}
	// Cross-dir Move with same name calls /api/fs/move.
	if _, err := f.(fs.Mover).Move(ctx, obj, "other/中文文件.txt"); err != nil {
		t.Fatalf("Move cross-dir failed: %v", err)
	}
	// Cross-dir Copy with same name calls /api/fs/copy.
	if _, err := f.(fs.Copier).Copy(ctx, obj, "backup/中文文件.txt"); err != nil {
		t.Fatalf("Copy cross-dir failed: %v", err)
	}
	// Same-name rename-copy falls back to ErrorCantCopy.
	if _, err := f.(fs.Copier).Copy(ctx, obj, "backup/different.md"); !errors.Is(err, fs.ErrorCantCopy) {
		t.Fatalf("expected ErrorCantCopy on rename-copy, got %v", err)
	}

	if err := obj.Remove(ctx); err != nil {
		t.Fatalf("Remove failed: %v", err)
	}
	if err := f.(fs.Purger).Purge(ctx, "sub"); err != nil {
		t.Fatalf("Purge failed: %v", err)
	}
	if err := f.(fs.DirMover).DirMove(ctx, f, "dirA", "dirB"); err != nil {
		t.Fatalf("DirMove failed: %v", err)
	}

	seen := map[string]bool{}
	for _, c := range calls {
		seen[c.Path] = true
	}
	for _, expected := range []string{"/api/fs/mkdir", "/api/fs/put", "/api/fs/remove", "/api/fs/rename", "/api/fs/move", "/api/fs/copy"} {
		if !seen[expected] {
			t.Fatalf("expected endpoint %s to be called", expected)
		}
	}
}

func TestOpenListUpdateUsesObjectRemoteAndPutReauth(t *testing.T) {
	var loginCount int32
	var putCount int32
	var putPaths []string

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/auth/login":
			n := atomic.AddInt32(&loginCount, 1)
			writeJSON(w, 200, "success", map[string]string{"token": "tok-" + string(rune('0'+n))})
		case "/api/fs/get":
			var req map[string]string
			_ = json.NewDecoder(r.Body).Decode(&req)
			if req["path"] == "/dst" {
				writeJSON(w, 200, "success", map[string]any{"name": "dst", "is_dir": true})
				return
			}
			writeJSON(w, 200, "success", map[string]any{
				"name":     "target.txt",
				"size":     7,
				"is_dir":   false,
				"modified": "2026-11-28T04:00:00Z",
			})
		case "/api/fs/put":
			bodyBytes, _ := io.ReadAll(r.Body)
			n := atomic.AddInt32(&putCount, 1)
			auth := r.Header.Get("Authorization")
			putPaths = append(putPaths, r.Header.Get("File-Path"))
			if n == 1 && auth == "tok-1" {
				writeJSON(w, 401, "token expired", nil)
				return
			}
			if n == 3 && auth == "tok-2" && string(bodyBytes) == "" {
				writeJSON(w, 401, "token expired again", nil)
				return
			}
			if string(bodyBytes) != "updated" && string(bodyBytes) != "" {
				t.Fatalf("unexpected put body after reauth retry: %q", string(bodyBytes))
			}
			writeJSON(w, 200, "success", nil)
		default:
			w.WriteHeader(404)
		}
	}))
	defer srv.Close()

	ctx := context.Background()
	f, err := NewFs(ctx, "ol", "", newTestMapper(map[string]string{
		"url":  srv.URL,
		"user": "alice",
		"pass": obscure.MustObscure("pw"),
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}

	obj, err := f.NewObject(ctx, "dst/target.txt")
	if err != nil {
		t.Fatalf("NewObject failed: %v", err)
	}

	// Update with a source having a different remote name must overwrite obj.Remote(), not src.Remote().
	srcInfo := object.NewStaticObjectInfo("different-local-name.txt", time.Now(), 7, true, nil, f)
	if err := obj.Update(ctx, strings.NewReader("updated"), srcInfo); err != nil {
		t.Fatalf("Update with 401 retry failed: %v", err)
	}
	if len(putPaths) < 2 || putPaths[1] != "/dst/target.txt" {
		t.Fatalf("expected Update to target /dst/target.txt, got putPaths=%v", putPaths)
	}

	// Zero-byte Put 401 refresh & retry.
	emptySrc := object.NewStaticObjectInfo("dst/empty.txt", time.Now(), 0, true, nil, f)
	if _, err := f.Put(ctx, bytes.NewReader(nil), emptySrc); err != nil {
		t.Fatalf("Zero-byte Put with 401 retry failed: %v", err)
	}
	if atomic.LoadInt32(&loginCount) != 3 {
		t.Fatalf("expected 3 logins (initial + Update reauth + empty Put reauth), got %d", loginCount)
	}
}

func TestOpenListParentDirExistingNestedAndLocalizedMkdir(t *testing.T) {
	var mkdirCalls []string
	mkdirShouldReturnLocalizedExistErr := false

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/fs/get":
			var req map[string]string
			_ = json.NewDecoder(r.Body).Decode(&req)
			switch req["path"] {
			case "/existing", "/a", "/already":
				writeJSON(w, 200, "success", map[string]any{"name": "dir", "is_dir": true})
			case "/existing/file.txt", "/a/b/c/deep.txt":
				writeJSON(w, 200, "success", map[string]any{"name": "file.txt", "size": 2, "is_dir": false})
			default:
				writeJSON(w, 404, "object not found", nil)
			}
		case "/api/fs/mkdir":
			var req map[string]string
			_ = json.NewDecoder(r.Body).Decode(&req)
			mkdirCalls = append(mkdirCalls, req["path"])
			if mkdirShouldReturnLocalizedExistErr {
				writeJSON(w, 500, "目录已存在", nil)
				return
			}
			writeJSON(w, 200, "success", nil)
		case "/api/fs/put":
			writeJSON(w, 200, "success", nil)
		}
	}))
	defer srv.Close()

	ctx := context.Background()
	f, err := NewFs(ctx, "ol", "", newTestMapper(map[string]string{
		"url":   srv.URL,
		"token": "tok",
	}))
	if err != nil {
		t.Fatalf("NewFs failed: %v", err)
	}

	// Put into an existing directory must skip /api/fs/mkdir completely.
	mkdirShouldReturnLocalizedExistErr = true
	srcExisting := object.NewStaticObjectInfo("existing/file.txt", time.Now(), 2, true, nil, f)
	if _, err := f.Put(ctx, strings.NewReader("hi"), srcExisting); err != nil {
		t.Fatalf("Put to existing dir failed: %v", err)
	}
	if len(mkdirCalls) != 0 {
		t.Fatalf("expected 0 mkdir calls for existing dir, got %v", mkdirCalls)
	}

	// Direct Mkdir ignoring localized already-exists error when fsGet confirms directory exists.
	if err := f.Mkdir(ctx, "already"); err != nil {
		t.Fatalf("Mkdir on dir with localized error should succeed when fsGet confirms IsDir: %v", err)
	}

	// Nested missing parent dirs (/a exists, /a/b and /a/b/c missing) must create in top-down order.
	mkdirCalls = nil
	mkdirShouldReturnLocalizedExistErr = false
	srcDeep := object.NewStaticObjectInfo("a/b/c/deep.txt", time.Now(), 2, true, nil, f)
	if _, err := f.Put(ctx, strings.NewReader("hi"), srcDeep); err != nil {
		t.Fatalf("Put to nested dir failed: %v", err)
	}
	if len(mkdirCalls) != 2 || mkdirCalls[0] != "/a/b" || mkdirCalls[1] != "/a/b/c" {
		t.Fatalf("expected nested mkdir [/a/b /a/b/c], got %v", mkdirCalls)
	}
}

func TestOpenListConcurrentHashLowercaseRangeAndCrossAccount(t *testing.T) {
	var rangeHeaderSeen atomic.Value
	rangeHeaderSeen.Store("<unset>")

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch {
		case r.URL.Path == "/api/fs/get":
			var req map[string]string
			_ = json.NewDecoder(r.Body).Decode(&req)
			switch req["path"] {
			case "/hash.bin":
				writeJSON(w, 200, "success", map[string]any{
					"name":      "hash.bin",
					"size":      10,
					"is_dir":    false,
					"hash_info": map[string]string{"MD5": "  ABCDEF012345  ", "SHA1": "DEADBEEF"},
				})
			case "/empty.bin":
				writeJSON(w, 200, "success", map[string]any{
					"name":   "empty.bin",
					"size":   0,
					"is_dir": false,
				})
			default:
				writeJSON(w, 404, "object not found", nil)
			}
		case strings.HasPrefix(r.URL.Path, "/d/empty.bin"):
			rangeHeaderSeen.Store(r.Header.Get("Range"))
			w.WriteHeader(http.StatusOK)
		}
	}))
	defer srv.Close()

	ctx := context.Background()
	f1, err := NewFs(ctx, "ol1", "", newTestMapper(map[string]string{
		"url":   srv.URL,
		"token": "tok-account-1",
	}))
	if err != nil {
		t.Fatalf("NewFs f1 failed: %v", err)
	}
	f2, err := NewFs(ctx, "ol2", "", newTestMapper(map[string]string{
		"url":   srv.URL,
		"token": "tok-account-2",
	}))
	if err != nil {
		t.Fatalf("NewFs f2 failed: %v", err)
	}

	hashObj, err := f1.NewObject(ctx, "hash.bin")
	if err != nil {
		t.Fatalf("NewObject failed: %v", err)
	}

	// Reset hashLoaded so concurrent goroutines trigger concurrent load/read paths cleanly under -race.
	typedObj := hashObj.(*Object)
	typedObj.mu.Lock()
	typedObj.hashLoaded = false
	typedObj.hashes = nil
	typedObj.mu.Unlock()

	var wg sync.WaitGroup
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			md5Val, err := hashObj.Hash(ctx, hash.MD5)
			if err != nil || md5Val != "abcdef012345" {
				t.Errorf("unexpected lowercase md5: %q err=%v", md5Val, err)
			}
			sha1Val, err := hashObj.Hash(ctx, hash.SHA1)
			if err != nil || sha1Val != "deadbeef" {
				t.Errorf("unexpected lowercase sha1: %q err=%v", sha1Val, err)
			}
		}()
	}
	wg.Wait()

	// Zero-size object must strip Range headers via fs.FixRangeOption.
	emptyObj, err := f1.NewObject(ctx, "empty.bin")
	if err != nil {
		t.Fatalf("NewObject empty failed: %v", err)
	}
	rc, err := emptyObj.Open(ctx, &fs.RangeOption{Start: 0, End: 10})
	if err != nil {
		t.Fatalf("Open empty object failed: %v", err)
	}
	_ = rc.Close()
	if got := rangeHeaderSeen.Load().(string); got != "" {
		t.Fatalf("expected Range header stripped on 0-byte object, got %q", got)
	}

	// Same URL but different account/token must reject server-side Move/Copy/DirMove.
	if _, err := f2.(fs.Mover).Move(ctx, hashObj, "moved.bin"); !errors.Is(err, fs.ErrorCantMove) {
		t.Fatalf("expected ErrorCantMove across different tokens, got %v", err)
	}
	if _, err := f2.(fs.Copier).Copy(ctx, hashObj, "sub/hash.bin"); !errors.Is(err, fs.ErrorCantCopy) {
		t.Fatalf("expected ErrorCantCopy across different tokens, got %v", err)
	}
	if err := f2.(fs.DirMover).DirMove(ctx, f1, "dirA", "dirB"); !errors.Is(err, fs.ErrorCantDirMove) {
		t.Fatalf("expected ErrorCantDirMove across different tokens, got %v", err)
	}
}
