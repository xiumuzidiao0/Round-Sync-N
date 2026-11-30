package main

import (
	_ "github.com/rclone/rclone/backend/all" // import all upstream backends
	"github.com/rclone/rclone/cmd"
	_ "github.com/rclone/rclone/cmd/all"     // import all commands
	_ "github.com/rclone/rclone/lib/plugin"  // import plugins
	_ "rclone/openlist"                      // native OpenList REST API backend
)

func main() {
	cmd.Main()
}
