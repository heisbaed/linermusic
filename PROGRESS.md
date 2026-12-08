# 8 December 2026 — Approved production Mobile 0.1.21 published and verified

Owner explicitly approved the tested Lab 24 repair for public rollout. Mobile-only production candidate uses version 0.1.21/code24 and the normal package identity; Android TV stays on 0.1.20. The checked-in offline routing/resolver harness passed 25 assertions again and the production interface/native builds passed using cached dependencies. Publication will use the candidate's measured APK size/hash, with signing identity checked against the previously released 0.1.20 APK. The owner has no phone available; actual device audio, production-vault playback and broad live source coverage remain unverified. Earlier bounded source check read 92,637 response-body bytes and verified one HTTP206/4KB MP4 sample; no additional music testing is planned for release. No claim of universal upstream source availability is made.

Published https://github.com/heisbaed/linermusic/releases/tag/v0.1.21 from source commit 465ae4d9d778786aa6ad084a2b96ae1a31e7f787. GitHub reported the expected 14,724,649-byte APK and SHA-256 927f04930a40036310bfd1331bfcae587d03e497fb41e67c374479e0374cfb39. The normal package com.heisbaed.cinemusic and signing certificate match released 0.1.20; version code increases 23 to 24. Firebase Hosting deployment to project cinemusic-1/site cinemusic succeeded. Live mobile feed exactly matches the APK manifest, download page links/checksum are updated, TV feed is byte-for-byte unchanged, and the Google verification file is retained. No CineVerse changes or deployments occurred. Users must install in place without uninstalling or clearing app data to retain encrypted downloads. Actual phone audio and the reported incident on user devices remain unverified.

---

# 8 December 2026 — Mobile playback repair candidate (private Lab 24)

Owner reports widespread intermittent online playback failures and saved songs failing with selected-device/source errors. Phone is unavailable. Work used installed/cached dependencies; no package installation, cloud build, public release, feed change or deployment occurred. Owner later explicitly authorized a bounded live source check.

Fixed in source: saved/native-marked downloads dispatch directly to local playback without token refresh, cloud presence or ownership claims; local controls/queue stay local; stale remote sessions cannot hold up phone playback; phone device-service failures fall back locally without deleting saved files; late cloud commands/adoption cannot replace a newer saved selection; account identity changes still stop isolated playback; explicit This device selection works offline. Missing or invalid saved entries remain on disk and no longer silently request replacement streams. Saved playback avoids native cover fetch, future stream warm-up and automatic radio/smart additions. Stream client attempts share the existing total deadline so one slow client leaves time for the independent fallback. Source restrictions and privacy checks remain enforced.

Validation: Mobile TypeScript/Vite build and native Gradle --offline assembly passed. A desktop JVM harness compiled the actual CineConnect, StreamResolver, PlaybackRouting and supporting recording code against small Android/network adapters: 25 assertions passed, including expired auth plus mobile data during saved playback (zero cloud requests), local controls, stale devices, late cloud writes, cloud-token outage fallback, and an actual resolver transition from a synthetic timed-out primary client to valid sample bytes on the second client. This is desktop regression evidence, not actual Android audio playback.

Authorized live check: public track eafzURCG1X0; IOS_PRODUCER 0.147.945 returned HTTP 200/status OK with direct audio, followed by HTTP 206/audio-mp4 and a valid 4096-byte container sample. Response bodies read totaled 92,637 bytes, excluding protocol overhead. No whole song downloaded. VISIONOS response hit the diagnostic's 49,152-byte cap and could not be parsed; this does not establish a VISIONOS outage. Live report is stored in the working folder playback-repair-2026-12-08/live-source-check.json.

Limits: actual phone speaker/decoder behavior, private production vault contents, cellular IP changes and broad live song coverage remain unverified. The separate Lab package cannot read production encrypted downloads. Current public installations have not received this native repair. Do not claim the reported four-day incident is fully resolved on user devices or that the upstream source always works. Public publication still requires owner approval under AGENTS.md.

---

# 29 November 2026 — Expanded DJ and all-queue implementation in progress

Approved scope: measured tempo/beat alignment, bar-aware timing, lyrics-guided vocal protection, bass handover, consistent loudness/headroom, compatible measured-key pairing, hold/build/wind-down energy direction, quieter and prepared commentary, measured deck feedback, saved mixing profiles, stable A/B alternation, playback interruption investigation, and pointer/remote queue reordering across every playback context. TV Dj Cine must remain in the top navigation, with its Home block removed. Owner additionally requested quieter music during speech and better selectable voices. TV debugging address is now 192.168.10.102:41117; USB phone is R58M34PT7SN.

Current source additions: DjSignal measurements and conservative confidence gating; DjAnalysis background MediaExtractor/MediaCodec head/tail decoding with compressed range traffic bounds and no audio written to public storage; DjMixPlan media-time scheduling; Media3 pitch-preserving playback rates and bass/peak PCM processing; prepared private narration cache with music continuing underneath and 180ms duck/recovery; Native cached cloud-voice playback and installed-voice quality selection; Firebase TTS adapter and voice picker; DJ profile persistence; lyrics interval ingestion; queue pinning and rebased drag/remote reordering. The connection lease is renewed before auxiliary requests and tolerates short network interruptions. These changes remain private Lab work.

Validation so far: native Java compilation passed before the final voice additions. Synthetic beat tests exposed and then corrected a half-tempo peak-selection bug; estimates at 72/90/100/120/124/150/180 BPM now pass with confidence gates, safe rate matching and silence rejection. Twenty-one focused JS tests passed for queue reordering across a track-advance race, DJ preferences, narration cadence, stripping session metadata, session steering and prior playlist/deck behavior. Mobile/TV layout fixtures passed the existing viewports before final voice UI. Lab 22 Mobile and TV were installed for investigation; phone playback was actually controlling the TV, and real TV music playback was subsequently observed. No conclusion about new measured tempo/audio quality is claimed from that observation. Final source compilation, actual analysis/voice/drag checks and final private candidate packaging are still in progress.

