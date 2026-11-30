// Package openlist provides an rclone backend for OpenList / AList REST API v3.
package openlist

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"path"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/rclone/rclone/fs"
	"github.com/rclone/rclone/fs/config/configmap"
	"github.com/rclone/rclone/fs/config/configstruct"
	"github.com/rclone/rclone/fs/config/obscure"
	"github.com/rclone/rclone/fs/fserrors"
	"github.com/rclone/rclone/fs/fshttp"
	"github.com/rclone/rclone/fs/hash"
	"github.com/rclone/rclone/lib/encoder"
	"github.com/rclone/rclone/lib/pacer"
)

const (
	defaultMinSleep     = fs.Duration(10 * time.Millisecond)
	defaultMaxSleep     = 2 * time.Second
	defaultDecay        = 2
	defaultListPageSize = 100
)

var errNotFound = errors.New("openlist: object or path not found")

func init() {
	fs.Register(&fs.RegInfo{
		Name:        "openlist",
		Description: "OpenList / AList",
		NewFs:       NewFs,
		Options: []fs.Option{{
			Name:     "url",
			Help:     "OpenList server URL.\n\nE.g. http://192.168.1.10:5244 or https://openlist.example.com.",
			Required: true,
		}, {
			Name:      "user",
			Help:      "Username (leave blank for guest access or when using token authentication).",
			Sensitive: true,
		}, {
			Name:       "pass",
			Help:       "Password.",
			IsPassword: true,
		}, {
			Name:      "token",
			Help:      "Static OpenList API/JWT token (optional; skips /api/auth/login when set).",
			Sensitive: true,
		}, {
			Name:      "otp_code",
			Help:      "Optional two-factor authentication (2FA) OTP code for login.",
			Sensitive: true,
			Advanced:  true,
		}, {
			Name:       "folder_password",
			Help:       "Optional password for protected OpenList directories.",
			IsPassword: true,
			Advanced:   true,
		}, {
			Name:     "use_proxy",
			Help:     "Force downloads through the OpenList /d/ proxy instead of following raw_url.",
			Default:  false,
			Advanced: true,
		}, {
			Name:     "as_task",
			Help:     "Set As-Task: true on uploads so OpenList transfers files asynchronously.",
			Default:  false,
			Advanced: true,
		}, {
			Name:     "refresh",
			Help:     "Force OpenList to bypass cache when listing directories.",
			Default:  false,
			Advanced: true,
		}, {
			Name:     "list_page_size",
			Help:     "Number of entries per page requested from /api/fs/list (0 fetches all in one page).",
			Default:  defaultListPageSize,
			Advanced: true,
		}, {
			Name:     "pacer_min_sleep",
			Help:     "Minimum time to sleep between API calls.",
			Default:  defaultMinSleep,
			Advanced: true,
		}, {
			Name:     "encoding",
			Help:     "Filename encoding for the backend.",
			Advanced: true,
			Default: (encoder.Display |
				encoder.EncodeBackSlash |
				encoder.EncodeInvalidUtf8),
		}},
	})
}

// Options defines the configuration for this backend.
type Options struct {
	URL            string               `config:"url"`
	User           string               `config:"user"`
	Pass           string               `config:"pass"`
	Token          string               `config:"token"`
	OTPCode        string               `config:"otp_code"`
	FolderPassword string               `config:"folder_password"`
	UseProxy       bool                 `config:"use_proxy"`
	AsTask         bool                 `config:"as_task"`
	Refresh        bool                 `config:"refresh"`
	ListPageSize   int                  `config:"list_page_size"`
	PacerMinSleep  fs.Duration          `config:"pacer_min_sleep"`
	Enc            encoder.MultiEncoder `config:"encoding"`
}

type apiError struct {
	Code    int
	Message string
}

func (e *apiError) Error() string {
	return fmt.Sprintf("openlist API error (code %d): %s", e.Code, e.Message)
}

type apiResponse[T any] struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
	Data    T      `json:"data"`
}

type flexHeaders map[string][]string

func (h *flexHeaders) UnmarshalJSON(data []byte) error {
	trimmed := bytes.TrimSpace(data)
	if len(trimmed) == 0 || bytes.Equal(trimmed, []byte("null")) || bytes.Equal(trimmed, []byte(`""`)) {
		*h = nil
		return nil
	}
	var raw map[string]any
	if err := json.Unmarshal(trimmed, &raw); err != nil {
		return fmt.Errorf("invalid header JSON format: %s", string(trimmed))
	}
	res := make(map[string][]string, len(raw))
	for k, v := range raw {
		switch val := v.(type) {
		case string:
			if val != "" {
				res[k] = []string{val}
			}
		case []any:
			var list []string
			for _, elem := range val {
				if s, ok := elem.(string); ok {
					list = append(list, s)
				}
			}
			if len(list) > 0 {
				res[k] = list
			}
		}
	}
	*h = res
	return nil
}

