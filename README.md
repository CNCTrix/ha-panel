# Fire TV apps: Camera Wall and HA Panel

Two small Android TV apps for Amazon Fire TV sticks in one Gradle project.

| Module | App label | What it does |
| --- | --- | --- |
| `camera-wall` | Camera Wall | Full-screen grid of live camera feeds from the EseeCloud NVR (1, 2, 4 or 6 cells) |
| `ha-panel` | HA Panel | Full-screen WebView for a Home Assistant dashboard |

Both apps use Kotlin and AndroidX only. They have no Google Play services, no Firebase, no Google
login, no ads, no analytics and no background services. Each app stores its settings in private
app storage (`SharedPreferences`, `MODE_PRIVATE`, `allowBackup=false`).

- Minimum Android: 6.0 (API 23)
- Compile / target: API 36 (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.20, JDK 17)
- Launcher: one launcher activity per app with `MAIN` + `LEANBACK_LAUNCHER` (and `LAUNCHER`), so the
  app shows in the Fire TV Apps row and Alexa can open it by name.
- Stream player: AndroidX Media3 (ExoPlayer) 1.11.2, HLS first, RTSP as an option.

## Repository layout

```
settings.gradle.kts          one Gradle project, modules :camera-wall and :ha-panel
build.gradle.kts             plugin versions
camera-wall/                 Camera Wall app module
ha-panel/                    HA Panel app module
dist/                        ready-to-install debug APKs (not tracked by git)
```

## Build the debug APKs

You need JDK 17 and an Android SDK with platform 36 and build-tools 35.0.0.
Set `JAVA_HOME` and `ANDROID_HOME` (or create `local.properties` with `sdk.dir=...`).

```
./gradlew assembleDebug
```

Outputs:

- `camera-wall/build/outputs/apk/debug/camera-wall-debug.apk`
- `ha-panel/build/outputs/apk/debug/ha-panel-debug.apk`

Copies of the built APKs are in `dist/`:

- `dist/camera-wall-debug.apk`
- `dist/ha-panel-debug.apk`

No store upload and no release signing is configured.

## Install on Fire TV with ADB

Do this on a computer that is on the same network as the Fire TV stick. The steps only install the
apps. They do not change the Fire TV home screen, the launcher or any system setting.

### 1. Enable Developer Options and ADB debugging on the Fire TV

1. On the Fire TV remote, open **Settings → My Fire TV → About**.
2. Highlight the device name (for example **Fire TV Stick**) and press OK 7 times. A message says
   that Developer Options are enabled.
3. Go back to **Settings → My Fire TV → Developer Options**.
4. Turn **ADB debugging** ON.
5. Optional: turn **Apps from Unknown Sources** ON if your Fire OS version asks for it when
   installing over ADB.
6. Find the Fire TV IP address: **Settings → My Fire TV → About → Network** (or
   **Settings → Network → About**). It looks like `192.168.1.50`.

### 2. Connect and install

Install the Android platform tools (`adb`) on the computer, then run:

```
adb connect <fire-tv-ip>:5555
adb devices
adb install -r dist/camera-wall-debug.apk
adb install -r dist/ha-panel-debug.apk
```

`adb devices` must list `<fire-tv-ip>:5555` with state `device` before you install. If the Fire TV
shows an "Allow ADB debugging?" dialog, choose **Always allow** and press OK.

The apps appear in the Fire TV **Apps** row as **Camera Wall** and **HA Panel**.

Useful follow-up commands (optional):

```
adb disconnect <fire-tv-ip>:5555                # close the ADB connection when you are done
adb logcat -s AndroidRuntime:E                # show app crash messages only
```

The debug APKs are debuggable. You can read the private settings files for troubleshooting with:

```
adb shell run-as com.firetv.camerawall cat shared_prefs/camera_wall_settings.xml
adb shell run-as com.firetv.hapanel cat shared_prefs/ha_panel_settings.xml
```

These commands print the stored token on your computer screen. Do not share that output.

## Camera Wall

### First start and Settings

1. Open **Camera Wall**. With no feeds it shows a message and a **Settings** button in the top-right
   corner.