Do not claim any feature complete solely from this in-progress entry. Public apps, update feeds, site and dashboard have not been published or replaced.

---

# 29 November 2026 — Next implementation batch: remove silence before DJ narration

Owner reports long silent gaps after some tracks before Dj Cine speaks, which interrupts the listening mood. Add this to the next Mobile and TV Lab implementation alongside the tempo/beatmatching work. This is an open bug, not an implemented fix.

Current code evidence: PlaybackService.transitionToPreloaded releases the outgoing player for a narrated transition and does not start the prepared incoming player until narration finishes. beginDjIntro marks the session loading and waits for DjSpeech completion. DjSpeech.speakReady may first wait up to 8 seconds for engine initialization; a queued utterance has a 30-second overall timeout. This ordering can leave neither music player audible while the engine or network voice prepares. These paths explain a plausible source of the reported gap; their presence is not a measurement of the owner's exact incident.

Implementation requirements for the next batch:
- Warm the selected installed voice early and prepare/synthesize the upcoming introduction while music is still playing. Prefer an available offline voice; a network voice must not hold playback hostage.
- Cache prepared speech privately with bounded storage and keys covering text, language and actual selected voice. Never expose cached narration publicly or retain obsolete account/session content indefinitely.
- Coordinate music, actual speech-start and speech-end callbacks in one generation-fenced handover. Keep music audible while voice prepares; duck it smoothly under ready speech and restore it afterwards. Do not insert an artificial silent wait between music and voice.
- If speech is late, fails, or is unavailable, continue the prepared music and skip that introduction. Do not play a stale delayed intro over an unrelated later song. Distinguish a short speech-start deadline from a reasonable spoken-duration timeout.
- Handle pause, skip, seek, new requests, voice off, language/output changes, app recreation and phone/TV transfer without replaying, stranding or overlapping introductions. Spoken narration must remain at natural tempo even when music beatmatching is active.
- Show Speaking only when the voice engine actually starts speaking. Voice preparation must not falsely imply audible speech or freeze the music UI.
- Record bounded, non-sensitive timings for voice preparation, actual speech start/end and music handover. Check warm/cold engine, offline/online voice, failed synthesis, rapid skips and linked playback on both devices. Native callback completion alone does not prove that the owner heard narration.

Acceptance: no deliberate silent gap waiting for narration; music continues when a voice misses its start deadline; ready introductions enter and leave smoothly, stay comprehensible over ducked music and never arrive after their relevant track/session. Exact timing thresholds and listening quality still require implementation and device validation. No app code, build, installation or public deployment was performed for this scheduling request.

---

# 29 November 2026 — Tempo/beatmatching research gap identified

Owner correctly identified that Lab 21 mixing does not adjust tempo. Current implementation only overlaps two players and applies gain envelopes; no BPM estimator, beat grid, phase alignment, downbeat/phrase detector or pitch-preserving tempo schedule is wired. PlaybackService.maybeStartCrossfade triggers from remaining milliseconds, and CinePlayer never sets Media3 PlaybackParameters. Do not describe Lab 21 as beatmatched or equivalent to Apple AutoMix.

Primary research checked this turn:
- Apple AutoMix explicitly analyzes audio features and uses time stretching and beatmatching: https://www.apple.com/newsroom/2025/06/apple-services-deliver-powerful-features-and-intelligent-updates-to-users-this-fall/
- Mixxx distinguishes rate matching, beat/phase synchronization, quantization and key lock. Matching BPM alone does not line up the beat positions: https://manual.mixxx.org/2.5/en/chapters/user_interface and https://manual.mixxx.org/2.5/en_gb/chapters/djing_with_mixxx
- Android Media3 supports independent speed/pitch through PlaybackParameters and Sonic processing: https://developer.android.com/reference/androidx/media3/common/PlaybackParameters and https://developer.android.com/reference/androidx/media3/common/audio/SonicAudioProcessor
- Essentia exposes BPM, beat positions and confidence, and explicitly warns RhythmExtractor2013 uses whole-track statistics and is unsuitable for real-time detection: https://essentia.upf.edu/tutorial_rhythm_beatdetection.html
- Percival and Tzanetakis describe onset strength, autocorrelation and pulse correlation for tempo estimation; this is not equivalent to a complete phrase/downbeat analysis system: https://webhome.csc.uvic.ca/~gtzan/output/taslp2014-tempo-gtzan.pdf
- Spotify's published Mix features include BPM/key display, volume/EQ/filter transitions and BPM/key-based Smart Reorder. These public documents do not disclose its private recommendation or mixing algorithms: https://support.spotify.com/uk/article/mixed-playlists/ and https://newsroom.spotify.com/2026-02-25/smart-reorder-playlist-mixing/

Concrete remaining engineering: bounded background audio analysis with no startup blocking; versioned per-recording BPM/beat timing/confidence cache; incoming and outgoing tempo compatibility including half/double-time ambiguity; a conservative pitch-locked rate schedule; phase-aligned cue timing and beat-count-based overlap; smooth restoration to natural tempo; correct seeks, repeat, skips, cancellation, manual mixes, playback clocks, reduced motion and remote snapshots; actual musical listening trials on Mobile and the weaker TV. Unknown or unstable rhythm must retain ordinary crossfade, with no fabricated BPM or fake Synced state. Spoken introductions should not be time-stretched. Large tempo differences should not be forcibly synchronized.

No app source was changed, no APK built/installed, and no public deployment made during this research turn. Automatic beatmatching remains unimplemented; research findings are not a feature-completion claim.

---

# 29 November 2026 — Lab 21 combined repair and actual device results

Separate Mobile and TV Lab 21 APKs (0.1.20-lab.21, code 21) are built. Both Mobile and TV installations returned Success. Both installed versions were confirmed as 0.1.20-lab.21/code21. TV received the final short-screen spacing correction; packaged CSS was independently checked against the current built TV stylesheet. The installed TV page then measured 541px scroll height in a 541px viewport with header below y12 and decks below y64, so the earlier overlap is absent. Original production installations and all public feeds/releases/sites/dashboard remain unchanged.

