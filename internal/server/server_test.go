package server

import (
	"context"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"io"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"strings"
	"testing"
	"testing/fstest"

	"github.com/rudnam/intent/internal/auth"
	"github.com/rudnam/intent/internal/db"
)

func newServer(t *testing.T) (*httptest.Server, *http.Client) {
	t.Helper()
	d, err := db.Open(context.Background(), filepath.Join(t.TempDir(), "t.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { d.Close() })
	site := fstest.MapFS{
		"index.html":     {Data: []byte("landing")},
		"app/index.html": {Data: []byte("app")},
	}
	var srv *httptest.Server
	srv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		New(d, site, Config{Version: "test", Auth: auth.Config{PublicOrigin: srv.URL, DevEmail: "me@example.com"}}).ServeHTTP(w, r)
	}))
	t.Cleanup(srv.Close)
	jar, _ := cookiejar.New(nil)
	c := &http.Client{Jar: jar, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	return srv, c
}

func call(t *testing.T, c *http.Client, srv *httptest.Server, method, path, body string, out any) int {
	t.Helper()
	req, _ := http.NewRequest(method, srv.URL+path, strings.NewReader(body))
	req.Header.Set("Origin", srv.URL)
	if body != "" {
		req.Header.Set("Content-Type", "application/json")
	}
	res, err := c.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	b, _ := io.ReadAll(res.Body)
	if out != nil && len(b) > 0 {
		if err := json.Unmarshal(b, out); err != nil {
			t.Fatalf("%s %s: %v: %s", method, path, err, b)
		}
	}
	return res.StatusCode
}

func TestPagesAndAuth(t *testing.T) {
	srv, c := newServer(t)
	for path, want := range map[string]string{"/": "landing", "/app/": "app", "/app/log": "app"} {
		res, _ := c.Get(srv.URL + path)
		b, _ := io.ReadAll(res.Body)
		res.Body.Close()
		if string(b) != want {
			t.Errorf("%s = %q, want %q", path, b, want)
		}
	}
	if code := call(t, c, srv, "GET", "/api/sync", "", nil); code != 401 {
		t.Errorf("signed out sync = %d", code)
	}
	if code := call(t, c, srv, "POST", "/api/auth/dev", "", nil); code != 200 {
		t.Fatalf("dev sign-in = %d", code)
	}
	// A cookie request from another site is refused.
	req, _ := http.NewRequest("PUT", srv.URL+"/api/focus", strings.NewReader(`{"phase":"idle"}`))
	req.Header.Set("Origin", "https://evil.example")
	res, _ := c.Do(req)
	if res.StatusCode != 403 {
		t.Errorf("cross-site write = %d", res.StatusCode)
	}
}

func TestSyncRoundTrip(t *testing.T) {
	srv, c := newServer(t)
	call(t, c, srv, "POST", "/api/auth/dev", "", nil)
	call(t, c, srv, "PUT", "/api/mornings/2026-12-16", `{"routine":{"r1":{"done":true,"at":2}},"pomodoros":[]}`, nil)
	var m struct {
		Routine   map[string]struct{ Done bool }
		Pomodoros []struct{ Start int64 }
	}
	call(t, c, srv, "PUT", "/api/mornings/2026-12-16", `{"pomodoros":[{"start":5,"end":6,"done":true}]}`, &m)
	if !m.Routine["r1"].Done || len(m.Pomodoros) != 1 {
		t.Fatalf("merged morning = %+v", m)
	}
	var ch struct {
		Rev      int64
		Mornings []json.RawMessage
		Settings *struct{ Label string }
	}
	call(t, c, srv, "PUT", "/api/settings", `{"label":"CS50x","focusMinutes":25,"breakMinutes":5,"updatedAt":10}`, nil)
	call(t, c, srv, "PUT", "/api/settings", `{"label":"older","focusMinutes":25,"breakMinutes":5,"updatedAt":5}`, nil)
	if code := call(t, c, srv, "GET", "/api/sync?after=0&tz=Asia/Tokyo", "", &ch); code != 200 {
		t.Fatalf("sync status = %d", code)
	}
	if len(ch.Mornings) != 1 || ch.Settings == nil || ch.Settings.Label != "CS50x" {
		t.Fatalf("sync = %+v", ch)
	}
	rev := ch.Rev
	ch.Mornings, ch.Settings = nil, nil
	call(t, c, srv, "GET", "/api/sync?after="+itoa(rev), "", &ch)
	if len(ch.Mornings) != 0 || ch.Settings != nil {
		t.Errorf("nothing changed after rev %d, got %+v", rev, ch)
	}
}

