# HA Panel

A small Android TV app for Amazon Fire TV sticks. It shows a Home Assistant dashboard in a
full-screen WebView.

- Kotlin and AndroidX only. No Google Play services, no Firebase, no Google login, no ads, no
  analytics, no background services.
- Minimum Android: 6.0 (API 23). Compile / target: API 36 (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.20,
  JDK 17).
- One launcher activity with `MAIN` + `LEANBACK_LAUNCHER` (and `LAUNCHER`), so the app shows in the
  Fire TV Apps row. Fire TV voice control cannot start a sideloaded app. Open the app from the
  Apps row or Favorites.
- URL and long-lived token are stored in private app storage (`SharedPreferences`, `MODE_PRIVATE`,
  `allowBackup=false`). They are not in the code or in git. The token is never written to logcat.

## Repository layout

```
settings.gradle.kts          one Gradle project, module :ha-panel
build.gradle.kts             plugin versions
ha-panel/                    app module (code, layouts, icons, banner)
dist/ha-panel-debug.apk      ready-to-install debug APK
```

## Build the debug APK

You need JDK 17 and an Android SDK with platform 36 and build-tools 35.0.0.
Set `JAVA_HOME` and `ANDROID_HOME` (or create `local.properties` with `sdk.dir=...`).

```
./gradlew assembleDebug
```

Output: `ha-panel/build/outputs/apk/debug/ha-panel-debug.apk`.
A copy is in `dist/ha-panel-debug.apk`. The debug APK is signed with the Android debug key. It is
for sideloading, not for stores.

## Install on Fire TV

Use one of these methods. They only install the app. They do not change the Fire TV home screen,
the launcher or any system setting.

### Method 1: Downloader app (no computer needed)

1. On the Fire TV, open **Settings → My Fire TV → Developer Options**.
2. Turn **Apps from Unknown Sources** ON (on newer Fire OS versions this is under
   **Settings → My Fire TV → Developer Options → Install unknown apps → Downloader**).
3. Open the Amazon Appstore, search for **Downloader** (by AFTVnews), and install it.
4. Open **Downloader**. If it asks for storage permission, allow it.
5. Select the address bar and enter this URL with the on-screen keyboard:

   ```
   https://github.com/CNCTrix/ha-panel/raw/main/dist/ha-panel-debug.apk
   ```

6. Select **Go**. When the download finishes, select **Install**. If Fire TV asks again, allow the
   install from Downloader.
7. Select **Open**. HA Panel is now in the Fire TV **Apps** row.

### Method 2: ADB from a computer

Do this on a computer that is on the same network as the Fire TV stick.

1. On the Fire TV, open **Settings → My Fire TV → About**.
2. Highlight the device name (for example **Fire TV Stick**) and press OK 7 times. A message says
   that Developer Options are enabled.
3. Go back to **Settings → My Fire TV → Developer Options** and turn **ADB debugging** ON.
4. Find the Fire TV IP address: **Settings → My Fire TV → About → Network** (or
   **Settings → Network → About**). It looks like `192.168.1.50`.
5. Install the Android platform tools (`adb`) on the computer, then run:

   ```
   adb connect <fire-tv-ip>:5555
   adb devices
   adb install -r ha-panel-debug.apk
   ```

`adb devices` must list `<fire-tv-ip>:5555` with state `device` before you install. If the Fire TV
shows an "Allow ADB debugging?" dialog, choose **Always allow** and press OK.

Useful follow-up commands (optional):

```
adb disconnect <fire-tv-ip>:5555                # close the ADB connection when you are done
adb logcat -s AndroidRuntime:E                  # show app crash messages only
adb shell run-as com.firetv.hapanel cat shared_prefs/ha_panel_settings.xml
```

The last command prints the stored token on your computer screen. Do not share that output.

## First start and Settings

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

## How the token is used

- URL and token are stored only in the app's private `SharedPreferences` file
  (`ha_panel_settings`, `MODE_PRIVATE`, backup disabled). They are not in code or git. The token is
  never written to logcat.
- Home Assistant keeps browser login tokens in WebView `localStorage` under `hassTokens`. After the
  page loads, the app writes the long-lived token into that entry and reloads once, so the
  dashboard opens without the login page. The token is sent as a Bearer header, not in the URL.
- If Home Assistant rejects the token, the normal HA login page stays in the WebView. You can log
  in there by hand.