type flexHashInfo map[string]string

func (h *flexHashInfo) UnmarshalJSON(data []byte) error {
	trimmed := bytes.TrimSpace(data)
	if len(trimmed) == 0 || bytes.Equal(trimmed, []byte("null")) || bytes.Equal(trimmed, []byte(`""`)) {
		*h = nil
		return nil
	}
	var raw map[string]any
	if err := json.Unmarshal(trimmed, &raw); err != nil {
		return nil
	}
	res := make(map[string]string, len(raw))
	for k, v := range raw {
		if s, ok := v.(string); ok {
			if s = strings.ToLower(strings.TrimSpace(s)); s != "" {
				res[strings.ToLower(k)] = s
			}
		}
	}
	*h = res
	return nil
}

type fsItem struct {
	Name     string       `json:"name"`
	Size     int64        `json:"size"`
	IsDir    bool         `json:"is_dir"`
	Modified string       `json:"modified"`
	Created  string       `json:"created"`
	Sign     string       `json:"sign"`
	RawURL   string       `json:"raw_url"`
	Header   flexHeaders  `json:"header"`
	HashInfo flexHashInfo `json:"hash_info"`
}

type fsListData struct {
	Content []fsItem `json:"content"`
	Total   int64    `json:"total"`
	Write   bool     `json:"write"`
}

type loginRespData struct {
	Token string `json:"token"`
}

// Fs represents a remote OpenList filesystem.
type Fs struct {
	name           string
	root           string
	opt            Options
	features       *fs.Features
	baseURL        *url.URL
	baseURLStr     string
	httpClient     *http.Client
	downloadClient *http.Client
	pacer          *fs.Pacer
	plainPass      string
	folderPass     string
	tokenMu        sync.Mutex
	token          string
}

// Object represents a file stored in OpenList.
type Object struct {
	fs         *Fs
	remote     string
	mu         sync.Mutex
	size       int64
	modTime    time.Time
	hashes     map[string]string
	hashLoaded bool
}

func normalizeBaseURL(raw string) (*url.URL, string, error) {
	cleaned := strings.TrimSpace(raw)
	if cleaned == "" {
		return nil, "", errors.New("url cannot be empty")
	}
	if !strings.Contains(cleaned, "://") {
		cleaned = "http://" + cleaned
	}
	cleaned = strings.TrimRight(cleaned, "/")
	u, err := url.Parse(cleaned)
	if err != nil {
		return nil, "", fmt.Errorf("invalid url %q: %w", raw, err)
	}
	if u.Host == "" {
		return nil, "", fmt.Errorf("url missing host: %q", raw)
	}
	return u, cleaned, nil
}

func revealOptional(val string) (string, error) {
	if val == "" {
		return "", nil
	}
	revealed, err := obscure.Reveal(val)
	if err != nil {
		return "", err
	}
	return revealed, nil
}

// NewFs constructs an Fs for the given OpenList remote and root path.
func NewFs(ctx context.Context, name, root string, m configmap.Mapper) (fs.Fs, error) {
	opt := new(Options)
	if err := configstruct.Set(m, opt); err != nil {
		return nil, err
	}
	baseURL, baseURLStr, err := normalizeBaseURL(opt.URL)
	if err != nil {
		return nil, err
	}
	plainPass, err := revealOptional(opt.Pass)
	if err != nil {
		return nil, fmt.Errorf("failed to reveal password: %w", err)
	}
	folderPass, err := revealOptional(opt.FolderPassword)
	if err != nil {
		return nil, fmt.Errorf("failed to reveal folder password: %w", err)
	}
	minSleep := pacer.MinSleep(opt.PacerMinSleep)
	if minSleep <= 0 {
		minSleep = pacer.MinSleep(defaultMinSleep)
	}

	f := &Fs{
		name:           name,
		root:           strings.Trim(root, "/"),
		opt:            *opt,
		baseURL:        baseURL,
		baseURLStr:     baseURLStr,
		httpClient:     fshttp.NewClient(ctx),
		downloadClient: fshttp.NewClient(ctx),
		pacer:          fs.NewPacer(ctx, pacer.NewDefault(minSleep, pacer.MaxSleep(defaultMaxSleep), pacer.DecayConstant(defaultDecay))),
		plainPass:      plainPass,
		folderPass:     folderPass,
	}
	f.features = (&fs.Features{
		CanHaveEmptyDirectories: true,
		CaseInsensitive:         false,
	}).Fill(ctx, f)

	if f.opt.User != "" && f.opt.Token == "" {
		if _, err := f.ensureToken(ctx); err != nil {
			return nil, fmt.Errorf("openlist login failed: %w", err)
		}
	}

	if f.root != "" {
		item, err := f.fsGet(ctx, "")
		if err == nil && !item.IsDir {
			parent := path.Dir(f.root)
			if parent == "." || parent == "/" {
				parent = ""
			}
			f.root = parent
			return f, fs.ErrorIsFile
		}
	}

	return f, nil
}