Completed: direct Dj Cine navigation entry in both apps and Home shortcut above featured content; focused Mixing sheet with 0–20 second overlap and four actual gain curves; opaque theme-aware DJ sheets; acceptance/routing of Cue, manual crossfader, release, curve, voice controls; immediate local-owner transport/queue dispatch without a cloud preflight; startup serialization fixed with finite zero mix progress. TV DJ stage now uses two softened artwork colour layers, restrained theme lighting, a shaded centre and fine texture. It does not animate a full-screen blur; cover changes fade and reduced-motion settings are respected. Short TV composition was corrected after observing header/deck overlap at the real 962x541 CSS viewport; the correction measured 541px content in a 541px screen with no overlap/scrolling before packaging.

Actual checks: reproduced the original startup failure before the audio service was created, then observed real Hot Body playback on TV (position advanced, real duration, nextReady true). Automatic transition Hot Body -> Laho II completed with native mixing observed. A real linked session moved from TV to phone, where Alujon played locally with no remote owner flag and advancing position. Phone's actual Cue button paused at position zero, Play resumed, and native manual crossfading held gain progress .35 with mixManual true before release completed into If You Like. After the final TV install, real Laho II playback and another active automatic mix were observed again; the cached source resolved in 49 ms and prepared in 2097 ms in that sample. The phone's focused Mix sheet measured 410x494 with an opaque surface and four transition choices. TV voice engine reported English and Kiswahili available; a real introduction was observed speaking and completing into music, but audibility was not independently heard by the agent.

Validation: 16 focused JS tests passed; Android Connect-only instrumentation passed new/active-session JSON serialization and deck command acceptance. Its first compilation encountered an obsolete widget_close reference in an unrelated media-surface test; that reference was updated to the widget's actual three controls and the focused instrumentation then passed. The broader widget/offline suite was not run. Final rendered fixtures covered four themes, 393x820, narrow 320x640, TV 1280x720 and mobile landscape; no viewport overflow, Add to Playlist persisted, remote range input dispatched, and fader-cap animation was observed. Fixture media is demonstration content and was never packaged as production music. APK hashes are recorded privately in .device-test/lab/lab21-artifacts.json.

Limits: these checks establish the reproduced startup fix and the listed real playback/control flows, not every intermittent source failure. No fresh semantic mood recommendation quality trial was performed in this repair; the previously recorded AI selection quality issue remains open. Remote Firebase command latency was not benchmarked as eliminated. Public deployment remains gated on owner acceptance of Lab.

---

# 29 November 2026 — Combined Lab playback, Mix panel and DJ navigation repair (in progress)

TV Lab sign-in was approved by the owner and its real Home was observed. Both devices were temporarily offline; after the owner restored connectivity, the phone startup failure was reproduced with a real saved catalog track. Native diagnostics showed IllegalArgumentException before the audio service started. Root cause: CineConnect.stateFor serialized optDouble("mixProgress") without a default; a newly created session lacks that key, so Android returned NaN and JSONObject rejected the entire new session. Startup and older remote snapshots now use a finite zero default. A focused Android regression covers new-session serialization, active mix progress and routed deck commands.

Other changes in this candidate: direct Dj Cine entries in Mobile navigation and TV top navigation, Home shortcuts above featured content, a dedicated compact Mixing panel (duration and four real transition curves), opaque theme-aware DJ sheets, truthful selected-deck state, Android bridge and Connect acceptance of Cue/manual crossfader/resume/style/voice commands, and immediate transport/queue handling on the confirmed local playback owner. onMain dispatch also handles calls already on Android's main thread without waiting on itself. Native startup errors now update pending UI error state as well as showing a message.

Validation so far: TypeScript compilation and 16 focused DJ/playlist/QR tests passed. Rendered fixture checks cover four themes, narrow Mobile 320x640 and actual-TV-sized 962x541 mixing panels; all four style choices and one selected indicator are present, panels are opaque, duration edits persist, no horizontal panel overflow. Existing Onyx fixture checks retain working playlist creation, remote fader input and animated cap movement. These are fixture checks, not real music playback proof. Rebuilding and installing one consolidated Lab 21 candidate; actual playback/mixing verification remains in progress. No production app, public release/feed, site or dashboard was published.

---

# 29 November 2026 — Onyx Lab trial installation and TV approval routing

Owner authorized trying the rendered Onyx layouts on the connected phone and TV. Separate Mobile and TV Lab 19 APKs built and installed successfully. Both devices reported 0.1.20-lab.19/code19. The owner then found TV approval opening the public app, because the QR used the public HTTPS app link shared by both installs.

Fixed the trial routing: Lab QR links now use cinemusic-lab://pair for sign-in and phone-assisted search, with a Lab-only Android intent filter and native handler. Production QR URLs remain https://cinemusic.web.app/tv-connect. The shared parser rejects untrusted hosts and malformed identifiers. Three routing tests passed. The TV sign-in screen explicitly identifies TV Lab and approval in Cine music Lab. Real Firebase authentication and encrypted TV approval are retained; no debug login or account-token copying was used.

Separate Mobile and TV Lab 20 APKs compiled and installed successfully using push installation. On the phone, Android's resolver confirmed the new scheme selects com.heisbaed.cinemusic.lab/MainActivity directly. TV displayed the new TV Lab sign-in text and generated a fresh QR. Owner is asked to approve that new code; TV sign-in completion is still pending. A direct attempt to open the genuine approval on the phone was interrupted by USB disconnect, so no approval was performed by the agent.

USB debugging repeatedly drops while the Samsung ADB driver remains visible. Restarting the debugging server restored the phone; push installation succeeded after a streamed retry failed. TV stays available at 192.168.10.101:5555. No further native playback, voice or manual-crossfader success is claimed in this installation turn: the first phone DJ check lost its debugging connection. Phone Lab account/library were preserved by update installation. Production apps, public release assets, websites, dashboard and OTA feeds were not changed.

