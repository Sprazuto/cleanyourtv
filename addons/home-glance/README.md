# Home Glance

Weather, the next prayer time and the day's headlines on the launcher's Home panel — no app has to be opened.
The app is only a fetcher plus a read-only provider; the launcher reads the rows and never goes online itself.

## What Home shows

The panel under the clock rotates through one row per source:

- **Weather** — "Bandung · 26°C · Berawan", a blue bar. Current conditions from
  [Open-Meteo](https://open-meteo.com/) (free, no key), refreshed at most every 45 minutes.
- **Prayer times** — "Sholat berikutnya · Ashar in 1h 20m", a green bar that counts down to the next prayer.
  Timings from [Aladhan](https://aladhan.com/prayer-times-api), method 20 (Kemenag), fetched for today and
  tomorrow at most every 12 hours.
- **Headlines** — the top story of each feed, a grey bar: Antara News, CNN Indonesia and The Verge by default,
  refreshed at most every 30 minutes.

Rows without a time (weather, headlines) show as rotating static text; the prayer row counts down.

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
- switch each source (weather, prayer times, headlines) on or off;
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
`top_line, word, start_ms, end_ms, colour, calendar, turn_seconds` — the same contract as `game_day`
(`docs/modules.md`), plus `home_glance`'s extension: `start_ms` and `end_ms` of `0` mean a timeless row shown
as static text.