func (f *Fs) Name() string { return f.name }

func (f *Fs) Root() string { return f.root }

func (f *Fs) String() string { return fmt.Sprintf("openlist root '%s'", f.root) }

func (f *Fs) Precision() time.Duration { return fs.ModTimeNotSupported }

func (f *Fs) Hashes() hash.Set { return hash.Set(hash.MD5 | hash.SHA1 | hash.SHA256) }

func (f *Fs) Features() *fs.Features { return f.features }

func (f *Fs) remoteToAPIPath(remote string) string {
	joined := path.Join(f.root, strings.Trim(remote, "/"))
	if joined == "" || joined == "." || joined == "/" {
		return "/"
	}
	encoded := f.opt.Enc.FromStandardPath(joined)
	encoded = strings.Trim(encoded, "/")
	if encoded == "" {
		return "/"
	}
	return "/" + encoded
}

func encodePathSegments(apiPath string) string {
	trimmed := strings.Trim(apiPath, "/")
	if trimmed == "" {
		return "/"
	}
	parts := strings.Split(trimmed, "/")
	for i, part := range parts {
		parts[i] = url.PathEscape(part)
	}
	return "/" + strings.Join(parts, "/")
}

func splitAPIPath(fullPath string) (string, string) {
	cleaned := "/" + strings.Trim(fullPath, "/")
	if cleaned == "/" {
		return "/", ""
	}
	dir := path.Dir(cleaned)
	if dir == "." || dir == "" {
		dir = "/"
	}
	return dir, path.Base(cleaned)
}

func parseModTime(raw string) time.Time {
	if raw == "" {
		return time.Time{}
	}
	if t, err := time.Parse(time.RFC3339Nano, raw); err == nil {
		return t
	}
	if t, err := time.Parse(time.RFC3339, raw); err == nil {
		return t
	}
	return time.Time{}
}

func isNotFound(code int, message string) bool {
	if code == http.StatusNotFound {
		return true
	}
	lower := strings.ToLower(message)
	return strings.Contains(lower, "object not found") ||
		strings.Contains(lower, "storage not found") ||
		strings.Contains(lower, "file not found") ||
		strings.Contains(lower, "path not found") ||
		strings.Contains(lower, "no such file") ||
		strings.Contains(lower, "does not exist")
}

func (f *Fs) ensureToken(ctx context.Context) (string, error) {
	if f.opt.Token != "" {
		return f.opt.Token, nil
	}
	if f.opt.User == "" {
		return "", nil
	}
	f.tokenMu.Lock()
	defer f.tokenMu.Unlock()
	if f.token != "" {
		return f.token, nil
	}
	return f.loginLocked(ctx)
}

func (f *Fs) invalidateToken(failedToken string) {
	f.tokenMu.Lock()
	defer f.tokenMu.Unlock()
	if f.token == failedToken {
		f.token = ""
	}
}

func (f *Fs) refreshToken(ctx context.Context, failedToken string) (string, error) {
	if f.opt.Token != "" || f.opt.User == "" {
		return "", errors.New("cannot refresh token without username/password credentials")
	}
	f.tokenMu.Lock()
	defer f.tokenMu.Unlock()
	if f.token != "" && f.token != failedToken {
		return f.token, nil
	}
	return f.loginLocked(ctx)
}

func (f *Fs) loginLocked(ctx context.Context) (string, error) {
	payload := map[string]string{
		"username": f.opt.User,
		"password": f.plainPass,
	}
	if f.opt.OTPCode != "" {
		payload["otp_code"] = f.opt.OTPCode
	}
	bodyBytes, err := json.Marshal(payload)
	if err != nil {
		return "", err
	}

	var loginData loginRespData
	err = f.pacer.Call(func() (bool, error) {
		req, err := http.NewRequestWithContext(ctx, http.MethodPost, f.baseURLStr+"/api/auth/login", bytes.NewReader(bodyBytes))
		if err != nil {
			return false, err
		}
		req.Header.Set("Content-Type", "application/json")

		resp, err := f.httpClient.Do(req)
		if err != nil {
			return fserrors.ShouldRetry(err), err
		}
		defer resp.Body.Close()

		respBytes, err := io.ReadAll(resp.Body)
		if err != nil {
			return fserrors.ShouldRetry(err), err
		}
		var env apiResponse[loginRespData]
		if err := json.Unmarshal(respBytes, &env); err != nil {
			return resp.StatusCode >= 500, fmt.Errorf("failed to parse login response (HTTP %d): %w", resp.StatusCode, err)
		}
		if env.Code != http.StatusOK {
			apiErr := &apiError{Code: env.Code, Message: env.Message}
			return env.Code == http.StatusTooManyRequests || env.Code >= 500, apiErr
		}
		if env.Data.Token == "" {
			return false, errors.New("openlist login succeeded without token")
		}
		loginData = env.Data
		return false, nil
	})
	if err != nil {
		return "", err
	}
	f.token = loginData.Token
	return f.token, nil
}