func itoa(n int64) string { b, _ := json.Marshal(n); return string(b) }

func TestMCPConnectAndTools(t *testing.T) {
	srv, c := newServer(t)
	call(t, c, srv, "POST", "/api/auth/dev", "", nil)
	call(t, c, srv, "PUT", "/api/settings", `{"label":"","focusMinutes":25,"breakMinutes":5,"routine":[{"id":"r1","name":"Stretch"},{"id":"r2","name":"Shower"}],"updatedAt":1}`, nil)
	call(t, c, srv, "PUT", "/api/mornings/2026-12-16", `{"pomodoros":[{"start":1765845120000,"end":1765846620000,"done":true}]}`, nil)

	// Unauthenticated /mcp points at the metadata.
	res, _ := http.Post(srv.URL+"/mcp", "application/json", strings.NewReader(`{}`))
	if res.StatusCode != 401 || !strings.Contains(res.Header.Get("WWW-Authenticate"), "resource_metadata") {
		t.Fatalf("/mcp without token = %d %q", res.StatusCode, res.Header.Get("WWW-Authenticate"))
	}
	var reg struct {
		ClientID string `json:"client_id"`
	}
	call(t, c, srv, "POST", "/oauth/register", `{"client_name":"Claude","redirect_uris":["https://claude.ai/cb"]}`, &reg)
	verifier := "a-verifier-that-is-long-enough-for-pkce-0123456789"
	sum := sha256.Sum256([]byte(verifier))
	challenge := base64.RawURLEncoding.EncodeToString(sum[:])
	q := url.Values{"client_id": {reg.ClientID}, "redirect_uri": {"https://claude.ai/cb"}, "response_type": {"code"},
		"code_challenge": {challenge}, "code_challenge_method": {"S256"}, "state": {"s1"}}
	res, _ = c.Get(srv.URL + "/oauth/authorize?" + q.Encode())
	if loc := res.Header.Get("Location"); !strings.HasPrefix(loc, "/app/connect?") {
		t.Fatalf("authorize went to %q", loc)
	}
	var dec struct {
		RedirectTo string `json:"redirect_to"`
	}
	body, _ := json.Marshal(map[string]any{"client_id": reg.ClientID, "redirect_uri": "https://claude.ai/cb", "code_challenge": challenge, "state": "s1", "allow": true})
	call(t, c, srv, "POST", "/api/mcp/authorize", string(body), &dec)
	back, _ := url.Parse(dec.RedirectTo)
	form := url.Values{"grant_type": {"authorization_code"}, "client_id": {reg.ClientID}, "code": {back.Query().Get("code")},
		"code_verifier": {verifier}, "redirect_uri": {"https://claude.ai/cb"}}
	res, _ = http.PostForm(srv.URL+"/oauth/token", form)
	var tok struct {
		AccessToken string `json:"access_token"`
	}
	json.NewDecoder(res.Body).Decode(&tok)
	if tok.AccessToken == "" {
		t.Fatalf("no access token (%d)", res.StatusCode)
	}
	rpc := func(body string) map[string]any {
		req, _ := http.NewRequest("POST", srv.URL+"/mcp", strings.NewReader(body))
		req.Header.Set("Authorization", "Bearer "+tok.AccessToken)
		res, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		var out map[string]any
		json.NewDecoder(res.Body).Decode(&out)
		return out
	}
	if out := rpc(`{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}`); out["result"] == nil {
		t.Fatalf("initialize: %v", out)
	}
	out := rpc(`{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"get_today","arguments":{"today":"2026-12-16"}}}`)
	text, _ := json.Marshal(out)
	if !strings.Contains(string(text), `\"finished_pomodoros\":1`) {
		t.Errorf("get_today: %s", text)
	}
	out = rpc(`{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"set_routine_done","arguments":{"today":"2026-12-16","items":["stretch"]}}}`)
	text, _ = json.Marshal(out)
	if !strings.Contains(string(text), `{\"name\":\"Stretch\",\"done\":true`) || !strings.Contains(string(text), `{\"name\":\"Shower\",\"done\":false}`) {
		t.Errorf("set_routine_done: %s", text)
	}
	out = rpc(`{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"set_routine_done","arguments":{"today":"2026-12-16","items":["Floss"]}}}`)
	if text, _ = json.Marshal(out); !strings.Contains(string(text), "Stretch, Shower") {
		t.Errorf("an unknown item should list the items: %s", text)
	}
	rpc(`{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"set_focus_label","arguments":{"label":"Full Stack Open"}}}`)
	var ch struct{ Settings struct{ Label string } }
	if code := call(t, c, srv, "GET", "/api/sync?after=0&tz=Asia/Tokyo", "", &ch); code != 200 {
		t.Fatalf("sync status = %d", code)
	}
	if ch.Settings.Label != "Full Stack Open" {
		t.Errorf("label after set_focus_label = %q", ch.Settings.Label)
	}

	// Stopping and deleting pomodoros. 1765845120000 is 09:32 in Tokyo.
	tool := func(name, args string) string {
		b, _ := json.Marshal(rpc(`{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"` + name + `","arguments":` + args + `}}`))
		return string(b)
	}
	type state struct {
		Mornings []struct {
			Pomodoros []struct{ Start, End int64 }
			Deleted   []int64
		}
		Focus struct {
			Phase   string
			Stopped int64
		}
	}
	now := func() (s state) { call(t, c, srv, "GET", "/api/sync?after=0", "", &s); return }
	if got := tool("stop_pomodoro", `{}`); !strings.Contains(got, "no pomodoro is running") {
		t.Errorf("stop_pomodoro with none running: %s", got)
	}
	const second = "1765846920000" // 10:02
	run := func(phase, started, updated string) {
		call(t, c, srv, "PUT", "/api/focus", `{"phase":"`+phase+`","startedAt":`+started+`,"endsAt":1765848420000,"number":2,"length":1500000,"device":"web","run":1765845120000,"updatedAt":`+updated+`}`, nil)
	}
	call(t, c, srv, "PUT", "/api/mornings/2026-12-16", `{"pomodoros":[{"start":`+second+`}]}`, nil)
	run("focus", second, "20")
	if got := tool("delete_pomodoros", `{"day":"2026-12-16","starts":["09:32","11:11"]}`); !strings.Contains(got, "they started at 09:32, 10:02") {
		t.Errorf("delete_pomodoros with an unknown time: %s", got)
	}
	if s := now(); len(s.Mornings[0].Pomodoros) != 2 || s.Focus.Phase != "focus" {
		t.Errorf("a refused delete changed something: %+v", s)
	}
	if got := tool("delete_pomodoros", `{"day":"2026-12-16","starts":["10:02"]}`); !strings.Contains(got, `\"finished_pomodoros\":1`) {
		t.Errorf("delete_pomodoros: %s", got)
	}
	// The tab moves on before it hears: neither the timer nor the pomodoro comes back.
	run("break", "1765848420000", "30")
	call(t, c, srv, "PUT", "/api/mornings/2026-12-16", `{"pomodoros":[{"start":`+second+`,"end":1765848420000,"done":true}]}`, nil)
	if s := now(); len(s.Mornings[0].Pomodoros) != 1 || s.Focus.Phase != "idle" || s.Focus.Stopped != 1765845120000 {
		t.Errorf("after deleting the running pomodoro: %+v", s)
	}
	// A new run starts, and stopping it keeps its pomodoro, ended.
	const third = "1765850400000"
	call(t, c, srv, "PUT", "/api/mornings/2025-12-16", `{"pomodoros":[{"start":`+third+`}]}`, nil)
	call(t, c, srv, "PUT", "/api/focus", `{"phase":"focus","startedAt":`+third+`,"endsAt":1765851900000,"number":1,"length":1500000,"device":"web","run":`+third+`,"updatedAt":40}`, nil)
	if got := tool("stop_pomodoro", `{}`); !strings.Contains(got, `\"stopped\":\"focus\"`) {
		t.Errorf("stop_pomodoro: %s", got)
	}
	if s := now(); s.Focus.Phase != "idle" || len(s.Mornings) != 2 || len(s.Mornings[0].Pomodoros) != 1 || s.Mornings[0].Pomodoros[0].End != 1765851900000 {
		t.Errorf("after stop_pomodoro: %+v", s)
	}

	// The journal: kept by a device that doesn't know it, and shown to Claude only once allowed.
	entry := `{"pomodoros":[],"journal":{"text":"Forms finally work.","tomorrow":"Exercise 2.6","at":5,"base":0,"by":"phone"}}`
	call(t, c, srv, "PUT", "/api/mornings/2026-12-15", entry, nil)
	call(t, c, srv, "PUT", "/api/mornings/2026-12-15", `{"pomodoros":[]}`, nil)
	history := func() string {
		b, _ := json.Marshal(rpc(`{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"get_history","arguments":{"today":"2026-12-16","days":2}}}`))
		return string(b)
	}
	if got := history(); strings.Contains(got, "Forms") || strings.Contains(got, "2.6") || !strings.Contains(got, `Tue 2026-12-15\",\"recorded\":false`) {
		t.Errorf("history before it's allowed: %s", got)
	}
	call(t, c, srv, "PUT", "/api/settings", `{"label":"x","focusMinutes":25,"breakMinutes":5,"claudeReadsJournal":true,"updatedAt":4000000000000}`, nil)
	// An older device's settings leave the choice alone.
	call(t, c, srv, "PUT", "/api/settings", `{"label":"Full Stack Open","focusMinutes":25,"breakMinutes":5,"updatedAt":4000000000001}`, nil)
	if got := history(); !strings.Contains(got, "Forms finally work.") || !strings.Contains(got, `first_tomorrow\":\"Exercise 2.6`) {
		t.Errorf("history once it's allowed: %s", got)
	}
	call(t, c, srv, "PUT", "/api/settings", `{"label":"Full Stack Open","focusMinutes":25,"breakMinutes":5,"claudeReadsJournal":false,"updatedAt":4000000000002}`, nil)
	if got := history(); strings.Contains(got, "Forms") {
		t.Errorf("history after turning it off: %s", got)
	}
	if code := call(t, c, srv, "PUT", "/api/mornings/2026-12-15", `{"journal":{"text":"`+strings.Repeat("あ", 100_001)+`","at":9,"base":5}}`, nil); code != 400 {
		t.Errorf("an endless entry = %d", code)
	}
}

