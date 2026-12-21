# Home Glance

Weather, the next prayer time and the day's headlines on the launcher's Home panel — no app has to be opened.
The app is only a fetcher plus a read-only provider; the launcher reads the rows and never goes online itself.

## What Home shows

Two always-on **chips** sit under the clock — the current temperature and a countdown to the next prayer —
and a large **hero card** rotates beside them:

- **Weather** — a chip reading "28°", and a hero with the current conditions plus a three-day forecast.
  [Open-Meteo](https://open-meteo.com/) (free, no key), refreshed at most every 45 minutes.
- **Prayer times** — a chip counting down to the next prayer, a Hijri-date chip, and a hero listing today's
  five times. Timings from [Aladhan](https://aladhan.com/prayer-times-api), method 20 (Kemenag), fetched for
  today and tomorrow at most every 12 hours.
- **Headlines** — one hero per feed with its top two stories: Antara News, CNN Indonesia and The Verge by
  default, refreshed at most every 30 minutes.

Five more sources are fetched only after their own switch in settings — **all off by default**:

- **BMKG weather warnings** — the official severe-weather nowcast RSS
  (`bmkg.go.id/alerts/nowcast/id/rss.xml`, open data, no key), every 15 minutes. Alerts name the
  districts they cover in the item description itself, so one fetch is enough; the **warning area**
  row narrows them to a province or district word (empty falls back to the city). A warning keeps
  its row for at most 6 hours and always carries its "BMKG · N mnt ago" issue age.
- **BMKG earthquakes** — `data.bmkg.go.id` `gempaterkini.json` (open data), every 5 minutes. Only
  quakes at or above the **magnitude floor** (M5.0 default, cycles 4.0–6.0) whose region text matches
  the optional **quake area** (empty = all of Indonesia) qualify; a fresh quake keeps its row for
  an hour — the app never claims "felt" or "local" without data.
- **Air quality** — Open-Meteo's free air-quality API (CAMS): the current **US AQI** with its EPA
  band label (Baik, Sedang, Sensitif, Tidak sehat, …), hourly.
- **Rain forecast** — the same Open-Meteo forecast's `precipitation_probability`: the first hour
  within 12 whose chance reaches 40%. A probability, never a promise — the percent stays on the chip.
- **Exchange rate** — [frankfurter.dev](https://frankfurter.dev) (free, keyless, ECB reference
  rates, once a weekday). The pair cycles USDIDR, EURIDR, SGDIDR, JPYIDR, AUDIDR, GBPIDR; the chip
  always shows the rate's own publication date.

Chips stay pinned; heroes crossfade every `turn_seconds`. The prayer chip still counts down and drops once
its time passes.

## Turn it on

The launcher's `home_glance` key names the packages whose providers feed the panel (`config.xml`, a theme, or
`config.json` on the TV):

```json
"home_glance": ["io.github.sprazuto.homeglance"]
```

Uninstalling the app, or emptying the key, hides the panel again.

## Settings

Opening the app shows a live preview of the rows and lets you:

- change the **city and country** (Bandung, Indonesia by default) — used for the geocoding lookup and the
  prayer-times API;
- switch each source (weather, prayer times, headlines, warnings, quakes, air, rain, FX) on or off —
  a source that is off is never fetched and serves no rows;
- set the warning and quake **areas**, the quake **magnitude floor**, and the **FX pair**;
- fetch everything now.

## How the fetching works

Two triggers, one background thread:

1. **On demand** — whenever the launcher queries the provider (each time Home shows), any copy past its stale
   age is refetched in the background; failures wait 15 minutes before retrying. Nothing runs while Home is
   off screen.
2. **Periodic** — a `JobScheduler` job (`RefreshJob`) every 6 hours on any network keeps the copies fresh when
   Home never asks, and is re-armed at boot.

A fetch that fails or answers something unparsable leaves the last good copy in place, so the panel keeps
showing it.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | The only way the three sources reach the TV; the launcher itself has none. |
| `ACCESS_NETWORK_STATE` | Lets the periodic job declare its "on any network" constraint. |
| `RECEIVE_BOOT_COMPLETED` | Re-arm the periodic job after a reboot. |

The exported provider (`io.github.sprazuto.homeglance.turns`) is read-only and serves only the text Home
shows: no links, no accounts, no location beyond the city name the owner typed.

## Protocol

The provider answers `content://io.github.sprazuto.homeglance.turns/turns` with the columns
`top_line, word, start_ms, end_ms, colour, calendar, turn_seconds, kind, hero_title, hero_body, hero_image` —
the same contract as `game_day` (`docs/modules.md`), plus `home_glance`'s extensions: `start_ms` and `end_ms`
of `0` mean a timeless row shown as static text, `kind` pins a row as a chip or rotates it through the hero
card, and `hero_image` is a `content://` URI served through `openFile` (`/img/<name>.png`, the emoji icons the
app renders into `files/icons/`).