func (f *Fs) callJSON(ctx context.Context, endpoint string, reqBody any, outData any) error {
	bodyBytes, err := json.Marshal(reqBody)
	if err != nil {
		return err
	}
	token, err := f.ensureToken(ctx)
	if err != nil {
		return err
	}

	reauthAttempted := false
	for {
		var needReauth bool
		var env apiResponse[json.RawMessage]

		err = f.pacer.Call(func() (bool, error) {
			req, err := http.NewRequestWithContext(ctx, http.MethodPost, f.baseURLStr+endpoint, bytes.NewReader(bodyBytes))
			if err != nil {
				return false, err
			}
			req.Header.Set("Content-Type", "application/json")
			if token != "" {
				req.Header.Set("Authorization", token)
			}

			resp, err := f.httpClient.Do(req)
			if err != nil {
				return fserrors.ShouldRetry(err), err
			}
			defer resp.Body.Close()

			respBytes, err := io.ReadAll(resp.Body)
			if err != nil {
				return fserrors.ShouldRetry(err), err
			}

			if err := json.Unmarshal(respBytes, &env); err != nil {
				if resp.StatusCode == http.StatusUnauthorized {
					env.Code = http.StatusUnauthorized
					env.Message = http.StatusText(http.StatusUnauthorized)
				} else {
					retry := resp.StatusCode == http.StatusTooManyRequests || resp.StatusCode >= 500
					return retry, fmt.Errorf("invalid JSON from %s (HTTP %d): %w", endpoint, resp.StatusCode, err)
				}
			}

			if resp.StatusCode == http.StatusUnauthorized || env.Code == http.StatusUnauthorized {
				if !reauthAttempted && f.opt.Token == "" && f.opt.User != "" {
					needReauth = true
					return false, nil
				}
				return false, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
			}
			if env.Code == http.StatusForbidden {
				return false, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
			}
			if env.Code != http.StatusOK {
				if isNotFound(env.Code, env.Message) {
					return false, errNotFound
				}
				apiErr := &apiError{Code: env.Code, Message: env.Message}
				if env.Code == http.StatusTooManyRequests || env.Code >= 500 {
					return true, apiErr
				}
				return false, apiErr
			}
			return false, nil
		})
		if err != nil {
			return err
		}
		if needReauth {
			reauthAttempted = true
			token, err = f.refreshToken(ctx, token)
			if err != nil {
				return err
			}
			continue
		}
		if outData != nil && len(env.Data) > 0 && !bytes.Equal(bytes.TrimSpace(env.Data), []byte("null")) {
			if err := json.Unmarshal(env.Data, outData); err != nil {
				return fmt.Errorf("failed to decode data from %s: %w", endpoint, err)
			}
		}
		return nil
	}
}

func (f *Fs) fsGet(ctx context.Context, remote string) (*fsItem, error) {
	req := map[string]any{
		"path":     f.remoteToAPIPath(remote),
		"password": f.folderPass,
	}
	var item fsItem
	if err := f.callJSON(ctx, "/api/fs/get", req, &item); err != nil {
		return nil, err
	}
	return &item, nil
}

func (f *Fs) itemToObject(remote string, item *fsItem) *Object {
	hashes := map[string]string(item.HashInfo)
	return &Object{
		fs:         f,
		remote:     remote,
		size:       item.Size,
		modTime:    parseModTime(item.Modified),
		hashes:     hashes,
		hashLoaded: item.HashInfo != nil,
	}
}

func (f *Fs) List(ctx context.Context, dir string) (fs.DirEntries, error) {
	fullPath := f.remoteToAPIPath(dir)
	perPage := f.opt.ListPageSize
	if perPage < 0 {
		perPage = 0
	}

	var entries fs.DirEntries
	page := 1
	for {
		req := map[string]any{
			"path":     fullPath,
			"password": f.folderPass,
			"page":     page,
			"per_page": perPage,
			"refresh":  f.opt.Refresh,
		}
		var listData fsListData
		if err := f.callJSON(ctx, "/api/fs/list", req, &listData); err != nil {
			if errors.Is(err, errNotFound) {
				return nil, fs.ErrorDirNotFound
			}
			return nil, err
		}
		if len(listData.Content) == 0 {
			break
		}
		for i := range listData.Content {
			item := &listData.Content[i]
			itemRemote := path.Join(dir, f.opt.Enc.ToStandardName(item.Name))
			if item.IsDir {
				entries = append(entries, fs.NewDir(itemRemote, parseModTime(item.Modified)))
			} else {
				entries = append(entries, f.itemToObject(itemRemote, item))
			}
		}
		if perPage == 0 || (listData.Total > 0 && int64(len(entries)) >= listData.Total) || len(listData.Content) < perPage {
			break
		}
		page++
	}
	return entries, nil
}