// Settings from a device that doesn't know the routine keep it; an empty
// list from one that does clears it.
func TestSettingsKeepRoutine(t *testing.T) {
	srv, c := newServer(t)
	call(t, c, srv, "POST", "/api/auth/dev", "", nil)
	call(t, c, srv, "PUT", "/api/settings", `{"label":"a","focusMinutes":25,"breakMinutes":5,"routine":[{"id":"r1","name":"Stretch"}],"updatedAt":1}`, nil)
	var s struct{ Routine []struct{ Name string } }
	call(t, c, srv, "PUT", "/api/settings", `{"label":"b","focusMinutes":25,"breakMinutes":5,"updatedAt":2}`, &s)
	if len(s.Routine) != 1 || s.Routine[0].Name != "Stretch" {
		t.Fatalf("routine after an old client's settings = %+v", s.Routine)
	}
	call(t, c, srv, "PUT", "/api/settings", `{"label":"b","focusMinutes":25,"breakMinutes":5,"routine":[],"updatedAt":3}`, &s)
	if len(s.Routine) != 0 {
		t.Fatalf("routine after clearing = %+v", s.Routine)
	}
	if code := call(t, c, srv, "PUT", "/api/settings", `{"label":"b","focusMinutes":25,"breakMinutes":5,"routine":[{"id":"x","name":"A"},{"id":"x","name":"B"}],"updatedAt":4}`, nil); code != 400 {
		t.Errorf("duplicate ids: status %d", code)
	}
}

