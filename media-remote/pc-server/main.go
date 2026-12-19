// Media Remote: lets an Android phone press the media keys of this computer
// (play/pause, next, previous, stop, volume) over the local Wi-Fi network.
package main

import (
	"crypto/rand"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

const appVersion = "1.2.1"

type config struct {
	PIN string `json:"pin"`
}

// appInfo is what the tray / console shows to the user.
type appInfo struct {
	name     string
	pin      string
	ips      []string
	firstRun bool
	dir      string
	// discoveryOK is false when the discovery port could not be opened;
	// the phone can then still connect by typing the IP address.
	discoveryOK bool
}

func configDir() string {
	base, err := os.UserConfigDir() // %AppData% on Windows
	if err != nil {
		base = "."
	}
	dir := filepath.Join(base, "MediaRemote")
	_ = os.MkdirAll(dir, 0o700)
	return dir
}

func setupLogging(dir string) {
	path := filepath.Join(dir, "log.txt")
	if fi, err := os.Stat(path); err == nil && fi.Size() > 1<<20 {
		_ = os.Remove(path)
	}
	f, err := os.OpenFile(path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o600)
	if err != nil {
		return
	}
	if runtime.GOOS == "windows" {
		// Built as a GUI program there is no console, so only the file.
		log.SetOutput(f)
	} else {
		log.SetOutput(io.MultiWriter(os.Stderr, f))
	}
}

func randomPIN() string {
	n, err := rand.Int(rand.Reader, big.NewInt(10000))
	if err != nil {
		return "1234"
	}
	return fmt.Sprintf("%04d", n.Int64())
}

func loadOrCreateConfig(dir string) (config, bool) {
	path := filepath.Join(dir, "config.json")
	var c config
	if b, err := os.ReadFile(path); err == nil && json.Unmarshal(b, &c) == nil && len(c.PIN) == 4 {
		return c, false
	}
	c = config{PIN: randomPIN()}
	if b, err := json.MarshalIndent(c, "", "  "); err == nil {
		_ = os.WriteFile(path, b, 0o600)
	}
	return c, true
}

func connectionText(info appInfo) string {
	var b strings.Builder
	fmt.Fprintf(&b, "Media Remote is running in the notification area (system tray).\n\n")
	fmt.Fprintf(&b, "PIN:  %s\n", info.pin)
	fmt.Fprintf(&b, "PC name:  %s\n", info.name)
	if len(info.ips) > 0 {
		fmt.Fprintf(&b, "IP address:  %s\n", strings.Join(info.ips, ",  "))
	}
	fmt.Fprintf(&b, "\nOn the phone: open Media Remote, tap \"Search\", pick this PC and type the PIN.\n")
	if len(info.ips) > 0 {
		fmt.Fprintf(&b, "On an iPhone or any other device: open http://%s:%d in the browser.\n", info.ips[0], httpPort)
		for _, ip := range info.ips[1:] {
			fmt.Fprintf(&b, "    (if that does not open, try http://%s:%d)\n", ip, httpPort)
		}
	}
	fmt.Fprintf(&b, "Phone and PC must be on the same Wi-Fi / home network.\n")
	if !info.discoveryOK {
		fmt.Fprintf(&b, "\nAutomatic search is unavailable (port %d busy): type the IP address on the phone instead.\n", discoveryPort)
	}
	return b.String()
}

func main() {
	dir := configDir()
	setupLogging(dir)
	cfg, firstRun := loadOrCreateConfig(dir)

	name, err := os.Hostname()
	if err != nil || name == "" {
		name = "My PC"
	}
	srv := newServer(name, func() string { return cfg.PIN })

	ln, err := net.Listen("tcp4", fmt.Sprintf(":%d", httpPort))
	if err != nil {
		log.Printf("listen tcp %d: %v", httpPort, err)
		showFatal(fmt.Sprintf("Media Remote could not start because network port %d is already in use.\n\n"+
			"It is probably already running: look for its icon in the notification area (click the ^ arrow next to the clock).", httpPort))
		return
	}
	discoveryOK := true
	pc, err := net.ListenPacket("udp4", fmt.Sprintf(":%d", discoveryPort))
	if err != nil {
		log.Printf("listen udp %d: %v", discoveryPort, err)
		discoveryOK = false
	}

	go func() {
		if err := srv.serveHTTP(ln); err != nil {
			log.Printf("http server stopped: %v", err)
		}
	}()
	if discoveryOK {
		go srv.serveDiscovery(pc)
	}
	log.Printf("Media Remote %s started: name=%q ips=%v", appVersion, name, localIPv4s())

	runUI(appInfo{
		name:        name,
		pin:         cfg.PIN,
		ips:         localIPv4s(),
		firstRun:    firstRun,
		dir:         dir,
		discoveryOK: discoveryOK,
	})
}
