<img src="assets/fin.svg" alt="Quietfin" width="88">

# Quietfin

An early local-first browser for Windows, macOS and Android. No Quietfin accounts, sync service, analytics SDK or crash uploader. Not audited for zero background traffic. Use a test profile, not sensitive accounts.

## Run locally

- Desktop: Node 24, `npm ci`, `npm run check`, `npm start`. Use Ctrl/Cmd + L, T, W, R, D or H for address, new tab, close, reload, bookmark and history. Use **Protect** to set a password. `npm run pack` produces a portable bundle for the current OS in `out/`. Package on the target OS for native icons and signing.
- Android: JDK 17, Android SDK platform 36 and build tools 36.0.0. Set `ANDROID_HOME`, run `./gradlew :android:assembleDebug`, then `adb install -r android/build/outputs/apk/debug/android-debug.apk`. Android 9+; keep system WebView current. Tap the tab count to manage tabs, or ⋮ for bookmarks, history and protection.
- Video: open a standard HTML video fullscreen. Double-tap the outer 30% to skip 15 seconds on supported players. Android requests orientation based on media dimensions. Embedded players, live streams, DRM and OS rotation policies can limit this.

## Privacy boundary

Typed searches go to DuckDuckGo on submission. Restored tabs load their sites. Websites, downloads, OS diagnostics, WebView and Chromium security services have their own network behavior. The app does not offer anonymity or site tracker blocking. No automatic browser updates: install new builds promptly.

The optional password protects **Quietfin's own bookmarks, tab URLs and history**, not the entire engine profile. AES-GCM records use scrypt on desktop or PBKDF2-HMAC-SHA256 on Android. Cookie lifetimes are controlled by websites and engines. Cache, cookies, downloads, prior unencrypted copies and OS backups may remain accessible. Lock manually or after one minute away (Android checks on resume). There is no password recovery. Clearing the history list does not clear site storage.

See [acceptance](docs/acceptance.md) before distribution. Production signing and notarization require the maintainer's identities.

## Release

Only dispatch **Draft release** from `main` after local checks, with a new `vX.Y.Z` tag matching the package version. Pushes and pull requests never schedule builds. The workflow creates a private draft with portable desktop ZIPs, an unsigned release APK and SHA-256 checksums. Sign the APK offline with the maintained Android identity, sign/notarize desktop builds, replace draft assets and regenerate checksums before publishing. Never upload keys or debug profiles.