- The page is loaded from the configured URL only. TLS certificate errors are blocked.

## Behavior

- Full-screen WebView. Status bar and navigation bars are hidden. The screen stays on.
- Long-press Back opens Settings. The small Settings button in the top-right corner also opens
  Settings: with the remote, move to the top of the page and press Up to focus it, then press OK.
  Press Down to move focus back into the page. Short Back goes back in page history when possible;
  otherwise it shows "Press Back again to exit" and a second Back within 2 s closes the app. The
  Back button does not close the app by accident.
- A held Back opens Settings once. After you return from Settings, holding Back again does not
  reopen Settings while you hold it. A short Back still works after you release.
- When the network drops, an overlay says "No network. Retrying every 5 s…". The app checks every
  5 s and reloads the dashboard as soon as the network is back. A page load error also retries
  every 5 s.
- Returning from Settings, Home, or the Fire TV screensaver reloads the dashboard.

## Voice control (Alexa)

Fire TV voice control cannot open a sideloaded app. This app is not in the Amazon Appstore, so when
you say "Alexa, open HA Panel", Fire TV ignores the installed app and looks for an app with the
same name in the Amazon Appstore. It then opens that Appstore page. The app label is **HA Panel**.
No app name makes voice control start a sideloaded app, and no Fire TV setting changes this. No
custom voice commands or Alexa skills are built into the app.

Open the app with the remote instead:

1. Press **Home**.
2. Go to the **Apps** row (or the **Your Apps** tile) and pick **HA Panel**.
3. To make it faster: highlight **HA Panel** in the Apps row, press the **Menu** button (three
   lines) and choose **Move to Favorites** (or **Move to Front**). On some Fire OS versions, hold
   **OK** and choose **Add to Favorites**. HA Panel then shows in the **Favorites** row on the home
   screen.

Do not use the blue Alexa button to start this app. On Fire TV, the Alexa button can start only
apps from the Amazon Appstore.

## Test checklist

Run this on the Fire TV after the install. The app is a debug build.

1. **Apps row**: HA Panel appears in the Fire TV Apps row with its icon and banner. The app starts
   from the Apps row and shows its full-screen screen.
2. **D-pad focus**: long-press Back opens Settings. With the remote, go to the top of the dashboard
   and press Up to focus the corner Settings button, then OK. In Settings, the D-pad moves between
   the URL box, the token box, Save and Test connection. Every focused item is easy to see.
3. **Settings storage**: save a URL and token, close the app (Back twice), open it again. The
   settings are still there. `adb logcat` shows no token.
4. **Test connection**: a good URL reports OK. A wrong host or port reports an error (for example
   connection refused or timeout). A wrong token reports HTTP 401.
5. **Dashboard**: with a valid URL and token, the dashboard opens without the login page. D-pad
   navigation works inside the dashboard. If the login page shows, check the token.
6. **Network loss**: disconnect the Fire TV network (or turn off the Wi-Fi router for 15 s). The app
   shows the no-network message and does not crash. Reconnect the network. The dashboard reloads
   within about 5 s.
7. **Back button**: one Back on the first page shows "Press Back again to exit" and does not close
   the app. Back in Settings only closes Settings.
8. **Held Back key**: hold Back on the dashboard for about 1 s. Settings opens once. Press Back to
   return to the dashboard. Hold Back again for about 1 s and keep holding it. Settings does not
   reopen while you hold, and a short Back still works as usual after you release.
9. **Screen stays on**: leave the app open for 10 minutes without input. The Fire TV screensaver
   does not start.
10. **Starting the app (not voice)**: press Home, open the Apps row and pick **HA Panel**. The app
    starts. Add it to Favorites from the Apps row menu, then start it from the Favorites row.
    Voice control is not a test item: Fire TV cannot start a sideloaded app by voice. If you say
    "Alexa, open HA Panel", Fire TV opens an Appstore app with that name instead. This is
    expected and is not an app fault.

## Known limits

- Token sign-in relies on Home Assistant's `localStorage` key `hassTokens`. A future Home Assistant
  frontend change could require a manual login in the WebView.
- Text entry uses the Fire TV on-screen keyboard. The settings screen also works with a mouse or a
  USB keyboard.
- The debug APK is signed with the Android debug key. It is for sideloading, not for stores.
