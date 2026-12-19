<img src="assets/fin.svg" alt="Quietfin" width="88">

# Quietfin

An early local-first browser for Windows, macOS and Android. No Quietfin accounts, sync service, analytics SDK or crash uploader. Not audited for zero background traffic. Use a test profile, not sensitive accounts.

## Run locally

- Desktop: Node 24, `npm ci`, `npm run check`, `npm start`. Use Ctrl/Cmd + L, T, W, R, D or H for address, new tab, close, reload, bookmark and history. `npm run pack` produces a portable bundle for the current OS in `out/`. Package on the target OS for native icons and signing.
- macOS test app: Quit Quietfin and run `node scripts/build-local-mac.js` with Node 24. It builds and verifies a local app before replacing `~/Downloads/Quietfin.app`. It does not touch the browser profile. This app is ad-hoc signed for local testing, not distribution.
- Desktop tabs: Switch between horizontal and vertical tabs with the sidebar icon. Right-click a tab to split side by side or top and bottom, move it, or merge groups. Drag tabs to reorder them or drop them onto tabs in the other group. Drag the divider to resize, or focus it and use the arrow keys. The address bar follows the active group. The layout, pinned tabs and mute settings are saved with the personal profile. Ctrl/Cmd+Shift+T reopens a closed page; the last 20 closed URLs are kept in memory until lock or history clearing.
- Desktop actions: **☰ → Settings** (Cmd/Ctrl + comma) controls the search engine, theme, tab layout and optional PIN. Settings, Saved, History, All tabs, Installed web apps and bookmark export share one Quietfin tab, separate from websites. Middle-click a tab to close it. Guest browsing is available from **☰** or the PIN screen.
- Vertical tabs: Unpin the sidebar to show just site icons. Hover briefly or focus a tab with the keyboard to expand the rail over the page without resizing it. Pin the sidebar to reserve space for it. This preference is independent of pinned tabs.
- Desktop downloads: Use the toolbar arrow, **☰ → Downloads**, or Cmd/Ctrl+J. Track progress, pause, resume, cancel or reveal a completed file. The personal profile retains up to 100 finished transfer records, including local paths for completed files. Clearing records does not delete files. Transfers may continue while locked; their progress and history are hidden until unlock. Guest mode cannot download.
- Desktop web apps: Use the install icon next to the bookmark star on an HTTPS page or right-click the tab. Quietfin reads the manifest on request, including cross-origin manifests allowed by CORS, and requires a same-origin launch URL. Without a usable manifest it offers to save the page without query parameters or fragments. Confirm to launch a separate Quietfin window. The icon changes to **Open** for installed apps. Manage them under **☰ → Installed web apps**. Windows share normal site storage and close when Quietfin locks. This is a Quietfin profile install, not an operating-system app or Chrome's native install prompt. Removal does not reset site data.
- Desktop picture-in-picture: Start playback and right-click the tab or page for **Picture-in-picture** (画中画). This works for compatible HTML videos in the page itself; embedded players and sites that disallow picture-in-picture may not work.
- Android: JDK 17, Android SDK platform 36 and build tools 36.0.0. Set `ANDROID_HOME`, run `./gradlew :android:assembleDebug`, then `adb install -r android/build/outputs/apk/debug/android-debug.apk`. Android 9+; keep system WebView current. Tap the tab count to manage tabs, or ⋮ for bookmarks, history and protection.
- Video: open a standard HTML video fullscreen. Double-tap the outer 30% to skip 15 seconds on supported players. Android requests orientation based on media dimensions. Embedded players, live streams, DRM and OS rotation policies can limit this.

## Desktop keyboard navigation

Click a tab or press Cmd/Ctrl+L or Alt+D to select the address. A second click places the caret. Escape restores the current address. Use F6 or Shift+F6 to cycle among the tabs, address and content. In the tab strip, use Left/Right (Up/Down in vertical mode), Home or End to move focus, Enter/Space to activate, Delete to close, and Shift+F10 to open the tab menu. Ctrl+Tab and Ctrl+Shift+Tab switch tabs directly. Cmd/Ctrl+1–8 selects a tab by position; Cmd/Ctrl+9 selects the last tab.

