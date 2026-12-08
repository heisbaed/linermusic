# Cine Music Mobile 0.1.21

Repairs phone playback when cloud device coordination is unavailable.

- Open completed downloads locally without waiting for account-token refresh or a cloud playback-device lease.
- Keep local controls usable, recover locally from device-service failures, and stop stale remote commands from replacing newer phone playback.
- Keep saved files intact when a local entry cannot be opened; do not silently stream a replacement.
- Avoid automatic radio additions, remote cover fetches and future stream warm-up during saved-song playback.
- Reserve time for the independent audio-source fallback when the first client is slow.

Install this mobile APK over the existing mobile app. Do not uninstall first if you want to retain your encrypted downloads. The package and signing identity are retained. This native repair requires an APK update.

Validation: 25 desktop regression assertions passed using the actual routing/resolver source with local Android/network adapters; production build passed using cached dependencies. An authorized live source check returned HTTP 206 and a valid 4 KB audio-container sample. Full songs, real phone audio and existing phone downloads were not tested because the phone was unavailable. Source availability can vary by recording and connection.

Android TV remains on 0.1.20; its download and update feed are unchanged.