Current private files: .device-test/lab/Cine-Music-Lab.apk and Cine-Music-TV-Lab.apk, Lab 20. The earlier report's AI selection quality/availability issue remains open. Complete the owner-approved trial before any public release.

---

# 29 November 2026 — Onyx implementation and crossfader preview

The owner selected Onyx, requested stronger craft, actual deck buttons, all four themes, a compact mobile page and a physical animated crossfader. A new code-built DjOnyx/DjRecord screen replaces the previous DJ presentation. Mobile portrait keeps one record and the next-song preview; landscape Studio and TV show both decks. Records use scalable material/cover layers, not a screenshot. Theme tokens style every surface/control; original artwork is unchanged. Cue, current-track Loop 1, next-track Play/Cue, song actions, mixing controls, Queue and session steering are wired. TV range controls now accept the remote's horizontal keys.

The physical A/B crossfader reflects native blend timing, interpolates its cap between published states without rerendering the page, and respects reduced motion. Native manual blending can start from a ready non-narrated next track, hold a requested gain position, continue smoothly on release and return to the outgoing track at the original endpoint. Deck-side metadata persists through automatic/manual handover and Connect. Controls are disabled if a truthful playable handover is unavailable. Per-song exact-pair transition overrides and 0–20 second envelope styles remain intact. This is not beat synchronization, pitch shifting, scratching or EQ/filter mixing.

Additional source work: Replace Next preserves the current song and rejects stale results, Steering requests retain genre/mood as appropriate, session saving stores the actual DJ queue with playlist mixing settings, voice volume is passed to the actual Android speech engine, spoken-introduction changes affect the queued session, and DJ song menus support library playlists/create, Favorites, download on Mobile, queue and real artist/album navigation. Model-based selection quality/availability remains unresolved from the preceding repair and must not be called finished.

Actual checks: 21 focused DJ/session/steering/deck/mood/playlist tests passed; native timing harness passed automatic, held, continuous-release and endpoint checks; prior native envelope harness passed 404 samples. TV Lab 18 packaged successfully with the native loop/buffer safety changes. The Mobile interface compiled successfully. A later mobile-landscape-only button target CSS adjustment is present in source; no current Mobile APK has been packaged or installed with this Onyx work. Localhost fixture layouts were checked in all four themes at 393x820 and 1280x720, narrow Mobile 320x640 and landscape 844x390 without overflow. Add/create Playlist persisted the demonstrated track in the fixture library. Remote Right sent the crossfader's native action, and automatic cap movement was observed from about 28.6 to 38.8 percent using simulated native timing. This is not real device audio or backend authentication verification. A later landscape-only check confirmed the revised 844x390 layout still has no overflow and all visible enabled button targets are at least 48x48.

Rendered preview files are in .device-test/lab/onyx: final-layout.png, four-themes.png, individual Mobile/TV images and layout-report.json. All previews use explicit demonstration tracks. No current Onyx build has been installed on phone or TV, and no public releases/feeds/sites were changed. Show the layout before installation as promised; preserve the private Lab workflow. Public deployment requires owner approval of a tested Lab candidate.

---

# 29 November 2026 — Lab DJ repair and visual selection

Public release freeze remains in force. No public apps, feeds, website or dashboard were published in this repair. The last successfully installed phone candidate was Lab 13; Mobile Lab 14 was built but never installed. TV Lab 15 now compiles and is saved privately, not installed. The TV was discovered and connected at 192.168.10.101:5555 (model Smart TV). Installation is held while the owner chooses a replacement DJ design. Production packages are untouched.

The owner rejected the first two-deck Studio implementation, could not find another reference, and requested five visual samples to choose from. Its React/CSS prototype was removed from mobile/src and retained only under ignored .device-test/rejected-studio. It is not connected to the current app. Five Mobile + TV concept boards were generated and displayed: 01 Onyx, 02 Aura, 03 Stage, 04 Pulse, 05 Pearl. Copies are in .device-test/lab/design-concepts-2026-11-29. They are proposals, not implemented screens. Wait for that selection before further DJ visual implementation or TV installation. The owner also requires a compact mobile DJ page without unnecessary scrolling and Add to Playlist directly from DJ playback.

Current source retains independent music work: exact title-and-artist resolution of AI recording proposals; a separate resolved-recording mood review; no generic genre filler after mood rejection; per-mood user feedback; mood-preserving DJ continuation; cancellation checks after async resolution; and separate served-versus-listened history. Cached old DJ sets are invalidated with revision 5. The previous lightweight model demonstrably misclassified upbeat and romantic tracks as sad and invented recordings. The newly configured free-tier Flash model has not yet produced a successful checked mood set on the phone: live probes timed out or lost WebView responsiveness. Do not claim semantic recommendation quality or latency is resolved. Classifications are model judgments, not measured audio features. Keep App Check enforcement and all key restrictions intact. No billing was enabled.

The earlier Lab App Check failure was resolved with a Lab-only reCAPTCHA Android key configured for sideloaded distribution. Real AI requests then succeeded in Lab 10/11. The owner confirmed the English voice preview was audible. Actual native DJ crossfade was observed in Lab 11 (mixing true, transition to next song, mixing false). This does not verify the new four mixing styles or linked-TV behavior.

Playlist mixing source now provides device/account/playlist-scoped preferences, 0–20 second overlaps, Smooth/Gentle/Rise/Dip volume envelopes, exact song-pair overrides, and a Play This Transition action. Mobile and TV saved/catalog playlist pages are wired to these settings. Native playback consumes the metadata, preserves it over Connect, distinguishes upcoming prepared/ready tracks, and publishes actual blend state. DJ has the same duration/styles. This is volume mixing, not tempo/beat matching, harmonic analysis, EQ/filter mixing, or a claim to exceed Spotify's feature set.