func (f *Fs) NewObject(ctx context.Context, remote string) (fs.Object, error) {
	item, err := f.fsGet(ctx, remote)
	if err != nil {
		if errors.Is(err, errNotFound) {
			return nil, fs.ErrorObjectNotFound
		}
		return nil, err
	}
	if item.IsDir {
		return nil, fs.ErrorIsDir
	}
	return f.itemToObject(remote, item), nil
}

func (f *Fs) Put(ctx context.Context, in io.Reader, src fs.ObjectInfo, options ...fs.OpenOption) (fs.Object, error) {
	return f.putToRemote(ctx, in, src.Remote(), src, options...)
}

func (f *Fs) putToRemote(ctx context.Context, in io.Reader, remote string, src fs.ObjectInfo, options ...fs.OpenOption) (fs.Object, error) {
	if err := f.ensureRemoteParent(ctx, remote); err != nil {
		return nil, fmt.Errorf("failed to create parent directory: %w", err)
	}

	token, err := f.ensureToken(ctx)
	if err != nil {
		return nil, err
	}

	size := src.Size()
	var rs io.ReadSeeker
	var startPos int64
	canReplay := false
	if size == 0 {
		if in != nil {
			_, _ = io.Copy(io.Discard, in)
		}
		canReplay = true
	} else if in == nil {
		size = 0
		canReplay = true
	} else if seeker, ok := in.(io.ReadSeeker); ok {
		if pos, seekErr := seeker.Seek(0, io.SeekCurrent); seekErr == nil {
			rs = seeker
			startPos = pos
			canReplay = true
		}
	}

	fullPath := f.remoteToAPIPath(remote)
	encodedFilePath := encodePathSegments(fullPath)
	reauthAttempted := false

	for {
		var body io.Reader = in
		if size == 0 || in == nil {
			body = http.NoBody
		} else if canReplay {
			body = io.NopCloser(in)
		}

		req, err := http.NewRequestWithContext(ctx, http.MethodPut, f.baseURLStr+"/api/fs/put", body)
		if err != nil {
			return nil, err
		}
		if size >= 0 {
			req.ContentLength = size
		}
		if size == 0 {
			req.GetBody = func() (io.ReadCloser, error) { return http.NoBody, nil }
		}
		if token != "" {
			req.Header.Set("Authorization", token)
		}
		req.Header.Set("File-Path", encodedFilePath)
		req.Header.Set("As-Task", strconv.FormatBool(f.opt.AsTask))
		req.Header.Set("Content-Type", "application/octet-stream")
		if f.folderPass != "" {
			req.Header.Set("Password", f.folderPass)
		}

		resp, err := f.httpClient.Do(req)
		if err != nil {
			return nil, err
		}

		respBytes, err := io.ReadAll(resp.Body)
		resp.Body.Close()
		if err != nil {
			return nil, err
		}

		var env apiResponse[json.RawMessage]
		if err := json.Unmarshal(respBytes, &env); err != nil {
			if resp.StatusCode == http.StatusUnauthorized {
				env.Code = http.StatusUnauthorized
				env.Message = http.StatusText(http.StatusUnauthorized)
			} else if resp.StatusCode < 200 || resp.StatusCode >= 300 {
				return nil, fmt.Errorf("upload failed with HTTP %d: %s", resp.StatusCode, strings.TrimSpace(string(respBytes)))
			} else {
				return nil, fmt.Errorf("failed to parse upload response: %w", err)
			}
		}

		if resp.StatusCode == http.StatusUnauthorized || env.Code == http.StatusUnauthorized {
			if !reauthAttempted && f.opt.Token == "" && f.opt.User != "" {
				reauthAttempted = true
				newToken, refreshErr := f.refreshToken(ctx, token)
				if refreshErr != nil {
					f.invalidateToken(token)
					return nil, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
				}
				if canReplay {
					if size > 0 {
						if _, seekErr := rs.Seek(startPos, io.SeekStart); seekErr != nil {
							return nil, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
						}
					}
					token = newToken
					continue
				}
				return nil, fserrors.RetryError(fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message))
			}
			return nil, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
		}

		if env.Code == http.StatusForbidden {
			return nil, fmt.Errorf("%w: %s", fs.ErrorPermissionDenied, env.Message)
		}
		if env.Code != http.StatusOK {
			return nil, &apiError{Code: env.Code, Message: env.Message}
		}
		break
	}

	obj, err := f.NewObject(ctx, remote)
	if err == nil {
		return obj, nil
	}
	if errors.Is(err, fs.ErrorObjectNotFound) {
		return &Object{
			fs:      f,
			remote:  remote,
			size:    src.Size(),
			modTime: src.ModTime(ctx),
		}, nil
	}
	return nil, err
}

