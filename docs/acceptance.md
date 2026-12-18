# Release gates

Record build revision, OS, architecture and engine version. A successful package build is not a device pass.

1. Launch a fresh profile offline. Check toolbar, tab overflow, keyboard and touch. Navigate to a controlled page, use back/forward, bookmark, download, close and restart. Verify local state and persistent cookies. Remove the bookmark and clear history. Confirm invalid TLS is rejected.
2. Protect the library, lock and restart. Try wrong and correct passwords. Check app switching after 60 seconds, external links on Android, screenshots, session restore and locked page visibility. Inspect app-owned storage for plaintext test URLs. Engine data is out of scope for library encryption.
3. Check horizontal, vertical, square and live media on Android and desktop. Verify seek boundaries, a single 15-second jump per gesture, center controls, unsupported players and exit orientation. Test an embedded player separately.
4. On each production build, record DNS and connections for empty first launch, idle for 30 minutes, typing without submission, local bookmark changes, forced termination and restart. Separately trace a controlled website and restored tabs. Investigate every unexplained request. Do not claim zero reporting based on source inspection alone.
5. Check Windows x64, Apple silicon, Intel Mac and an Android device. Verify signatures, upgrade over the previous version and re-run after every engine update. Keep captures, profiles and credentials outside Git. Do not publish a stable release with unresolved gates.