DJ source also has current-song options and playlist selection/creation that work through the account library, plus Favorites, queue actions and actual artist/album navigation. They are not on the installed Lab 13 yet. Mobile artist-portrait resolution updates native artwork metadata without restarting audio. Hidden Home/Explore discovery requests are suspended while browsing the DJ/player routes.

Checks: 28 targeted tests passed (catalog identity, curated collections, DJ intent/session/mood review and playlist settings). A native Java harness checked 404 gain-envelope samples, monotonic gains, endpoints and equal-power midpoint. Both interfaces pass TypeScript compilation; TV Lab 15 and earlier Mobile Lab 14 package successfully. Local fixture rendering caught and fixed TV sheets being constrained by their page container; sheets now portal to the app root. The rejected TV Studio prototype filled 1280x720 and 1920x1080 without overflow after that fix. This is fixture layout evidence, not real TV playback verification. Compact mobile fixture still scrolled at 320x640 and slightly at 360x740; do not call the one-screen requirement finished. New visuals are pending owner choice.

---

# 28 November 2026 — private Lab repair (active)

Public deployment is frozen by the owner. Public Mobile/TV apps and update feeds stay at 0.1.19 until the owner explicitly approves a Lab candidate. See AGENTS.md and LAB-TESTING.md. Current private candidate: 0.1.20-lab.9/code9, package com.heisbaed.cinemusic.lab. No public APK/feed/website deployment was performed in this repair.

The owner signed into Lab and confirmed the English speech preview was audible. Lab has separate library/resume/Connect paths, disabled analytics and disabled public updates. Its Firebase app, package/signing-restricted client key and App Check registration are configured in ignored native inputs. Never print or commit these inputs.

Confirmed failures: community SEO playlists were used as genre recommendations on Home, Search and DJ; requests such as heartbreak were literal title searches; TV search queued all matching titles. Original-recording search also missed renamed artist channels. The inner rectangular search outline came from an overriding shared focus selector. DJ session state was not labeled consistently in the players.

Working source changes: curated genre/mood category retrieval; qualified individual recordings; a single identified recording followed by its actual radio instead of keyword-match queues; mood/activity intent and more-like-this; genre+mood requests require AI selection if no matching curated collection exists; supplemental verified-owner/renamed-channel search; truthful AI fallback. New Mobile/TV Home compositions, scoped search focus fix, dedicated DJ transport, persistent native speech, adjustable 0–12 second DJ crossfade with equal-power gains, session labels and real mixing state. The owner rejected the foreground album-tile DJ visual and large composer: latest candidate restores the central Cine emblem with moving artwork behind it and puts requests into an Ask DJ sheet. Title presentation removes upload/video labels while preserving actual versions. Mobile video sources use cached artist portraits in Cover/player views; TV artwork policy is preserved.

Actual checks: 16 targeted tests passed before the latest DJ composition rewrite; Mobile/TV interfaces and private native APK compile. Phone Home showed Afrobeats Now/Party rather than community instrumental/affirmation lists. Genre search displayed actual Asake/Olamide/BNXN/Davido tracks; 320/360 dp search checks had no inner focus outline or horizontal overflow. Source lookups ranked Diamond's Gidi first and Katika from Aika & Nahreel's channel first. TV Home/DJ were rendered with explicit local fixture data at 1280×720 and 1920×1080, without horizontal overflow; this is not TV device/audio verification.

Real Lab7 request heartbreak songs spoke an introduction, completed it and started logical by Olivia Rodrigo; a repeat request started Better Version by FLETCHER. Observed request-to-progress times were 12.146 and 10.484 seconds, including voice/source preparation, not benchmarks. Native track metadata retained the DJ session and 4-second mixing preference. Audible preview was owner-confirmed; narration events and advancing playback were observed.

OPEN ISSUE: Lab AI refinement reports a verification failure before an AI HTTP response is observed. Native CineDj failure logs were empty. A Lab-only redacted diagnostic event was added to identify the underlying SDK error; no token/header/config logging. The app accurately labels its catalog fallback. Do not claim AI curation is working until this is resolved and checked. No successful crossfade runtime or final Lab9 visual/portrait check is claimed yet. Lab9 installation/checks are in progress. Preserve user data; never install over the public package.

---

# 28 November 2026 — final query-preservation update 0.1.19

- Source review caught a literal-query edge case: natural-language title/artist interpretation must not strip “by” from the upstream query (for example, a title containing that word). The original text is now retained; explicit structured fields still build their requested catalog query.
- Version 0.1.19/code22 carries this correction on top of the complete 0.1.18 service/algorithm work. Both interfaces and native APKs compiled successfully. Source b1a3767a was pushed to codex/release-0.1.19. GitHub published v0.1.19 with separate Mobile/TV APKs, checksums and the report. Firebase Hosting reported successful deployment of the website, dashboard and both version-code-22 update feeds at cinemusic.web.app. No devices were installed or runtime checks performed. No device installation or runtime/automated checks are authorized.

---

# 28 November 2026 — 0.1.18 service/algorithm delivery

- Owner requested deeper algorithm/service research, UI/button improvements, dashboard work and public updates. Do not install on devices. No automated or runtime verification is authorized; leave manual acceptance to the owner.
- Implemented changes and primary research are recorded in SERVICE-REVIEW-0.1.18.md; release notes in RELEASE-0.1.18.md. Existing code/package/signing/private offline formats are preserved.
- Search retrieval/intent/aliases/ranking, recommendation context and genre provenance, lyric request/parsing overhead, Connect seek coalescing, protected download recovery, cloud playlist conflict handling and telemetry integrity are addressed.
- Native reCAPTCHA App Check is configured for the sideloaded app; paid billing was not enabled. Restricted DJ key remains ignored native build input. No live AI/speech success is claimed.
- Added trusted TV media-browser integration and optional user-selected Cine music playback screensaver; Mobile has actual notification preferences/history. Shared selected/focus/input/button states improved.
- Both interface bundles, Java/native APK packaging, dashboard TypeScript compilation and the website production build succeeded. Separate APKs, SHA-256 checksums and version-code-21 update feeds are prepared. Source commit 9ff49f00 was pushed; GitHub published v0.1.18 with separate APKs/checksums/report, and Firebase Hosting reported successful publication of the website and both update feeds.
- No app launches, device installs, playback/offline/AI checks, screenshots, benchmarks or automated tests were run. Small read-only reported-title metadata lookups and configuration operations are documented separately from runtime verification.