func (f *Fs) PutStream(ctx context.Context, in io.Reader, src fs.ObjectInfo, options ...fs.OpenOption) (fs.Object, error) {
	return f.Put(ctx, in, src, options...)
}

func (f *Fs) Mkdir(ctx context.Context, dir string) error {
	fullPath := f.remoteToAPIPath(dir)
	if fullPath == "/" {
		return nil
	}
	err := f.callJSON(ctx, "/api/fs/mkdir", map[string]string{
		"path": fullPath,
	}, nil)
	if err != nil {
		lower := strings.ToLower(err.Error())
		if strings.Contains(lower, "exist") {
			return nil
		}
		if item, getErr := f.fsGet(ctx, dir); getErr == nil && item.IsDir {
			return nil
		}
		return err
	}
	return nil
}

func (f *Fs) removePath(ctx context.Context, fullPath string) error {
	if fullPath == "/" {
		return errors.New("cannot remove root directory")
	}
	parentDir, baseName := splitAPIPath(fullPath)
	return f.callJSON(ctx, "/api/fs/remove", map[string]any{
		"dir":   parentDir,
		"names": []string{baseName},
	}, nil)
}

func (f *Fs) Rmdir(ctx context.Context, dir string) error {
	entries, err := f.List(ctx, dir)
	if err != nil {
		return err
	}
	if len(entries) > 0 {
		return fs.ErrorDirectoryNotEmpty
	}
	fullPath := f.remoteToAPIPath(dir)
	if fullPath == "/" {
		return errors.New("cannot remove root directory")
	}
	err = f.removePath(ctx, fullPath)
	if errors.Is(err, errNotFound) {
		return fs.ErrorDirNotFound
	}
	return err
}

func (f *Fs) Purge(ctx context.Context, dir string) error {
	fullPath := f.remoteToAPIPath(dir)
	if fullPath == "/" {
		return errors.New("cannot purge root directory")
	}
	err := f.removePath(ctx, fullPath)
	if errors.Is(err, errNotFound) {
		return fs.ErrorDirNotFound
	}
	return err
}

func (f *Fs) moveAPIPath(ctx context.Context, srcFull, dstFull string) error {
	srcParent, srcName := splitAPIPath(srcFull)
	dstParent, dstName := splitAPIPath(dstFull)

	if srcParent == dstParent {
		if srcName == dstName {
			return nil
		}
		return f.callJSON(ctx, "/api/fs/rename", map[string]string{
			"path": srcFull,
			"name": dstName,
		}, nil)
	}

	if err := f.callJSON(ctx, "/api/fs/move", map[string]any{
		"src_dir": srcParent,
		"dst_dir": dstParent,
		"names":   []string{srcName},
	}, nil); err != nil {
		return err
	}

	if srcName != dstName {
		movedFull := path.Join(dstParent, srcName)
		if !strings.HasPrefix(movedFull, "/") {
			movedFull = "/" + movedFull
		}
		return f.callJSON(ctx, "/api/fs/rename", map[string]string{
			"path": movedFull,
			"name": dstName,
		}, nil)
	}
	return nil
}

func (f *Fs) sameServerAccount(other *Fs) bool {
	return other != nil &&
		other.baseURLStr == f.baseURLStr &&
		other.opt.User == f.opt.User &&
		other.opt.Token == f.opt.Token &&
		other.folderPass == f.folderPass
}

func (f *Fs) ensureDirExists(ctx context.Context, dir string) error {
	clean := strings.Trim(dir, "/")
	if clean == "" || clean == "." {
		return nil
	}
	item, err := f.fsGet(ctx, clean)
	if err == nil {
		if item.IsDir {
			return nil
		}
		return fs.ErrorIsFile
	}
	if !errors.Is(err, errNotFound) {
		return err
	}
	if parent := path.Dir(clean); parent != "." && parent != "" && parent != "/" {
		if err := f.ensureDirExists(ctx, parent); err != nil {
			return err
		}
	}
	return f.Mkdir(ctx, clean)
}

func (f *Fs) ensureRemoteParent(ctx context.Context, dstRemote string) error {
	if parent := path.Dir(dstRemote); parent != "." && parent != "" && parent != "/" {
		return f.ensureDirExists(ctx, parent)
	}
	return nil
}