func TestPrefersJapanese(t *testing.T) {
	for h, want := range map[string]bool{"ja,en-US;q=0.9": true, "ja-JP": true, "en-US,ja;q=0.8": false, "": false, "jam": false} {
		if got := prefersJapanese(h); got != want {
			t.Errorf("prefersJapanese(%q) = %v", h, got)
		}
	}
}

// Every device sends its time zone with each sync; storing it must never
// break the sync itself.
func TestSyncWithTimeZone(t *testing.T) {
	srv, c := newServer(t)
	call(t, c, srv, "POST", "/api/auth/dev", "", nil)
	for _, tz := range []string{"Asia%2FTokyo", "Asia%2FTokyo", "Europe%2FLondon", "Not%2FAZone"} {
		if code := call(t, c, srv, "GET", "/api/sync?after=0&tz="+tz, "", nil); code != 200 {
			t.Fatalf("sync with tz=%s: %d", tz, code)
		}
	}
}

// Phones that haven't updated still sync their alarm.
func TestAlarmSync(t *testing.T) {
	srv, c := newServer(t)
	call(t, c, srv, "POST", "/api/auth/dev", "", nil)
	if code := call(t, c, srv, "PUT", "/api/alarm", `{"alarms":[300,300],"updatedAt":1}`, nil); code != 400 {
		t.Errorf("six days short = %d", code)
	}
	// An older phone shares its alarm, then a newer change comes in.
	call(t, c, srv, "PUT", "/api/alarm", `{"alarms":[null,300,300,300,300,300,null],"updatedAt":10,"onPhone":true}`, nil)
	var a struct {
		Alarms    []*int
		UpdatedAt int64
		OnPhone   bool
	}
	call(t, c, srv, "PUT", "/api/alarm", `{"alarms":[480,300,300,300,300,300,null],"updatedAt":20}`, &a)
	if a.Alarms[0] == nil || *a.Alarms[0] != 480 || a.OnPhone {
		t.Fatalf("newer change = %+v", a)
	}
	// An older change from the phone doesn't undo it.
	call(t, c, srv, "PUT", "/api/alarm", `{"alarms":[null,300,300,300,300,300,null],"updatedAt":15,"onPhone":true}`, &a)
	if a.Alarms[0] == nil || a.UpdatedAt != 20 {
		t.Fatalf("older change won: %+v", a)
	}
	var ch struct {
		Rev   int64
		Alarm *struct {
			UpdatedAt int64
			OnPhone   bool
		}
	}
	call(t, c, srv, "GET", "/api/sync?after=0", "", &ch)
	if ch.Alarm == nil || ch.Alarm.UpdatedAt != 20 || ch.Alarm.OnPhone {
		t.Fatalf("sync alarm = %+v", ch.Alarm)
	}
	// The phone confirms a stale version: nothing changes. Then the current one.
	rev := ch.Rev
	call(t, c, srv, "POST", "/api/alarm/received", `{"updatedAt":10}`, nil)
	ch.Alarm = nil
	call(t, c, srv, "GET", "/api/sync?after="+itoa(rev), "", &ch)
	if ch.Alarm != nil {
		t.Fatalf("stale confirmation changed the alarm: %+v", ch.Alarm)
	}
	if code := call(t, c, srv, "POST", "/api/alarm/received", `{"updatedAt":20}`, nil); code != 204 {
		t.Fatalf("received = %d", code)
	}
	call(t, c, srv, "GET", "/api/sync?after="+itoa(rev), "", &ch)
	if ch.Alarm == nil || !ch.Alarm.OnPhone {
		t.Fatalf("after confirmation = %+v", ch.Alarm)
	}
}
