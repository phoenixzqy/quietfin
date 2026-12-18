# Working on Quietfin

Read README.md and docs/acceptance.md first. Keep changes scoped. Use English for code, docs and commits.

- `desktop/main.js` owns window isolation, sessions and navigation. `preload.js` is only for trusted chrome. `core.js` handles addresses and authenticated storage. Never pass privileged bridges into website views or inject untrusted HTML into chrome.
- `android/src/main/java/app/quietfin/` owns WebView lifecycle and the library. `shared/video.js` is shipped unchanged on both platforms. No JavaScript-to-native interfaces on arbitrary websites.
- No analytics, reporting SDKs, remote UI assets, automated search suggestions, secrets, local profiles or signing keys. Never disable the sandbox, certificate checks or authentication to get a build passing.
- Run `npm ci && npm run check` and `./gradlew :android:assembleDebug :android:assembleRelease` locally. Follow the manual gates for affected platforms. Report exact checks, gaps and changed privacy boundaries. Never dispatch a release for validation.
- Regenerate icons from `assets/fin.svg` using `uv run --no-project --with pillow --with cairosvg scripts/icons.py`. Commit generated icon formats together.