func (f *Fs) Move(ctx context.Context, src fs.Object, remote string) (fs.Object, error) {
	srcObj, ok := src.(*Object)
	if !ok || !f.sameServerAccount(srcObj.fs) {
		return nil, fs.ErrorCantMove
	}
	if err := f.ensureRemoteParent(ctx, remote); err != nil {
		return nil, err
	}
	srcFull := srcObj.fs.remoteToAPIPath(srcObj.remote)
	dstFull := f.remoteToAPIPath(remote)
	if err := f.moveAPIPath(ctx, srcFull, dstFull); err != nil {
		if errors.Is(err, errNotFound) {
			return nil, fs.ErrorObjectNotFound
		}
		return nil, err
	}
	return f.NewObject(ctx, remote)
}

func (f *Fs) Copy(ctx context.Context, src fs.Object, remote string) (fs.Object, error) {
	srcObj, ok := src.(*Object)
	if !ok || !f.sameServerAccount(srcObj.fs) {
		return nil, fs.ErrorCantCopy
	}
	srcFull := srcObj.fs.remoteToAPIPath(srcObj.remote)
	dstFull := f.remoteToAPIPath(remote)
	srcParent, srcName := splitAPIPath(srcFull)
	dstParent, dstName := splitAPIPath(dstFull)
	if srcName != dstName || srcParent == dstParent {
		return nil, fs.ErrorCantCopy
	}
	if err := f.ensureRemoteParent(ctx, remote); err != nil {
		return nil, err
	}
	if err := f.callJSON(ctx, "/api/fs/copy", map[string]any{
		"src_dir": srcParent,
		"dst_dir": dstParent,
		"names":   []string{srcName},
	}, nil); err != nil {
		if errors.Is(err, errNotFound) {
			return nil, fs.ErrorObjectNotFound
		}
		return nil, err
	}
	return f.NewObject(ctx, remote)
}

func (f *Fs) DirMove(ctx context.Context, src fs.Fs, srcRemote, dstRemote string) error {
	srcFs, ok := src.(*Fs)
	if !ok || !f.sameServerAccount(srcFs) {
		return fs.ErrorCantDirMove
	}
	if _, err := f.fsGet(ctx, dstRemote); err == nil {
		return fs.ErrorDirExists
	} else if !errors.Is(err, errNotFound) {
		return err
	}

	if err := f.ensureRemoteParent(ctx, dstRemote); err != nil {
		return err
	}
	srcFull := srcFs.remoteToAPIPath(srcRemote)
	dstFull := f.remoteToAPIPath(dstRemote)
	if srcFull == "/" || dstFull == "/" {
		return fs.ErrorCantDirMove
	}
	if err := f.moveAPIPath(ctx, srcFull, dstFull); err != nil {
		if errors.Is(err, errNotFound) {
			return fs.ErrorDirNotFound
		}
		return err
	}
	return nil
}

func (f *Fs) buildProxyDownloadURL(remote, sign string) string {
	encodedPath := encodePathSegments(f.remoteToAPIPath(remote))
	u := f.baseURLStr + "/d" + encodedPath
	if sign != "" {
		u += "?sign=" + url.QueryEscape(sign)
	}
	return u
}

func (f *Fs) PublicLink(ctx context.Context, remote string, expire fs.Duration, unlink bool) (string, error) {
	item, err := f.fsGet(ctx, remote)
	if err != nil {
		if errors.Is(err, errNotFound) {
			return "", fs.ErrorObjectNotFound
		}
		return "", err
	}
	if item.Sign != "" {
		return f.buildProxyDownloadURL(remote, item.Sign), nil
	}
	if item.RawURL != "" {
		if parsed, err := f.baseURL.Parse(item.RawURL); err == nil {
			return parsed.String(), nil
		}
	}
	return f.buildProxyDownloadURL(remote, ""), nil
}

func (o *Object) Fs() fs.Info { return o.fs }

func (o *Object) Remote() string { return o.remote }

func (o *Object) String() string {
	if o == nil {
		return "<nil>"
	}
	return o.remote
}

func (o *Object) ModTime(ctx context.Context) time.Time {
	o.mu.Lock()
	defer o.mu.Unlock()
	return o.modTime
}

func (o *Object) Size() int64 {
	o.mu.Lock()
	defer o.mu.Unlock()
	return o.size
}

func (o *Object) Storable() bool { return true }

func (o *Object) SetModTime(ctx context.Context, modTime time.Time) error {
	return fs.ErrorCantSetModTime
}

func (o *Object) Hash(ctx context.Context, t hash.Type) (string, error) {
	var key string
	switch t {
	case hash.MD5:
		key = "md5"
	case hash.SHA1:
		key = "sha1"
	case hash.SHA256:
		key = "sha256"
	default:
		return "", hash.ErrUnsupported
	}
	o.mu.Lock()
	if o.hashLoaded {
		val := o.hashes[key]
		o.mu.Unlock()
		return val, nil
	}
	o.mu.Unlock()

	item, err := o.fs.fsGet(ctx, o.remote)
	if err != nil {
		return "", err
	}
	hashes := map[string]string(item.HashInfo)

	o.mu.Lock()
	o.hashes = hashes
	o.hashLoaded = true
	val := o.hashes[key]
	o.mu.Unlock()
	return val, nil
}

