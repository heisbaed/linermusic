# Cine music development and release policy

- The owner requires a private Cine music Lab testing workflow. Do not publish APK releases, deploy the website/dashboard, or change public update feeds until the owner explicitly approves a tested Lab candidate.
- Mobile and TV remain distinct production applications. Lab uses `-PcineLab=true`, package `com.heisbaed.cinemusic.lab`, and a clear Lab name; it must not replace the normal app.
- Use `scripts/build-lab.ps1` for private builds. Keep Lab APKs in `.device-test/lab`, outside public hosting and release assets.
- Keep Lab analytics disabled and its cloud library, playback connections, storage and update behavior separate from production. Account authentication uses the configured service; never simulate login.
- Do not commit native API keys, signing secrets, authentication tokens, device logs or local configuration. `android/dj-firebase.local.json` remains ignored.
- Record actual phone checks and remaining issues honestly in `PROGRESS.md`; a successful build does not establish correct playback, narration or visual layout.
