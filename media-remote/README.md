# Media Remote

Media Remote turns an Android phone into a remote control for a Windows PC over the home Wi-Fi. The phone sends the standard multimedia keys (play/pause, next, previous, stop, volume up, volume down, mute), so it works with any player that reacts to the media keys of a keyboard, such as Spotify, foobar2000 and PotPlayer. It also has a PotPlayer section: jumps of 10 and 30 seconds back and forward, full screen (the Enter key), Alt+H to show or hide subtitles, and the comma and dot keys for subtitle sync. The jumps use PotPlayer's window-message interface (ask for the current time, then set the new one), so they are exact, do not depend on PotPlayer's key settings and work even when PotPlayer is behind other windows. This interface is not officially documented; if PotPlayer does not answer it, the program falls back to PotPlayer's default keys (Left/Right twice for 10 seconds, Ctrl+Left/Right for 30 seconds). Full screen and the subtitle keys are ordinary keystrokes, so the PC program sends them only when a PotPlayer window is in front: if PotPlayer is open behind other windows it is brought to the front first, and if it is not open the phone shows "PotPlayer is not open on the PC" instead of typing into another program.

![The phone app](screenshot-phone.png)

The ready-made files are in `release/`. `MediaRemote-PC.exe` goes on the PC and `MediaRemote.apk` goes on the phone.

## Setting it up

On the PC, put `MediaRemote-PC.exe` in a folder of your choice and double-click it. Because the file is not signed, Windows SmartScreen may say "Windows protected your PC": click "More info" and then "Run anyway". On the first start a window shows a 4-digit PIN, and Windows Firewall asks whether to allow the program on the network: allow it, otherwise the phone cannot reach it. If your Wi-Fi is set as a "Public" network in Windows, tick that box too, or change the network to "Private" in Windows settings. After that the program lives in the notification area next to the clock (click the ^ arrow if you don't see it). Its menu shows the PIN, the PC name and its IP address, and has a "Start with Windows" option.

On the phone, copy `MediaRemote.apk` to the phone (or download it from GitHub on the phone) and open it. Android will ask to allow installing apps from that source (the file manager or the browser), which is needed for any app that does not come from the Play Store. Open Media Remote: it searches the network, shows your PC, and asks for the PIN once. From then on it reconnects on its own, and if the PC gets a new IP address after a reboot it finds it again by name.

While the app is open, the phone's own volume buttons change the PC volume; a checkbox at the bottom turns this off. The volume and subtitle-sync tiles repeat while you hold them.

From version 1.2 the main controls are also on the lock screen and in the notification shade, so the phone does not need to be unlocked: play/pause, previous, next, and back or forward 10 seconds (the 10-second jumps act on PotPlayer). They work like the controls of a music app: Android shows them for Media Remote's "media session", which the app keeps alive with a small foreground service as long as the option "Controls on the lock screen and in the notifications" is ticked (it is on by default and appears once the phone is connected to the PC). On Android 13 and newer the app asks once for permission to show notifications; Android documents media-session notifications as exempt from that permission, so the controls should appear either way. The line under the title shows the state, for example "Can't reach PC" or "PotPlayer is not open on the PC". Android's lock-screen player has room for five buttons only, so from version 1.3 tapping the player opens the full remote (all buttons, volume included) over the lock screen, still without unlocking: that screen is marked "show when locked", which is the condition Android's lock screen checks before opening an app without asking to unlock. Settings and pairing stay in the normal app screen, which needs the phone unlocked. The phone's volume buttons are also connected to the PC volume through the media session, but whether Android sends them there while the phone is locked depends on the phone and its Android version.

## iPhone and other devices

There is no iPhone app: an iPhone app can only be built on a Mac with Xcode and installed with Apple's signing. Instead, the PC program (from version 1.2) also serves the same remote as a web page. On the iPhone, open Safari at the address shown in the tray menu ("iPhone / browser: http://...:47914"), type the PIN once, then use Share, "Add to Home Screen" to get an icon that opens it like an app. It works the same in any browser on the home network. A web page cannot put controls on the iPhone lock screen.

![The web remote](screenshot-web.png)

## Player settings

The media keys reach the player that Windows chooses to send them to. Spotify reacts to them without any setting. In foobar2000 and PotPlayer, media key support is a preference that can be switched off: in PotPlayer it is in Preferences (F5), where there are options for multimedia keyboard support and for the Windows media transport controls, and in foobar2000 the multimedia keys can also be bound as global hotkeys under Preferences, Keyboard Shortcuts. If two players are open at the same time, Windows decides which one gets the keys, usually the one that played last.

## How it works

The PC program (`pc-server/`, written in Go) listens on TCP port 47914 for commands and on UDP port 47913 for the phone's "is anyone there?" broadcast. Every command carries the PIN; after 5 wrong PINs from the same address that address is locked out for 5 minutes. The PIN and a log file are kept in `%AppData%\MediaRemote` (the tray menu has "Open settings folder"); deleting `config.json` there makes the program create a new PIN at the next start. Media keys are pressed with the Windows `keybd_event` function, exactly as a multimedia keyboard would.

The Android app (`android/`, plain Java without external libraries) needs Android 6.0 or newer.

## Building from source

The PC program cross-compiles from any system with Go 1.26:

```
cd pc-server
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -ldflags "-s -w -H windowsgui" -o ../release/MediaRemote-PC.exe .
go test ./...
```

Built on Linux or macOS without `GOOS=windows`, it runs in a terminal and only logs the keys, which is useful for testing the phone app.

The APK is built without Gradle, with the Android tools from Ubuntu's archive, against the Android 14 framework jar that Google's Robolectric project publishes on Maven Central (`build.sh` downloads it once, about 130 MB, to `~/.mediaremote/android-34.jar`):

```
sudo apt-get install aapt dalvik-exchange zipalign apksigner
android/build.sh
```

The signing key is created the first time in `~/.mediaremote/release.jks` and is not in this repository. An APK signed with a different key cannot be installed over the old one, so after a rebuild on another machine the old app has to be uninstalled first (it only loses the saved PC and PIN).

## What was tested

The network protocol, PIN check, lockout and discovery were tested against the PC program built for Linux. The Android app was run under Robolectric (Android 15 runtime): first-start search, wrong and right PIN, all fifteen buttons, the phone volume key, the "PotPlayer is not open" message and automatic reconnection were exercised against that same program. For the lock-screen controls, the test checked that the service runs in the foreground with a media notification visible on the lock screen, and that its notification buttons (used up to Android 12), its media-session callbacks (used from Android 13) and its volume handler all reach the PC; how each phone's lock screen actually draws these controls could not be seen in the simulator. The lock-screen remote was checked for the "show when locked" flag that Android's lock screen looks for, and its buttons and volume keys were exercised. The web remote was driven in a phone-sized Chromium window (wrong and right PIN, all buttons, held volume, PIN remembered); it has not been tried in Safari on a real iPhone. The Windows-specific parts (the media keys, the PotPlayer seek messages, bringing PotPlayer to the front, the tray icon and the firewall prompt) compile and pass `go vet`, but they have not been run on a real Windows PC yet.