---

# Cine music TV refinement and DJ configuration - 28 November 2026

## Release 0.1.17 / code 20 - installed and published

Implemented TV Home/focus/splash/DJ refinements, native AI App Check, reduced player/lyrics update work, realtime Connect command wake-up, original-recording search ranking and TV MediaSession/notification/widget integration. See RELEASE-0.1.17.md for exact scope and dependencies.

GitHub secret alerts identify Firebase client API keys, including the DJ config committed in 0.1.16 and an older authentication key. Removed the DJ source JSON; created a package/signing/service-restricted replacement in ignored native build configuration; removed Firebase AI from the old shared key's allowlist while preserving its other Firebase services. Existing client-key alerts remain open; no claim of revocation or historical misuse audit. DJ-BUILD.md documents actual protections.

Both web interfaces, native APKs and the landing page compile. Separate Mobile and TV 0.1.17 APKs installed successfully on R58M34PT7SN and 192.168.10.105:44323. Published both APKs and SHA256SUMS at https://github.com/heisbaed/linermusic/releases/tag/v0.1.17; the first upload attempt encountered a connection error and the retry succeeded. Firebase reported successful deployment of the landing page and separate code-20 update feeds at https://cinemusic.web.app. Source is on codex/release-0.1.17. No independent public-download checks, automated tests or new-build UI/playback/AI verification, as instructed. Device attestation/Play Console requirements and launcher media surfaces remain runtime dependencies.

---

# Cine music TV polish, playback preparation and Dj Cine - 28 November 2026

## Release 0.1.16 / code 19

Top TV navigation; personalized Home; denser shared layouts; idle full-art listening with a persistent bottom-left title; unboxed Lyrics and Up Next over blurred artwork; higher-resolution artwork and known artist fallback; theme-linked icons, logos and TV banners; next-song preparation independent of crossfade with fast-Next reuse; Dj Cine with configured Firebase AI Logic and installed-device narration.

Both web interfaces, native APKs and the landing page compile. Mobile and TV 0.1.16 were installed successfully via ADB on R58M34PT7SN and 192.168.10.105:44323. Published both APKs and SHA256SUMS at https://github.com/heisbaed/linermusic/releases/tag/v0.1.16. Deployed the landing page and separate version-code-19 update feeds to https://cinemusic.web.app. Publishing/deployment tools reported success; no independent download or runtime checks were performed. No new-build UI/playback/AI tests or screenshots, per the owner's instruction. Paid billing remains disabled by this work. See RELEASE-0.1.16.md for exact behavior and dependencies.

---

# Cine music UI and recommendation follow-up - 27 November 2026

## Release 0.1.15 / code 18

Expanded this release after the owner supplied Liked Songs screenshots and requested a Spotify reference review: matched recording/artist genre metadata warms in the background, both apps expose library-derived horizontal categories, and generation uses the current song rather than unrelated favorites/history. Mobile song rows and controls are flatter/denser. TV lists/detail pages, Home shortcuts, full-screen cover art and concentrated glass surfaces were rebuilt. Native widget layout uses a clear three-control transport. Library Settings shortcut is mobile-only as explicitly corrected.

The phone screenshot and Spotify reference review were explicitly authorized. No automated tests or new-build functionality checks. Only compilation and installation status will be reported as confirmed. RELEASE-0.1.15.md records metadata coverage and verification limits.

---

# Cine music follow-up repair - 27 November 2026

## Release 0.1.15 / code 18

Daily Mix daily/refresh rotation; broader search retrieval; seed-anchored recommendations; cached catalog genre enrichment; compact mobile Liked Songs and direct mobile Library Settings; dense TV browsing and full-screen artwork; redesigned native widget. See RELEASE-0.1.15.md for implementation and verification limits.

Owner explicitly limited Library Settings placement to mobile. The unrelated TV-title report remains excluded. Only the old screenshots and Spotify reference view were inspected; no automated tests or functional verification of the new build.

---

# Cine music repair progress - 27 November 2026

## Release 0.1.14 / code 17

Offline Media3 decoding, container screening before download completion, truthful playlist download readiness, remembered Liked Songs sorting and genre/type filters, synced genre labels, four runtime-selectable launcher icons, and in-screen updater progress/install controls. See RELEASE-0.1.14.md.

Only compilation/package work is authorized; no runtime tests or device verification. Existing damaged downloads are not repaired automatically. All four icon directions were approved for user selection. The unrelated TV-title report was explicitly withdrawn and excluded.

---

# Cine music repair progress - 20 November 2026

## Release 0.1.13 / code 16

Separate TV and mobile builds contain Smart Shuffle context cancellation, bounded session lyrics caching, TV lyric rendering improvements, shared Connect media notification/widget state, one fresh source-session retry for rejected audio URLs, private last-failure diagnostics, and platform validation for updates. See RELEASE-0.1.13.md for evidence and limits.

The reported evening playback error was not reproduced; the same song played during diagnosis. This is not a claim that all playback failures are resolved. No automated test suites were run. Full OTA installation and extended TV performance remain unverified.

---
# Cine music release progress � 15 November 2026

## Release 0.1.8 / code 11

Separate mobile and TV APKs use dedicated interfaces, launcher entries, labels and update feeds. Existing package identity and signing are retained on each platform to preserve accounts and installation data.

