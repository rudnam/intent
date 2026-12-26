// Package mcp lets an MCP client (a Claude connector, Claude Code, Gemini)
// read a person's mornings at /mcp and set what they focus on.
//
// It speaks the Model Context Protocol's Streamable HTTP transport the
// simple way: every JSON-RPC request gets one JSON response, with no
// server-sent events and no sessions. A client signs in with OAuth 2.1
// (oauth.go): it registers itself, sends the person to approve it in the web
// app, and gets an access token it sends as "Authorization: Bearer <token>".
package mcp

import (
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"slices"
	"strings"

	"github.com/rudnam/intent/internal/httpx"
	"github.com/rudnam/intent/internal/sync"
)

type Handler struct {
	origin  string
	version string
	store   *Store
	sync    *sync.Store
}

// New serves /mcp and its sign-in. origin is the site's address, which
// issues tokens for origin + "/mcp".
func New(st *Store, sy *sync.Store, origin, version string) *Handler {
	return &Handler{origin: origin, version: version, store: st, sync: sy}
}

func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.HandleFunc("/mcp", h.serve)
	h.registerOAuth(mux, requireUser)
}

var protocolVersions = []string{"2025-11-25", "2025-06-18", "2025-03-26"}

type rpcRequest struct {
	ID     json.RawMessage `json:"id"`
	Method string          `json:"method"`
	Params json.RawMessage `json:"params"`
}

type rpcError struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
}

type rpcResponse struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Result  any             `json:"result,omitempty"`
	Error   *rpcError       `json:"error,omitempty"`
}

const instructions = `Intent keeps the user's mornings: pomodoros on one thing they want to focus on (the focus label, e.g. "Full Stack Open"), and a short routine checklist of their own (such as Stretch or Shower). They can also write a journal entry for the day, with what to do first the next morning; it is here only if they allowed it in the phone app's settings, and it is personal, so bring it up only when it helps with what they asked. Days run from 04:00 to 04:00, so 00:30 belongs to the day before; pass the user's local date as today. A day with nothing in it means nothing was recorded, not a failure. One finished pomodoro is the floor the user set for a morning. Be plain and encouraging; the app deliberately has no streaks or scores, so don't invent them. Change the focus label only when the user asks. Tick routine items only when the user says they did them. Stop the timer or delete pomodoros only when the user asks; deleting is for good. When a routine item keeps being missed, mention that one item, gently.`

func (h *Handler) serve(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		w.Header().Set("Allow", "POST")
		httpx.WriteError(w, http.StatusMethodNotAllowed, "method not allowed")
		return
	}
	token, _ := strings.CutPrefix(r.Header.Get("Authorization"), "Bearer ")
	userID, err := h.store.User(r.Context(), token)
	if errors.Is(err, errNotFound) {
		w.Header().Set("WWW-Authenticate", `Bearer realm="intent", resource_metadata="`+h.origin+resourceMetadataPath+`"`)
		httpx.WriteError(w, http.StatusUnauthorized, "connect this client by signing in")
		return
	}
	if err != nil {
		slog.ErrorContext(r.Context(), "mcp auth", "err", err)
		httpx.WriteError(w, http.StatusInternalServerError, "internal error")
		return
	}
	body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, 1<<20))
	if err != nil {
		httpx.WriteError(w, http.StatusRequestEntityTooLarge, "request too large")
		return
	}
	var req rpcRequest
	if err := json.Unmarshal(body, &req); err != nil {
		httpx.WriteJSON(w, http.StatusOK, rpcResponse{JSONRPC: "2.0", ID: json.RawMessage("null"), Error: &rpcError{-32700, "send one JSON-RPC request per POST"}})
		return
	}
	if req.Method == "" || len(req.ID) == 0 {
		w.WriteHeader(http.StatusAccepted) // a notification or a response
		return
	}
	res := rpcResponse{JSONRPC: "2.0", ID: req.ID}
	res.Result, res.Error = h.dispatch(r, userID, req)
	httpx.WriteJSON(w, http.StatusOK, res)
}

func (h *Handler) dispatch(r *http.Request, userID int64, req rpcRequest) (any, *rpcError) {
	switch req.Method {
	case "initialize":
		var p struct {
			ProtocolVersion string `json:"protocolVersion"`
		}
		_ = json.Unmarshal(req.Params, &p)
		version := protocolVersions[0]
		if slices.Contains(protocolVersions, p.ProtocolVersion) {
			version = p.ProtocolVersion
		}
		return map[string]any{
			"protocolVersion": version,
			"capabilities":    map[string]any{"tools": map[string]any{}},
			"serverInfo":      map[string]any{"name": "intent", "title": "Intent", "version": h.version},
			"instructions":    instructions,
		}, nil
	case "ping":
		return map[string]any{}, nil
	case "tools/list":
		return map[string]any{"tools": toolList}, nil
	case "tools/call":
		var p struct {
			Name      string          `json:"name"`
			Arguments json.RawMessage `json:"arguments"`
		}
		if err := json.Unmarshal(req.Params, &p); err != nil {
			return nil, &rpcError{-32602, "params must be {name, arguments}"}
		}
		t, ok := tools[p.Name]
		if !ok {
			return nil, &rpcError{-32602, "unknown tool: " + p.Name}
		}
		if len(p.Arguments) == 0 || string(p.Arguments) == "null" {
			p.Arguments = json.RawMessage("{}")
		}
		out, err := t.run(r.Context(), h, userID, p.Arguments)
		var te *toolError
		switch {
		case errors.As(err, &te):
			return toolResult(map[string]string{"error": te.msg}, true), nil
		case err != nil:
			slog.ErrorContext(r.Context(), "mcp tool failed", "tool", p.Name, "err", err)
			return nil, &rpcError{-32603, "internal error"}
		}
		return toolResult(out, false), nil
	}
	return nil, &rpcError{-32601, "unknown method: " + req.Method}
}

func toolResult(v any, isError bool) map[string]any {
	text, _ := json.Marshal(v)
	res := map[string]any{
		"content": []map[string]any{{"type": "text", "text": string(text)}},
		"isError": isError,
	}
	if !isError {
		res["structuredContent"] = v
	}
	return res
}