## Inspect web pages

- **Windows and macOS:** Unlock a test profile, open a page and right-click **Inspect element**, or press F12 (Ctrl+Shift+I on Windows, Cmd+Option+I on macOS). Locking the profile closes its tabs and inspectors.
- **Android:** In an unlocked test profile, choose **⋯ → Enable WebView inspection** and confirm. Connect to a trusted computer with USB debugging enabled and authorize it on your device. In desktop Chrome, open `chrome://inspect/#devices` and select **Inspect**. An authorized ADB computer can read and modify all open WebViews while inspection is enabled. Turn it off from the same menu; it also turns off when the app locks or is backgrounded.

Inspection is available in all build variants, but not in Guest mode or for the desktop browser controls.

## Privacy boundary

Desktop tabs may request site-declared icons from other HTTPS hosts without credentials or a referrer. Quietfin stores the rendered icon with page metadata. Downloaded files are outside the library, including when a PIN is enabled.

Optional **Forgot PIN?** hints are off by default. Check the hint option when setting or successfully entering the PIN. Only the first and last digits are stored outside the encrypted library; anyone at the lock screen can reveal them. No length or middle digits are displayed. Uncheck and unlock to remove the hint. A hint cannot reset a forgotten PIN.

Typed searches go to your selected search engine (DuckDuckGo by default) on submission. Restored tabs load their sites. Websites, downloads, OS diagnostics, WebView and Chromium security services have their own network behavior. The app does not offer anonymity or site tracker blocking. No automatic browser updates: install new builds promptly.

New desktop profiles open without a PIN. **With protection off, the library is stored unencrypted and the desktop app does not automatically lock.** Enable a 6–12 digit PIN in Settings to encrypt it and lock on minimize, exit or screen lock. Switching focus alone does not lock the app. Existing protected profiles still require their PIN; disabling protection requires the current PIN. Older protected profiles require their previous password once. There is no recovery. Android still requires a PIN and locks on pause. Locking closes web views and site popups, so unsaved forms may be lost. The PIN encrypts Quietfin's own library, not engine storage, downloads or old copies. Use Saved / Bookmarks → Export JSON to copy titles and URLs; copied content leaves the app and may remain in clipboard history.

Guest mode does not open the personal library or support downloads, saving or export. Desktop uses a temporary memory partition. Android uses a separate WebView process and data directory with cookies, DOM storage and caching disabled. Sites requiring storage may fail. This is not a guarantee against forensic recovery or network tracking.

See [acceptance](docs/acceptance.md) before distribution. Production signing and notarization require the maintainer's identities.

## Release

Only dispatch **Draft release** from `main` after local checks, with a new `vX.Y.Z` tag matching the package version. Pushes and pull requests never schedule builds. The draft contains a Windows ZIP, a test-signed non-debuggable Android preview and checksums. macOS previews are built locally, not by the release pipeline. These are private test assets, not production packages. Each hosted Android runner uses an ephemeral key: do not install over an existing profile signed by a different key or uninstall to force an update. Use `./gradlew :android:assemblePreview` on the same workstation for upgrade-compatible local tests. Release APKs still require the maintained signing identity. Never upload keys or debug profiles.

Build distribution Mac packages on a Mac with the Developer ID Application identity in Keychain. Set `QUIETFIN_MAC_IDENTITY` and `QUIETFIN_NOTARY_PROFILE` (the name of a configured notarytool Keychain profile), run `npm run pack -- darwin arm64` and repeat for `x64`. Verify each app with `codesign --verify --deep --strict`, `xcrun stapler validate` and `spctl --assess --type execute` before archiving with `ditto -c -k --keepParent`. Do not distribute ad-hoc builds. Replace all test assets with approved production packages and regenerate checksums before publishing.

Android controls follow the Android Developers guides to [search](https://developer.android.com/develop/ui/compose/components/search-bar), [bottom sheets](https://developer.android.com/develop/ui/compose/components/bottom-sheets) and [immersive video](https://developer.android.com/develop/ui/views/layout/immersive). For sites with incompatible mobile markup, use **••• → Request desktop site** for this tab. This changes the requested site layout, not engine capabilities. Third-party cookies and mixed content remain blocked.
