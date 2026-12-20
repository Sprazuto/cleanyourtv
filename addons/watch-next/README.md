# Continue Watching

The rows your streaming apps publish to the TV, in one place: their Continue watching (Watch Next)
row first, then every preview channel that has programs, one horizontal row per channel. OK on a card
opens the link its publisher left — the episode in Netflix or Prime Video, the video in SmartTube, the
page in the TV browser. For the [Clean Your TV](../../README.md) launcher it declares a
[module card](../../docs/modules.md): once you answer **Show card** its tile reads "Continue Watching"
with a blue glow. On any other Android TV home it is an ordinary app.

![Continue Watching on a TV](screenshot.jpg)

A card shows the poster art the app published, the title, the source app's name (or its season,
episode and episode title when it fills those in) and a thin progress bar when the publisher reports a
playback position and duration. Watch Next rows are dropped when they were last engaged with more
than 90 days ago, and "continue" rows past 97% of their video count as finished; the rest sort newest
engagement first. Channels are ordered fullest first and capped at 40 cards a row.

## Permissions

- `android.permission.READ_TV_LISTINGS` — the whole point of the app: reading the rows other apps
  publish to the TV provider. A runtime permission: the app asks on first open, or grant it from a
  shell with `pm grant io.github.sprazuto.watchnext android.permission.READ_TV_LISTINGS`.
- `android.permission.INTERNET` — poster art: on the sets probed so far most publishers serve
  `https://` artwork (the rest give `content://` or `android.resource://`, which need no network).
  Fetches happen only while the screen is open; posters are cached on disk (32 MB cap).

No background service, accounts, telemetry, ads or libraries. Nothing is stored beyond the poster
cache. Reading follows [docs/watch-next.md](../../docs/watch-next.md): a named projection and no
selection, because a sideloaded app cannot hold `ACCESS_ALL_EPG_DATA`.

## Build and install

JDK 17 and Android SDK platform 34 with build-tools 34.0.0, as for the launcher — or the repo's
Docker image. From the repo root:

```bash
tools/docker-build.sh addons/watch-next
adb install -r addons/watch-next/app/build/outputs/apk/release/app-release.apk
adb shell pm grant io.github.sprazuto.watchnext android.permission.READ_TV_LISTINGS
```

or, with ADB on:

```bash
TV_HOST=<tv ip> addons/watch-next/install.sh
```

To build only: `cd addons/watch-next && ./gradlew assembleRelease`; the JVM tests run with
`./gradlew testReleaseUnitTest`. After installing, press Home and answer **Show card** for the
module card.

## Limits

- **Apps publish what they publish.** A reader sees only rows an app wrote and marked searchable, so
  "Continue watching" here is whatever your apps chose to share — it cannot show rows they keep to
  themselves. On the KP1 the stock `watch_next_programs` table was empty on both probes: everything
  shown came from preview channels.
- **Channels come and go.** Apps rewrite their channels when they run. SmartTube published
  "Subscription", "Rekomendasi" and "Histori" (94 programs) right after use and removed them again
  later; Kodi's "Suggestions" channel sat empty. A channel you saw yesterday can be absent until you
  open its app.
- **No dates on preview rows.** `preview_programs` has no time column, so channel cards can't be aged
  or sorted by recency — the row order is fullest-first, the card order is the publisher's.
- **A published link may open the app, not the title.** Prime Video's intent URI opened the app rather
  than the episode on a cold start — the publisher controls where its link lands.

## Tested on

SEI Robotics KP1 (Kickpi SEI700BKP), Android 14 (`UKG3.251130.001`): 0 Watch Next rows; preview
channels from Prime Video (32 programs), the TV browser (25), Netflix (15) and Spotify (15), plus
SmartTube's three channels (94) while it was publishing them. All posters `https://`; a card's OK
opened Prime Video, and the module card prompt and Shown state worked on launcher 3.7.

## Maintainer

CleanYourTV contributors
