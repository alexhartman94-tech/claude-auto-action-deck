# Spec: DashDeck in Android Auto's media player

## Why
Brian loves Android Auto's own media screen (big artwork, moving progress bar, steering-wheel
controls). Car App Library apps (DashDeck's tabs) can't draw that UI: only navigation apps draw
their own screens. A media app, though, gets Google's player for free. So DashDeck also becomes
a media source for its own audio.

## Decision (Dec 8): one app
Brian wants one DashDeck icon. So DashDeck becomes a **templated media app**: the CarAppService
moves from the IoT to the MEDIA category (permission androidx.car.app.MEDIA_TEMPLATES, Car App API 8),
keeps its tabs and actions, and pushes Google's player screen (MediaPlaybackTemplate) when it plays.
The media category arrived in Car App Library 1.8.0-alpha01 and 1.8.0 is still a release candidate
(rc01, Aug 26 2026), so DashDeck uses 1.8.0-rc01. Google's docs call templated media "beta" and allow
it on internal and closed testing, which is where DashDeck lives.

## What
- Play Briefing (Business) and the parked Notes inbox (Capture) open Google's player screen.
- The media side (also what the dashboard media card and steering wheel drive):
- Browse list (2 rows at the top level, within the 4-row rule):
  - **Today's briefing**: playable. Spoken by the phone's own text-to-speech (US English), from the
    same words as the Business tab. One file per topic ("Briefing 2 of 4"), so the player shows real
    lengths and the steering-wheel skip jumps topic to topic.
  - **Voice notes**: folder of the 20 newest notes, newest first. Title "Note · Tue 3:42 PM",
    subtitle its length ("0:45"). Playing one plays the WAV from Recordings/DashDeck; skip next/back
    moves through the notes.
- Steering-wheel play/pause and skip work through the standard media session.
- Nothing is sent, deleted or recorded from the media side. Recording stays on the Capture tab.

## Not in scope (yet)
- Custom player buttons (speed, Replay 10s, Delete note) from Muse: next round.
- Weather/tasks briefing topics: no data source. Transcript-based note titles: no transcription.

## Platform facts (checked Dec 8, 2026)
- media3 1.11.1 is the latest stable (Sep 10, 2026).
- Google's templated-media page lists both `<uses name="media"/>` and `<uses name="template"/>`.
  It still needs a MediaLibraryService + MediaSession. One launcher icon expected. **Verify on the Trax.**
- Artwork must be a content:// or android.resource:// URI (Google's media artwork page).
- Media playback in a service needs FOREGROUND_SERVICE_MEDIA_PLAYBACK. Play asks apps targeting
  Android 14+ to declare foreground service use on App content, with a demo video link. It may be
  asked for at upload, even on internal testing.

## Plan
1. Gradle: Car App Library 1.8.0-rc01; media3-session + media3-exoplayer 1.11.1; androidx.media 1.7.0.
2. `MediaCatalog.kt` (pure, unit tested): note titles, length text, newest-20 ordering, ids.
3. `DashDeckMediaService.kt`: MediaLibraryService + ExoPlayer (speech audio attributes, ducks
   others); library callback for root/children/item; onAddMediaItems resolves the briefing by
   synthesizing it to cache, and notes to their content URIs.
4. Manifest: service (exported, mediaPlayback type, MediaLibraryService + MediaBrowserService
   actions), FGS + notification permissions; automotive_app_desc adds `media`.
5. Artwork PNGs for the two rows; phone screen also asks for notification permission (Android 13+).
6. Unit tests in CI; Brian checks on the car: two icons? artwork? scrubber? steering wheel?