2. Press OK on **Settings**, or hold OK, to open the settings screen.
3. Set the grid size (1, 2, 4 or 6 cameras), the stream type (HLS or RTSP) and the camera list.
4. Press **Test connection** to check each URL. The result shows OK or the error for each camera.
5. Press **Save**. The grid starts playing.

The camera list is a simple list, one camera per line:

```
Front gate | http://nvr-host:port/live/ch0.m3u8
Driveway | http://nvr-host:port/live/ch1.m3u8
Back yard | rtsp://user:pass@nvr-host:554/Streaming/Channels/301
```

- Lines that start with `#` are ignored.
- A line without `|` uses the whole line as the URL and names the camera `Camera N`.
- JSON is also accepted: `[{"name":"Front gate","url":"http://..."}]`.
- Only `http://`, `https://`, `rtsp://` and `rtsps://` URLs are accepted.
- No NVR address is built into the app. Get the exact EseeCloud stream URLs from your NVR (HLS
  `.m3u8` links, or the NVR RTSP URL format with channel and substream).

### Playback behavior

- HLS is the default. RTSP is selected in Settings, and any URL that starts with `rtsp://` or
  `rtsps://` always uses RTSP.
- RTSP is forced over RTP/TCP (better for Wi-Fi and NAT). Media3 RTSP plays H.264/AAC streams.
  H.265 RTSP streams usually fail on Fire TV; use the NVR H.264 substream or HLS for those.
- Each feed is muted. There is no audio output and no on-screen player control bar.
- The camera name is shown under each feed. Empty cells show "Empty slot".
- If a feed drops or ends, that feed reconnects automatically (2 s after the stream ends, 5 s after
  an error).
- Without a network, the grid shows "No network – retrying" on each feed and a banner on top. It
  retries every 5 s and reconnects all feeds as soon as the network is back.
- The screen stays on while the grid is open. Playback pauses when the app goes to the background.
- On the grid, Back does not close the app on the first press: it shows "Press Back again to exit".
  A second Back within 2 s closes the app.

### Stream type in Settings

| Setting | URL scheme | Player used |
| --- | --- | --- |
| HLS | http:// or https:// | Media3 HLS |
| RTSP | rtsp:// or rtsps:// | Media3 RTSP (RTP over TCP) |
| RTSP | http:// or https:// | Media3 RTSP (setting wins) |
| HLS | rtsp:// or rtsps:// | Media3 RTSP (scheme wins) |

## HA Panel

### First start and Settings

1. Open **HA Panel**. With no URL it shows a setup message.
2. Open Settings with a **long-press on the remote Back button** (hold for about 0.7 s), or press
   the small **Settings** button in the top-right corner (also reachable for touch or mouse input).
3. Enter the dashboard URL, for example `http://192.168.1.141:8123/lovelace/0` (plain
   `192.168.1.141:8123/...` also works; `http://` is added).
4. Enter a long-lived access token. Create it in Home Assistant: click your user name →
   **Security** → **Long-Lived Access Tokens** → **Create Token**.
5. Press **Test connection**. With a token, the app calls `<origin>/api/` with the Bearer header
   and reports OK, or "token was rejected" on HTTP 401/403. Without a token it checks the dashboard
   URL only.
6. Press **Save**. The dashboard loads.

The app connects only to the URL you enter. It does not touch the NAS disks.

### How the token is used

- URL and token are stored only in the app's private `SharedPreferences` file
  (`ha_panel_settings`, `MODE_PRIVATE`, backup disabled). They are not in code or git. The token is
  never written to logcat.
- Home Assistant keeps browser login tokens in WebView `localStorage` under `hassTokens`. After the
  page loads, the app writes the long-lived token into that entry and reloads once, so the
  dashboard opens without the login page. The token is sent as a Bearer header, not in the URL.
- If Home Assistant rejects the token, the normal HA login page stays in the WebView. You can log
  in there by hand.
- The page is loaded from the configured URL only. TLS certificate errors are blocked.

### Behavior

- Full-screen WebView. Status bar and navigation bars are hidden. The screen stays on.
- Long-press Back opens Settings. The small Settings button in the top-right corner also opens
  Settings: with the remote, move to the top of the page and press Up to focus it, then press OK.
  Press Down to move focus back into the page. Short Back goes back in page history when possible;
  otherwise it shows "Press Back again to exit" and a second Back within 2 s closes the app. The
  Back button does not close the app by accident.
