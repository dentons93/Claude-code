//go:build !windows

package main

import (
	"log"
	"os"
	"strings"
)

// On other systems this build only logs the key: it exists so the network
// part can be tested away from Windows. Setting MEDIAREMOTE_NO_POT=1
// simulates "PotPlayer is not open".
func sendKey(name string) error {
	if strings.HasPrefix(name, "pot_") && os.Getenv("MEDIAREMOTE_NO_POT") == "1" {
		return &userError{"PotPlayer is not open on the PC"}
	}
	log.Printf("KEY %s", name)
	return nil
}
