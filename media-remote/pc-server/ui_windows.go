//go:build windows

package main

import (
	_ "embed"
	"fmt"
	"log"
	"os"
	"os/exec"
	"path/filepath"
	"strings"

	"fyne.io/systray"
	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

//go:embed icon.ico
var iconICO []byte

const (
	runKeyPath   = `Software\Microsoft\Windows\CurrentVersion\Run`
	runValueName = "MediaRemote"

	mbOK              = 0x0
	mbIconInformation = 0x40
	mbIconError       = 0x10
	mbSetForeground   = 0x10000
	mbTopmost         = 0x40000
)

func messageBox(title, text string, icon uint32) {
	t, _ := windows.UTF16PtrFromString(title)
	m, _ := windows.UTF16PtrFromString(text)
	_, _ = windows.MessageBox(0, m, t, mbOK|icon|mbSetForeground|mbTopmost)
}

func showFatal(msg string) {
	messageBox("Media Remote", msg, mbIconError)
}

func exePath() string {
	p, err := os.Executable()
	if err != nil {
		return ""
	}
	if r, err := filepath.EvalSymlinks(p); err == nil {
		p = r
	}
	return p
}

func autostartEnabled() bool {
	k, err := registry.OpenKey(registry.CURRENT_USER, runKeyPath, registry.QUERY_VALUE)
	if err != nil {
		return false
	}
	defer k.Close()
	_, _, err = k.GetStringValue(runValueName)
	return err == nil
}

func setAutostart(on bool) error {
	k, _, err := registry.CreateKey(registry.CURRENT_USER, runKeyPath, registry.SET_VALUE|registry.QUERY_VALUE)
	if err != nil {
		return err
	}
	defer k.Close()
	if on {
		return k.SetStringValue(runValueName, `"`+exePath()+`"`)
	}
	err = k.DeleteValue(runValueName)
	if err == registry.ErrNotExist {
		return nil
	}
	return err
}

func runUI(info appInfo) {
	// If autostart is on but the exe was moved, point it at the new place.
	if autostartEnabled() {
		if err := setAutostart(true); err != nil {
			log.Printf("refresh autostart: %v", err)
		}
	}
	if info.firstRun {
		go messageBox("Media Remote", connectionText(info), mbIconInformation)
	}
	systray.Run(func() { onReady(info) }, func() {})
}

func onReady(info appInfo) {
	systray.SetIcon(iconICO)
	systray.SetTitle("Media Remote")
	systray.SetTooltip(fmt.Sprintf("Media Remote - PIN %s", info.pin))

	head := systray.AddMenuItem("Media Remote "+appVersion+" is running", "")
	head.Disable()
	pin := systray.AddMenuItem("PIN: "+info.pin, "Type this PIN on the phone")
	pin.Disable()
	name := systray.AddMenuItem("PC name: "+info.name, "")
	name.Disable()
	if len(info.ips) > 0 {
		ip := systray.AddMenuItem("IP: "+strings.Join(info.ips, ", "), "")
		ip.Disable()
		web := systray.AddMenuItem(fmt.Sprintf("iPhone / browser: http://%s:%d", info.ips[0], httpPort), "Open this address on the phone")
		web.Disable()
	}
	systray.AddSeparator()
	mInfo := systray.AddMenuItem("How to connect the phone...", "")
	mAuto := systray.AddMenuItemCheckbox("Start with Windows", "Start Media Remote when you log in", autostartEnabled())
	mLog := systray.AddMenuItem("Open settings folder", "PIN and log file are kept here")
	systray.AddSeparator()
	mQuit := systray.AddMenuItem("Quit", "Stop Media Remote")

	go func() {
		for {
			select {
			case <-mInfo.ClickedCh:
				go messageBox("Media Remote", connectionText(info), mbIconInformation)
			case <-mAuto.ClickedCh:
				want := !mAuto.Checked()
				if err := setAutostart(want); err != nil {
					log.Printf("set autostart %v: %v", want, err)
					go messageBox("Media Remote", "Could not change the start-up setting:\n"+err.Error(), mbIconError)
					continue
				}
				if want {
					mAuto.Check()
				} else {
					mAuto.Uncheck()
				}
			case <-mLog.ClickedCh:
				_ = exec.Command("explorer.exe", info.dir).Start()
			case <-mQuit.ClickedCh:
				log.Printf("quit from tray")
				systray.Quit()
				return
			}
		}
	}()
}