- Mobile Connect replaces the top-bar Lyrics action. The lyrics preview remains available. Existing playback positions and layout were preserved in rendered checks before the final build.
- TV keeps its top-bar tabs and has a slimmer seven-control mini-player. The direct Queue Back/focus path was adjusted.
- TV Smart Shuffle cycles Off, Shuffle and Smart Shuffle using the existing recommendation engine, with a distinct sparkles icon.
- Native private artwork cache persists across launches, with 64 MB mobile and 32 MB TV limits. TV WebView no-cache mode was removed. Cache clearing continues to preserve encrypted music downloads.
- Unboxed animated pink emblem, Cine music wordmark and By Osborne's Digital Solutions footer. Startup follows application readiness.
- Connect supports device ownership, remote controls and offline phone listening with reconnection.
- Landing page presents separate mobile and TV downloads with sizes/checksums. OTA feeds are /ota/manifest.json for mobile and /ota/tv-manifest.json for TV.

## Verification and limits

105 unit tests, eight core rendered groups and twelve smart-feature groups passed earlier. The TV chat verified actual audio ownership, transfer, remote pause/seek/next and offline/reconnection on the prior Connect preview. Both separate APK builds succeeded and installation commands returned Success on phone and TV.

The owner explicitly requested stopping all tests to conserve quota. No further testing is being performed. Final artwork caching, TV Smart Shuffle and Queue focus restoration remain unverified on devices. Final splash appearance and the complete OTA download-to-install cycle are also unverified. Do not claim complete end-to-end verification.

Song-specific social previews remain skipped at the owner's request. Generic site previews and song browser links are present. Existing debug signing is retained for update compatibility.

## Artifacts

- releases/Cine-Music-Mobile-0.1.8.apk
- releases/Cine-Music-TV-0.1.8.apk
- releases/SHA256SUMS.txt
- Source branch release/0.1.8
- Public site https://cinemusic.web.app

Separate platform web builds are available through npm run build:mobile and npm run build:tv in mobile. Native packaging selects cinePlatform=mobile or cinePlatform=tv with cineAssetsDir pointing to the corresponding web output.

Publication is being completed. No further testing is authorized. The reported mobile layout regression was traced to platform-bundle CSS ordering. CineApp now imports its canonical theme/layout styles after component styles, and the corrected mobile APK is being installed.

## Signalroom analytics

First-party, privacy-safe analytics were added for the mobile app, Android TV and landing page. Events are coarse counts and labels only: no search text, song titles, artwork URLs or device identifiers are uploaded. Events are written idempotently through Firebase RTDB REST to `/analytics/<surface>/events/<id>` with server timestamps and a local retry queue.

- `mobile/src/analytics.ts` initializes a fresh session per launch, tracks app opens, installs/version changes, heartbeats, page views, playback start/pause/resume/skip/complete, downloads, search counts, radio, lyrics, theme, Connect pairing/selection, sign-in/out and OTA checks.
- `MainActivity` exposes `appVersion()` through the existing native bridge so release versions can be grouped.
- `landing page web/src/lib/telemetry.ts` records landing page views and APK download clicks; `/dashboard` is an admin-only REST/polling analytics view in `src/pages/Dashboard.tsx`.
- `database.rules.json` adds a validated public-write/admin-read analytics node with a timestamp index. The rules were deployed to `cinemusic-1-default-rtdb`; unauthenticated analytics reads correctly return HTTP 401.
- Landing hosting was deployed to `https://cinemusic.web.app`; `/dashboard` returns the SPA shell and `/firebase-config.json` is publicly readable.

Type checks, 105 unit tests and production builds pass for both `mobile` and `landing page web`. No device testing was performed, per the owner's testing freeze.

## Release 0.1.9 / code 12

Published via the existing OTA feeds on 15 November 2026.

- Mobile and TV APKs rebuilt from the platform web bundles with Signalroom analytics included and verified inside the packaged assets.
- GitHub release: https://github.com/heisbaed/linermusic/releases/tag/v0.1.9
- Live feeds: https://cinemusic.web.app/ota/manifest.json and https://cinemusic.web.app/ota/tv-manifest.json
- Landing download links, sizes, checksums and version copy were updated and hosting redeployed.
- No device update was performed. Android will show its installer confirmation when an installed 0.1.8 app receives the 0.1.9 update.

## Release 0.1.10 / code 13

Published via the existing OTA feeds on 15 November 2026.

- Mobile and TV check for updates automatically five seconds after launch and only open the update prompt when the manifest version code is newer.
- The check reuses the validated manifest fetch in `UpdateActivity`; up-to-date launches remain silent and network failures are ignored.
- Manual `Settings > About > Check for updates` remains available.
- GitHub release: https://github.com/heisbaed/linermusic/releases/tag/v0.1.10
- Live feeds: https://cinemusic.web.app/ota/manifest.json and https://cinemusic.web.app/ota/tv-manifest.json
- Landing hosting was redeployed with 0.1.10 download links, sizes and checksums.
- Users on 0.1.8 or 0.1.9 must update once manually because those builds do not contain the launch check. Android still requires installer confirmation.
- No device testing was performed, per the owner's testing freeze.

## Release 0.1.11 / code 14

Published via the existing OTA feeds on 15 November 2026.

- Fixed playback analytics so a new track is counted as `play` rather than `resume` when native playback passes through a transient paused state.
- Fixed search analytics so settled Browse typing is counted once per query without requiring Enter.
- Fixed download analytics by reconciling persisted download state on launch and foreground, restoring completions lost while the app was backgrounded or closed.
- Dashboard downloads KPI now separates started and completed downloads.
- Mobile and TV APKs rebuilt from the platform web bundles with the analytics fixes verified inside the packaged assets.
- GitHub release: https://github.com/heisbaed/linermusic/releases/tag/v0.1.11
- Live feeds: https://cinemusic.web.app/ota/manifest.json and https://cinemusic.web.app/ota/tv-manifest.json
- Landing hosting was redeployed with 0.1.11 download links, sizes and checksums.
- No device testing was performed, per the owner's testing freeze.

