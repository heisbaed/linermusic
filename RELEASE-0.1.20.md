# Cine Music 0.1.20

Separate Mobile and Android TV updates; version code 23. This release includes the accumulated production changes and the final playback/DJ repair pass.

- Read streaming audio in bounded ranges, including after seeks. This repairs the case where the resolver's small probe succeeded but the player's unrestricted request failed with HTTP 403.
- Discard failed signed links, resolve fresh audio, and try identity-matched recording alternatives within bounded deadlines. Preserve position and pause intent during recovery. Restricted or unavailable sources remain unavailable; recovery cannot guarantee access to every recording.
- Prepare the next deck, overlap before the outgoing track ends, preserve selected blend duration, and pause the blend clock while paused/buffering. Real A/B output meters and stable physical deck alternation.
- Measured beat/tempo/entry analysis, restrained pitch-preserving tempo matching, bass handover and peak protection. Entry cueing seeks forward when confidence is sufficient; it is not semantic recognition of every spoken/video intro.
- Prepare narration ahead, reduce music volume during speech, and use an installed voice when an online voice is unavailable. More-talk and voice changes update the actual shared queue.
- Drag handles and long-press dragging reorder actual playback queues across the app. TV remote move/place remains available without arrow rows.
- Theme-aware restrained screen and sheet transitions, with reduced-motion support. Preserve the Onyx DJ design.

Validation performed before publication is recorded in PROGRESS.md. Builds, installation and runtime results are reported separately. Online narration depends on the configured service quota; installed speech is the fallback, not an unlimited online voice claim. Sound output heard by a person is not inferred from Android callbacks.

Final native checks also repaired restored Connect playback intent and immediate local song selection. Installed cached narration passed on the Samsung phone; the final TV candidate selected Adenuga and spoke while playback advanced. See PROGRESS.md for the detailed evidence and test boundaries.
