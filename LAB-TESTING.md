# Cine music Lab

The public Mobile and TV apps remain at 0.1.19. No further public release, hosting deployment or update-feed change is authorized until Osborne approves a tested Lab candidate.

Lab installs beside the normal app as **Cine music Lab**, package `com.heisbaed.cinemusic.lab`. Its app storage, encrypted downloads, cloud library and Connect sessions are separate. Production analytics and public updater checks are disabled. Sign in normally and choose Lab's initial music preferences. Lab devices discover other Lab devices, so they do not take over playback on the public TV app.

Firebase authentication is real and uses the existing project. Account-level changes such as email/password/deletion affect the signed-in account; use a test account for destructive account testing. The Lab-specific Android app, signing certificate, restricted DJ key and reCAPTCHA App Check configuration are registered. Build inputs remain in ignored native configuration.

Build a private Mobile candidate:

```powershell
.\scripts\build-lab.ps1 -Build 2
```

Build the separate TV candidate for private testing:

```powershell
.\scripts\build-lab.ps1 -Platform tv -Build 2
```

Artifacts are written to `.device-test/lab`. These commands do not install, publish or deploy anything. Install only the intended Lab package on the owner's selected test device.

Current repair: hosted DJ listening view; individual-song candidate retrieval; one asynchronous AI refinement; native introductions between short sets; speech-engine fallback; uncluttered Mobile/TV Home layouts; search input focus regression. See PROGRESS.md for actual checks and unresolved findings. Do not claim these features tested merely because they compile.
