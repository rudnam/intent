// Package web embeds the built frontend (web/dist, made by `npm run build`):
// the landing page at / and the app at /app/.
package web

import (
	"embed"
	"io/fs"
)

//go:embed all:dist
var dist embed.FS

// Files is the built site.
func Files() fs.FS {
	f, _ := fs.Sub(dist, "dist")
	return f
}
