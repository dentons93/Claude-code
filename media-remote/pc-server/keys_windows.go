//go:build windows

package main

import (
	"fmt"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

// Virtual-key codes (winuser.h).
const (
	vkMenu           = 0x12 // Alt
	vkH              = 0x48
	vkOemComma       = 0xBC // the ',' key on every keyboard layout
	vkOemPeriod      = 0xBE // the '.' key on every keyboard layout
	vkVolumeMute     = 0xAD
	vkVolumeDown     = 0xAE
	vkVolumeUp       = 0xAF
	vkMediaNextTrack = 0xB0
	vkMediaPrevTrack = 0xB1
	vkMediaStop      = 0xB2
	vkMediaPlayPause = 0xB3

	keyeventfExtendedKey = 0x0001
	keyeventfKeyUp       = 0x0002

	swRestore                      = 9
	gwOwner                        = 4
	processQueryLimitedInformation = 0x1000
)

var (
	user32                   = syscall.NewLazyDLL("user32.dll")
	procKeybdEvent           = user32.NewProc("keybd_event")
	procMapVirtualKey        = user32.NewProc("MapVirtualKeyW")
	procSetForegroundWindow  = user32.NewProc("SetForegroundWindow")
	procBringWindowToTop     = user32.NewProc("BringWindowToTop")
	procShowWindow           = user32.NewProc("ShowWindow")
	procIsIconic             = user32.NewProc("IsIconic")
	procAttachThreadInput    = user32.NewProc("AttachThreadInput")
	procGetWindow            = user32.NewProc("GetWindow")
	procGetWindowTextLengthW = user32.NewProc("GetWindowTextLengthW")
	keyMu                    sync.Mutex
)

// Media keys: go to whatever player handles media keys
// (Spotify, foobar2000, PotPlayer, browsers...).
var mediaVK = map[string]uintptr{
	"playpause": vkMediaPlayPause,
	"next":      vkMediaNextTrack,
	"prev":      vkMediaPrevTrack,
	"stop":      vkMediaStop,
	"volup":     vkVolumeUp,
	"voldown":   vkVolumeDown,
	"mute":      vkVolumeMute,
}

// PotPlayer shortcuts: ordinary keystrokes, so they are sent only when a
// PotPlayer window is in front, never to other programs.
var potKeys = map[string][]uintptr{
	"pot_subs":  {vkMenu, vkH}, // Alt+H: show / hide subtitles
	"pot_comma": {vkOemComma},  // ',' subtitle sync
	"pot_dot":   {vkOemPeriod}, // '.' subtitle sync
}

func keyEvent(vk uintptr, up bool) {
	scan, _, _ := procMapVirtualKey.Call(vk, 0) // MAPVK_VK_TO_VSC
	var flags uintptr
	if vk >= vkVolumeMute && vk <= vkMediaPlayPause {
		flags |= keyeventfExtendedKey
	}
	if up {
		flags |= keyeventfKeyUp
	}
	procKeybdEvent.Call(vk, scan, flags, 0)
}

// pressCombo presses the keys in order, then releases them in reverse order.
func pressCombo(vks []uintptr) {
	for _, vk := range vks {
		keyEvent(vk, false)
	}
	for i := len(vks) - 1; i >= 0; i-- {
		keyEvent(vks[i], true)
	}
}

func sendKey(name string) error {
	if err := procKeybdEvent.Find(); err != nil {
		return err
	}
	keyMu.Lock()
	defer keyMu.Unlock()
	if vk, ok := mediaVK[name]; ok {
		pressCombo([]uintptr{vk})
		return nil
	}
	if vks, ok := potKeys[name]; ok {
		if err := focusPotPlayer(); err != nil {
			return err
		}
		pressCombo(vks)
		return nil
	}
	return fmt.Errorf("unknown key %q", name)
}

// --- PotPlayer window handling ---------------------------------------------

func processExe(hwnd windows.HWND) string {
	var pid uint32
	if _, err := windows.GetWindowThreadProcessId(hwnd, &pid); err != nil || pid == 0 {
		return ""
	}
	h, err := windows.OpenProcess(processQueryLimitedInformation, false, pid)
	if err != nil {
		return ""
	}
	defer windows.CloseHandle(h)
	buf := make([]uint16, windows.MAX_PATH)
	size := uint32(len(buf))
	if err := windows.QueryFullProcessImageName(h, 0, &buf[0], &size); err != nil {
		return ""
	}
	return strings.ToLower(filepath.Base(windows.UTF16ToString(buf[:size])))
}

// PotPlayer's executables are PotPlayerMini64.exe / PotPlayerMini.exe
// (and PotPlayer64.exe in some builds): match on the name prefix.
func isPotPlayer(hwnd windows.HWND) bool {
	return hwnd != 0 && strings.HasPrefix(processExe(hwnd), "potplayer")
}

var (
	findMu     sync.Mutex
	foundPot   windows.HWND
	enumCbOnce sync.Once
	enumCb     uintptr
)

func findPotPlayerWindow() windows.HWND {
	findMu.Lock()
	defer findMu.Unlock()
	enumCbOnce.Do(func() {
		enumCb = syscall.NewCallback(func(hwnd windows.HWND, _ uintptr) uintptr {
			if !windows.IsWindowVisible(hwnd) {
				return 1
			}
			owner, _, _ := procGetWindow.Call(uintptr(hwnd), gwOwner)
			if owner != 0 {
				return 1
			}
			if n, _, _ := procGetWindowTextLengthW.Call(uintptr(hwnd)); n == 0 {
				return 1
			}
			if isPotPlayer(hwnd) {
				foundPot = hwnd
				return 0 // stop
			}
			return 1
		})
	})
	foundPot = 0
	_ = windows.EnumWindows(enumCb, unsafe.Pointer(nil))
	return foundPot
}

func focusPotPlayer() error {
	// AttachThreadInput below needs every call here on one OS thread (the
	// first user32 call gives that thread the message queue it requires).
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()
	fg := windows.GetForegroundWindow()
	if isPotPlayer(fg) {
		return nil
	}
	h := findPotPlayerWindow()
	if h == 0 {
		return &userError{"PotPlayer is not open on the PC"}
	}
	if iconic, _, _ := procIsIconic.Call(uintptr(h)); iconic != 0 {
		procShowWindow.Call(uintptr(h), swRestore)
	}
	// Windows only lets a program bring another window to the front in some
	// cases; sharing the input state with the current foreground window is
	// the usual way to be allowed to.
	cur := windows.GetCurrentThreadId()
	var fgTid uint32
	if fg != 0 {
		fgTid, _ = windows.GetWindowThreadProcessId(fg, nil)
	}
	attached := false
	if fgTid != 0 && fgTid != cur {
		r, _, _ := procAttachThreadInput.Call(uintptr(cur), uintptr(fgTid), 1)
		attached = r != 0
	}
	procBringWindowToTop.Call(uintptr(h))
	procSetForegroundWindow.Call(uintptr(h))
	if attached {
		procAttachThreadInput.Call(uintptr(cur), uintptr(fgTid), 0)
	}
	for i := 0; i < 10; i++ {
		time.Sleep(30 * time.Millisecond)
		if isPotPlayer(windows.GetForegroundWindow()) {
			time.Sleep(50 * time.Millisecond) // let it take keyboard focus
			return nil
		}
	}
	return &userError{"Could not bring PotPlayer to the front: click on its window on the PC once"}
}
