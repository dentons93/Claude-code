package main

import (
	"embed"
	"encoding/json"
	"errors"
	"io/fs"
	"log"
	"mime"
	"net"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	discoveryPort = 47913
	httpPort      = 47914
	discoverMsg   = "MEDIAREMOTE_DISCOVER_V1"
	discoverReply = "MEDIAREMOTE_HERE_V1"
	maxFails      = 5
	lockoutTime   = 5 * time.Minute
	protocolVer   = 1
)

// web holds the browser remote (for iPhone and any other device), served at "/".
//
//go:embed web
var webFiles embed.FS

func init() {
	_ = mime.AddExtensionType(".webmanifest", "application/manifest+json")
}

// keyNames maps the names the phone sends to the actions we perform.
var keyNames = map[string]bool{
	"playpause": true,
	"next":      true,
	"prev":      true,
	"stop":      true,
	"volup":     true,
	"voldown":   true,
	"mute":      true,
	// PotPlayer shortcuts (sent only while PotPlayer is in front)
	"pot_subs":       true,
	"pot_comma":      true,
	"pot_dot":        true,
	"pot_fullscreen": true,
	"pot_back30":     true,
	"pot_back10":     true,
	"pot_fwd10":      true,
	"pot_fwd30":      true,
}

// userError is an error whose message is meant for the person holding the
// phone (for example "PotPlayer is not open").
type userError struct{ msg string }

func (e *userError) Error() string { return e.msg }

type server struct {
	name string
	pin  func() string

	mu    sync.Mutex
	fails map[string]*failState
}

type failState struct {
	count       int
	lockedUntil time.Time
}

func newServer(name string, pin func() string) *server {
	return &server{name: name, pin: pin, fails: map[string]*failState{}}
}

func clientIP(r *http.Request) string {
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

// checkPin returns an HTTP status: 200 if the PIN is right, 401 if wrong,
// 429 if this address made too many wrong attempts and is locked out.
func (s *server) checkPin(r *http.Request) int {
	ip := clientIP(r)
	s.mu.Lock()
	defer s.mu.Unlock()
	st := s.fails[ip]
	if st != nil && time.Now().Before(st.lockedUntil) {
		return http.StatusTooManyRequests
	}
	if r.Header.Get("X-Pin") == s.pin() {
		delete(s.fails, ip)
		return http.StatusOK
	}
	if st == nil {
		st = &failState{}
		s.fails[ip] = st
	}
	st.count++
	if st.count >= maxFails {
		st.count = 0
		st.lockedUntil = time.Now().Add(lockoutTime)
		log.Printf("too many wrong PINs from %s, locked for %s", ip, lockoutTime)
	}
	return http.StatusUnauthorized
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

func (s *server) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/api/info", func(w http.ResponseWriter, r *http.Request) {
		writeJSON(w, http.StatusOK, map[string]any{
			"app": "MediaRemote", "name": s.name, "version": protocolVer,
		})
	})
	mux.HandleFunc("/api/auth", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			writeJSON(w, http.StatusMethodNotAllowed, map[string]any{"ok": false})
			return
		}
		st := s.checkPin(r)
		writeJSON(w, st, map[string]any{"ok": st == http.StatusOK})
	})
	mux.HandleFunc("/api/key", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			writeJSON(w, http.StatusMethodNotAllowed, map[string]any{"ok": false})
			return
		}
		if st := s.checkPin(r); st != http.StatusOK {
			writeJSON(w, st, map[string]any{"ok": false})
			return
		}
		k := r.URL.Query().Get("k")
		if !keyNames[k] {
			writeJSON(w, http.StatusBadRequest, map[string]any{"ok": false, "error": "unknown key"})
			return
		}
		if err := sendKey(k); err != nil {
			log.Printf("sending %s failed: %v", k, err)
			status := http.StatusInternalServerError
			var ue *userError
			if errors.As(err, &ue) {
				status = http.StatusConflict
			}
			writeJSON(w, status, map[string]any{"ok": false, "error": err.Error()})
			return
		}
		writeJSON(w, http.StatusOK, map[string]any{"ok": true})
	})
	sub, err := fs.Sub(webFiles, "web")
	if err != nil {
		panic(err)
	}
	files := http.FileServer(http.FS(sub))
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "no-cache") // pick up new versions
		files.ServeHTTP(w, r)
	})
	return mux
}

// serveHTTP blocks serving the remote-control API.
func (s *server) serveHTTP(ln net.Listener) error {
	srv := &http.Server{
		Handler:           s.handler(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      10 * time.Second,
	}
	return srv.Serve(ln)
}

// serveDiscovery answers the phone's broadcast "where are you?" packets.
func (s *server) serveDiscovery(pc net.PacketConn) {
	buf := make([]byte, 512)
	for {
		n, addr, err := pc.ReadFrom(buf)
		if err != nil {
			log.Printf("discovery read: %v", err)
			return
		}
		if strings.TrimSpace(string(buf[:n])) != discoverMsg {
			continue
		}
		reply := discoverReply + "\n" + s.name + "\n" + strconv.Itoa(httpPort)
		if _, err := pc.WriteTo([]byte(reply), addr); err != nil {
			log.Printf("discovery reply to %s: %v", addr, err)
		}
	}
}

// localIPv4s lists this computer's LAN addresses, to show the user.
func localIPv4s() []string {
	var out []string
	ifaces, err := net.Interfaces()
	if err != nil {
		return nil
	}
	for _, ifc := range ifaces {
		if ifc.Flags&net.FlagUp == 0 || ifc.Flags&net.FlagLoopback != 0 {
			continue
		}
		addrs, _ := ifc.Addrs()
		for _, a := range addrs {
			ipn, ok := a.(*net.IPNet)
			if !ok {
				continue
			}
			ip4 := ipn.IP.To4()
			if ip4 == nil || ip4.IsLinkLocalUnicast() {
				continue
			}
			out = append(out, ip4.String())
		}
	}
	// Windows often has virtual adapters (WSL, Hyper-V, VirtualBox, VPN)
	// that phones cannot reach: put the address of the adapter that holds
	// the default route, i.e. the real home network, first.
	if p := primaryIPv4(); p != "" {
		sorted := []string{p}
		for _, ip := range out {
			if ip != p {
				sorted = append(sorted, ip)
			}
		}
		return sorted
	}
	return out
}

// primaryIPv4 returns the local address Windows would use to reach the
// internet. Connecting a UDP socket only chooses the route: nothing is sent.
func primaryIPv4() string {
	c, err := net.Dial("udp4", "192.0.2.1:9") // TEST-NET-1, never contacted
	if err != nil {
		return ""
	}
	defer c.Close()
	if a, ok := c.LocalAddr().(*net.UDPAddr); ok && a.IP.To4() != nil && !a.IP.IsLoopback() {
		return a.IP.To4().String()
	}
	return ""
}