func (o *Object) Open(ctx context.Context, options ...fs.OpenOption) (io.ReadCloser, error) {
	item, err := o.fs.fsGet(ctx, o.remote)
	if err != nil {
		if errors.Is(err, errNotFound) {
			return nil, fs.ErrorObjectNotFound
		}
		return nil, err
	}

	targetStr := ""
	if !o.fs.opt.UseProxy && item.RawURL != "" {
		targetStr = item.RawURL
	} else {
		targetStr = o.fs.buildProxyDownloadURL(o.remote, item.Sign)
	}

	resolvedURL, err := o.fs.baseURL.Parse(targetStr)
	if err != nil {
		return nil, fmt.Errorf("invalid download url %q: %w", targetStr, err)
	}

	optsCopy := append([]fs.OpenOption(nil), options...)
	fs.FixRangeOption(optsCopy, o.Size())
	extraHeaders := fs.OpenOptionHeaders(optsCopy)

	sameOrigin := resolvedURL.Scheme == o.fs.baseURL.Scheme && resolvedURL.Host == o.fs.baseURL.Host && item.Sign == ""
	reauthAttempted := false
	overrideToken := ""

	for {
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, resolvedURL.String(), nil)
		if err != nil {
			return nil, err
		}

		for k, vals := range item.Header {
			for _, v := range vals {
				if strings.EqualFold(k, "Host") {
					req.Host = v
				} else {
					req.Header.Add(k, v)
				}
			}
		}

		if extraHeaders != nil {
			for k, v := range extraHeaders {
				if strings.EqualFold(k, "Host") {
					req.Host = v
				} else {
					req.Header.Set(k, v)
				}
			}
		}

		usedToken := ""
		if sameOrigin && req.Header.Get("Authorization") == "" {
			if overrideToken != "" {
				usedToken = overrideToken
			} else if token, err := o.fs.ensureToken(ctx); err == nil {
				usedToken = token
			}
			if usedToken != "" {
				req.Header.Set("Authorization", usedToken)
			}
		}

		resp, err := o.fs.downloadClient.Do(req)
		if err != nil {
			return nil, err
		}
		if resp.StatusCode == http.StatusUnauthorized && sameOrigin && !reauthAttempted && o.fs.opt.Token == "" && o.fs.opt.User != "" {
			reauthAttempted = true
			resp.Body.Close()
			newToken, refreshErr := o.fs.refreshToken(ctx, usedToken)
			if refreshErr != nil {
				o.fs.invalidateToken(usedToken)
				return nil, fmt.Errorf("%w: HTTP %d", fs.ErrorPermissionDenied, http.StatusUnauthorized)
			}
			overrideToken = newToken
			continue
		}
		if resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusPartialContent {
			bodySnippet, _ := io.ReadAll(io.LimitReader(resp.Body, 512))
			resp.Body.Close()
			return nil, fmt.Errorf("download failed with HTTP %d: %s", resp.StatusCode, strings.TrimSpace(string(bodySnippet)))
		}
		return resp.Body, nil
	}
}

func (o *Object) Update(ctx context.Context, in io.Reader, src fs.ObjectInfo, options ...fs.OpenOption) error {
	updated, err := o.fs.putToRemote(ctx, in, o.remote, src, options...)
	if err != nil {
		return err
	}
	if updatedObj, ok := updated.(*Object); ok {
		updatedObj.mu.Lock()
		newSize := updatedObj.size
		newModTime := updatedObj.modTime
		newHashes := updatedObj.hashes
		newHashLoaded := updatedObj.hashLoaded
		updatedObj.mu.Unlock()

		o.mu.Lock()
		o.size = newSize
		o.modTime = newModTime
		o.hashes = newHashes
		o.hashLoaded = newHashLoaded
		o.mu.Unlock()
	}
	return nil
}

func (o *Object) Remove(ctx context.Context) error {
	err := o.fs.removePath(ctx, o.fs.remoteToAPIPath(o.remote))
	if errors.Is(err, errNotFound) {
		return fs.ErrorObjectNotFound
	}
	return err
}

var (
	_ fs.Fs           = (*Fs)(nil)
	_ fs.Info         = (*Fs)(nil)
	_ fs.Purger       = (*Fs)(nil)
	_ fs.Mover        = (*Fs)(nil)
	_ fs.DirMover     = (*Fs)(nil)
	_ fs.Copier       = (*Fs)(nil)
	_ fs.PutStreamer  = (*Fs)(nil)
	_ fs.PublicLinker = (*Fs)(nil)
	_ fs.Object       = (*Object)(nil)
	_ fs.DirEntry     = (*Object)(nil)
)