## Release 0.1.12 / code 15

Published via the existing OTA feeds on 15 November 2026.

- Fixed the update screen reopening on every launch by comparing the manifest against the installed package version at runtime.
- Automatic updates now show a dismissible in-app prompt instead of opening a persistent update screen; choosing Later suppresses that version.
- Successful installs clear the cached update APK and update notification.
- Mobile and TV APKs rebuilt from the platform web bundles with the update-flow fix verified in the packaged bytecode.
- GitHub release: https://github.com/heisbaed/linermusic/releases/tag/v0.1.12
- Live feeds: https://cinemusic.web.app/ota/manifest.json and https://cinemusic.web.app/ota/tv-manifest.json
- Landing hosting was redeployed with 0.1.12 download links, sizes and checksums.
- No device testing was performed, per the owner's testing freeze.

## 29 November 2026 - production 0.1.20 / code 23

Owner authorization: the final-production request supersedes the earlier Lab-only publication hold. The owner also explicitly approved non-Google-store production APK verification, while retaining App Check and the package restriction.

Implemented:
- Bounded streaming ranges in Media3, including continuation and seeking. TV Lab's saved error identified Adenuga (feat. Qing Madi), Joeboy (IkoIKcuq3ic), HTTP 403 after two retries. The resolver probe and player now use compatible bounded requests.
- Fresh-link invalidation/recovery and conservative same-recording alternatives; current playback position and pause intent survive retry. Generic per-client unavailable replies no longer veto independent supported profiles. DJ sessions skip only a bounded number of failed recordings.
- Prepared A/B overlap starts before the outgoing track ends; a paused/buffering incoming deck does not consume the fade clock. Measured beat/tempo/entry cues, pitch-preserving rate matching, bass handover, peak guard and real PCM output meters. Entry cueing is confidence-based, not semantic detection of every video intro.
- Narration is prepared without stopping music, ducks both decks and falls back to installed speech. Longer non-blocking preparation window; More-talk/voice changes update actual queue metadata. Samsung engines with supported languages but no named voices can synthesize cached introductions.
- Connect adopts the owned session before publishing restored state, preserves playing/paused intent, and starts selections on the current owner without waiting behind cloud polling.
- App-wide queue dragging/long-press, TV remote move/place, themed route/sheet motion and reduced-motion behavior. Existing Onyx design preserved.
- Production APK distribution verification uses the approved replacement package-restricted key; no debug provider is included in production. The previous key is retained privately for rollback, and no native key or debug token is committed.

Actual verification:
- Both separate production interfaces passed TypeScript/Vite compilation; both native APKs built and installed successfully over existing production apps without removing data. Package com.heisbaed.cinemusic, version 0.1.20, code 23; correct Mobile and TV labels confirmed.
- 48 focused JavaScript tests across 12 files passed during this repair pass; route/queue fixtures covered narrow/standard mobile, landscape, TV and the four themes. This is not an exhaustive device check of every application screen.
- Native TV checks passed: real deck alternation, pitch-preserving tempo, bass/metering, bounded ranges across four chunks, exact bytes at boundaries, finite-range seeking, recording identity/restriction safety, and restored Connect intent.
- The actual TV recording that failed with 403 played, progressed beyond 13 seconds, sought to 147 seconds and overlapped into Magixx's All Over for approximately eight seconds. Both actual deck meter signals were observed during the overlap.
- Final TV selection selected Adenuga promptly, advanced playback while djSpeaking was true, and completed the introduction. The Samsung phone's dedicated installed cached-narration test generated an introduction and observed actual MediaPlayer start/completion successfully.
- Production App Check requests returned valid tokens on both devices after configuration propagation. Tokens were not printed or committed.
- Pure Java signal regression detected the entrance after a four-second non-silent test opening at 4.185 seconds; tempo/noise/variable-tempo gates passed.
- Landing/download pages and dashboard compiled; static home/experience/download pages prerendered. OTA manifests contain exact platform APK sizes and SHA-256 hashes.

Limits retained honestly:
- Free online speech quota was exhausted during an earlier natural-voice request; installed speech is the working fallback. Unlimited generated online voices are not promised. No new billing enabled.
- Successful native start/completion and output measurements do not establish that a person heard either device during this pass. Earlier owner-heard Lab speech is separate evidence.
- Remote sources can still be removed, restricted, rate-limited or unreachable. Recovery is bounded; no promise of universal source availability or reproduction of every historical crash.
- Full every-screen visual acceptance, interrupted offline-download testing and the Android installer permission-return path were not rerun during this final pass. Existing code for those flows is included; do not infer a new end-to-end check from an APK build.
- Publication result is recorded below after GitHub and Hosting complete.

### Publication completed - 29 November 2026

- Reviewed source pushed to `codex/release-0.1.20`; the source snapshot uses the current remote-master ancestry. Small landing brand images are normal Git blobs because this public fork rejected new LFS uploads. No broken new LFS pointers were pushed.
- Public release: https://github.com/heisbaed/linermusic/releases/tag/v0.1.20
- Live download page and dashboard Hosting build deployed: https://cinemusic.web.app/download
- Live Mobile and TV OTA feeds both return version 0.1.20 / code 23 and exactly match the final platform manifests.
- Both public APK download URLs return HTTP 200 with the expected byte lengths. GitHub's independently computed uploaded SHA-256 digests match the local files and both live update feeds; no second full APK download was needed.
- Mobile SHA-256: 239e5c893b42be74e1d480916793383b5dd20641075c2976e000781aab973874
- TV SHA-256: 9e4986d27beaa180735a299d421c72fc099be458a4c7f59c718ceae4604f6715
- Final local-selection check on TV changed to the requested Adenuga immediately, reached playing state and observed narration start/finish while music position advanced. Samsung installed cached-narration check passed independently of Connect ownership.
- Updated production packages are installed on the connected phone and TV. The older separate Lab installations were not replaced.
