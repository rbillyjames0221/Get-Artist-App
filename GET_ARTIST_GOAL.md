# Get Artist — development goal

Import Tabs Lite from https://github.com/More-Than-Solitaire/Tabs-Lite, preserving license and attribution. Pin upstream revision, retain Android build and audit upstream services before enabling them. Rebrand application ID and assets; do not reuse upstream signing keys or production credentials.

## Acceptance criteria
- [ ] Import upstream source and compile debug APK.
- [ ] Verify tablature, chord lyrics, tappable chord diagrams, adjustable auto-scroll, transposition, capo adjustment, offline favorites and playlists.
- [ ] Add interactive tab playback and Guitar Pro import using a license-compatible alphaTab integration; bundle playback assets for offline use.
- [ ] Add microphone tuner (local pitch detection) and low-latency metronome.
- [ ] Add user-created chord sheets and tabs, editing, local persistence and export.
- [ ] Add synchronized backing tracks from authorized local audio or generated accompaniment; seek, loop and tempo controls.
- [ ] Add optional YouTube discovery using official search/embed mechanisms; no unauthorized audio extraction. Analyze user-owned or authorized local audio using on-device chroma/chord recognition, with timestamps, confidence and editable results. Save generated chords locally.
- [ ] No mandatory account, network or paid AI API for local practice. Test in airplane mode after installation and after saving songs.
- [ ] Audit song data rights, dependencies, privacy and third-party notices; no redistribution of unlicensed lyrics or tabs.
- [ ] Add Android CI, unit tests, device smoke tests and downloadable APK artifact.

Do not mark features complete until tested. Upstream README documents chord diagrams, auto-scroll, transposition, offline favorites and search; verify actual behavior before claiming completion.