- When the network drops, an overlay says "No network. Retrying every 5 s…". The app checks every
  5 s and reloads the dashboard as soon as the network is back. A page load error also retries
  every 5 s.
- Returning from Settings, Home, or the Fire TV screensaver reloads the dashboard.

## Voice control (Alexa)

Fire TV voice control can only open an app by name. The apps declare `LEANBACK_LAUNCHER` with the
labels **Camera Wall** and **HA Panel**, so Fire TV can match:

- "Alexa, open Camera Wall"
- "Alexa, open HA Panel"

No custom voice commands or Alexa skills are built into the apps. If Alexa does not find an app on
your Fire OS version, open it from the Apps row.

## Test checklist

Run this on the Fire TV after the ADB install. Both apps are debug builds.

1. **Apps row**: Camera Wall and HA Panel appear in the Fire TV Apps row with their icons and
   banners. Each app starts from the Apps row and shows its full-screen screen.
2. **D-pad focus**:
   - Camera Wall: focus is on the Settings button (orange highlight). OK opens Settings. In Settings,
     the D-pad moves between grid size buttons, stream type buttons, the camera text box, Save and
     Test connection. Every focused item is easy to see.
   - HA Panel: long-press Back opens Settings. With the remote, go to the top of the dashboard and
     press Up to focus the corner Settings button, then OK. In Settings, the D-pad moves between
     the URL box, the token box, Save and Test connection.
3. **Settings storage**: save a URL/token and a camera list, close both apps (Back twice), open them
   again. The settings are still there. `adb logcat` shows no token.
4. **Test connection**: a good URL reports OK. A wrong host or port reports an error (for example
   connection refused or timeout). A wrong HA token reports HTTP 401.
5. **Camera Wall feed**: with a valid HLS URL, the feed plays and the camera name shows under it.
   Try grid sizes 1, 2, 4 and 6. Optional: switch to RTSP and test an `rtsp://` URL; record if the
   NVR test passes.
6. **HA Panel dashboard**: with a valid URL and token, the dashboard opens without the login page.
   D-pad navigation works inside the dashboard. If the login page shows, check the token.
7. **Back button**: one Back on the Camera Wall grid shows "Press Back again to exit" and does not
   close the app. One Back in HA Panel (on the first page) shows the same message. Back in Settings
   only closes Settings.
8. **Held Back key**:
   - HA Panel: hold Back on the dashboard for about 1 s. Settings opens once. Press Back to return
     to the dashboard. Hold Back again for about 1 s and keep holding it. Settings does not
     reopen while you hold, and a short Back still works as usual after you release.
   - Camera Wall: hold Back on the grid for 3 s and release. The grid shows "Press Back again to
     exit" once and the app stays open. A held Back counts as one press. Open Settings and press
     Back to return. One Back on the grid shows the message again and does not close the app.
9. **Network loss**: disconnect the Fire TV network (or turn off the Wi-Fi router for 15 s). Both
   apps show the no-network message and do not crash. Reconnect the network. Camera feeds reconnect
   and the HA dashboard reloads within about 5 s.
10. **Stream drop**: block or restart one camera stream on the NVR. Only that feed shows
   "Reconnecting in 5 s" and it resumes on its own.
11. **Screen stays on**: leave each app open for 10 minutes without input. The Fire TV screensaver
    does not start.
12. **Alexa**: say "Alexa, open Camera Wall" and "Alexa, open HA Panel". Each app starts, or comes
    to the front if it is already open.

## Known limits

- Camera Wall does not discover cameras. Enter the stream URLs from the NVR.
- Media3 RTSP does not support every NVR codec. Keep the RTSP option for cameras that stream H.264.
- 6 feeds decode at the same time. On older Fire TV sticks, use the NVR substream (lower
  resolution) for the grid.
- HA Panel token sign-in relies on Home Assistant's `localStorage` key `hassTokens`. A future Home
  Assistant frontend change could require a manual login in the WebView.
- Text entry uses the Fire TV on-screen keyboard. The settings screens also work with a mouse or a
  USB keyboard.
- The debug APKs are signed with the Android debug key. They are for sideloading, not for stores.
