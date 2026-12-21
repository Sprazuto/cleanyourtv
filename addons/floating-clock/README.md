# Floating Clock

A minimalist floating `HH:mm.ss` clock screensaver over a subtle, slow-shifting ambient glow: the first five digits
and separators float gently in place with staggered offsets and soft tilt, drifting slowly upward only across a carry
(±1.6 s), while the last second digit flows continuously upward as a swaying vertical stream that fades at the edges.
The whole clock drifts imperceptibly around the screen for burn-in protection, drawn live on the TV.

On cleanyourtv's Home it is also a module card, **Floating Clock**: press OK on it to start the clock at once, and
any key to return. The app adds one tile — the clock itself; while the clock is up, hold OK (or press MENU) for
the settings screen.

- Package: `io.github.shiruiliu.floatingclock`
- Author: [@shirui-liu](https://github.com/shirui-liu)
- Tested on: TCL Google TV (`TCL C02_2K_GLB`, Android 9)

## Clock over other apps

The settings screen (hold OK inside the clock) can also pin a small clock **on top of
other apps** — the same hand, `HH:mm` on a dim pill, still in its corner. The window never moves:
no drift, no bob — only its width opens for news. Burn-in care comes from the adjustable opacity
(35–95%) and from the pill only repainting while the screen is on. Turn **Clock over
other apps** on; the first time, Android asks for the "display over other apps" permission. Position (a
screen corner), size and opacity each cycle on OK. The window never takes the remote: it is
`FLAG_NOT_TOUCHABLE` + `FLAG_NOT_FOCUSABLE`, and it only repaints while the screen is on. It comes back by
itself after a reboot or an app update.

The pill is not only a clock. By default it behaves like a **dynamic island**: it rests as a bare
clock, and widens to the right with a soft spring — anchored to its corner edge so the digits
never shift — stacking every relevant item side by side in short segments, then folding back.
Two kinds of news open it: persistent states each hold a segment for as long as they last (a
ringing reminder, the final countdown before an azan or a reminder — and the
weather, which is always lit while it exists), while passing news flashes a segment once (a new
notification, an approach beat, a calendar event or holiday glancing in on its sparse random
turn, a Wi-Fi or storage change).
Up to three flashes show at once, the rest queue and take turns; the island never flickers for
the same item twice, and only the azan's arrival moment stands alone. Every flash stays up for
at least **ten seconds** — counted once the widen animation settles, longer for longer text
(capped at twenty) — and a refresh that lands mid-dwell updates the text without stretching
it. Under reduced-motion settings (animator scale 0) every change snaps instead.

The info slot sits on the right, behind a thin divider, showing a small animated icon and a short
line — no emoji. When the **Home Glance** add-on is installed the pill reads its exported `/turns`
provider (no permission, no network):

- **Prayer time** — within **60 minutes** of the next prayer the island beats a brief reminder
  (`11:47` beside the minaret): once every 15 minutes from 60 to 30 minutes out, once every 5
  minutes from 30 to 10 minutes out; the last **10 minutes** hold a persistent `m:ss` countdown
  segment beside whatever else is lit.
- **Azan** — at the prayer's moment the minaret alone pulses an expanding halo for about **30
  seconds**, taking the whole info slot, then the pill rests again — the provider's linger
  window never stretches it.
- **Weather** — an animated sky icon beside the degrees: sun or moon when clear, sun/moon behind
  cloud, overcast, fog, drizzle, rain, snow or thunder, drawn from the provider's WMO code and
  day/night flag.

The slot can rotate more sources, each with its own settings toggle:

- **Notifications** — the newest worthwhile TV notification: a bell icon and its title + body
  text (a live score, "ready to cast"), wrapping to at most two lines in the island. Meaningless
  ongoing/system notices, group summaries and our own notice are filtered out; messaging and
  social apps show only the app name, never the message text, and every title is stripped of
  emoji and clipped. Needs **notification access**, granted once from
  the settings row that appears, or over ADB:
  `settings put secure enabled_notification_listeners io.github.shiruiliu.floatingclock/io.github.shiruiliu.floatingclock.NotifyService`
- **Calendar events** — the next event of a pasted iCal address (the add-on fetches it itself,
  `https://` or `webcal://`, the last good copy survives a failed fetch), and Game Day's next match
  when that add-on is set up. An event only matters on its own day — ended events and tomorrow's
  never show — and it never stands as a segment: while it is relevant it glances for about ten
  seconds inside sparse random windows (a 45–90-minute roll each gap, deterministic per day so a
  restart adds nothing). Upcoming events glance their clock time, a live one its title. The
  settings row shows only the link's host — the secret path stays hidden.
- **Reminders** — daily `HH:mm label` entries managed in-app (no network); they approach like
  the azan (quickening beats, a `m:ss` countdown for the last ten minutes) and then ring with
  their label for ten minutes.
- **Wi-Fi signal** — a three-arc icon, lit arcs = signal level. The network name is never read,
  stored or drawn.
- **Storage free** — a small readout like `8G`; off by default.

Five more provider sources plus a second iCal feed are all **off by default** — each lights only
after its own switch is flipped, so the pill is never flooded:

- **Weather warnings** — BMKG's severe-weather nowcast alerts matching the owner's area, while
  they are valid (warning icon, the alert's short text).
- **Earthquakes** — the latest BMKG quake at or above the chosen magnitude floor (5.0 default),
  for an hour after it lands.
- **Air quality** — the US AQI with its EPA band label (Baik, Sedang, …), refreshed hourly.
- **Rain forecast** — the first hour within 12 whose precipitation probability reaches 40%
  (`Hujan 80% · 20.00`) — a probability, never a promise.
- **Headlines** — each new top story from Home Glance's feeds flashes once.
- **Exchange rate** — the chosen pair (`USD→IDR` default) with the ECB rate's own date, so a
  weekend rate reads as dated.
- **Holidays & agenda** — a second iCal feed with a seven-day horizon, prefilled with Google's
  public "Holidays in Indonesia" calendar; the row shows only its host. A holiday glances only
  while it is actually on — never the day before — inside the same sparse random windows, so it
  never sticks all day.

Two master switches sit below them: **Pause info** collapses the pill to the plain clock without
touching any source, and **Quiet hours** (default 22:00–06:00, whole-hour bounds that may wrap
midnight) silences the flashing segments — ambient state like the weather, a countdown or a
ringing reminder still shows.

The info slot is customizable in settings:

- **Info items** — `All`, `Prayer` only, or `Weather` only (filters the provider rows only; each
  other source has its own toggle).
- **Info style** — `Island` (default) is the dynamic-island behaviour above: a plain clock that
  widens for news. `Rotate` instead shows one item at a time continuously (the azan always takes
  the slot alone; with a single quiet source the weather still rotates in for the last 10 seconds
  of each minute; with more sources they take a 10-second turn each, highest priority first);
  `Together` shows up to three items side by side by priority.

The provider's `icon` column carries the marker (`wmo:<code>:<d|n>`); readers that do not know the
column ignore it. Provider data re-reads on change and every 30 seconds; without Home Glance, or
with **Dynamic info** switched off in settings, the pill stays a plain clock.

The permission can also be granted (or revoked) over ADB instead of the prompt:

```bash
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'appops set io.github.shiruiliu.floatingclock SYSTEM_ALERT_WINDOW allow'
```

## Permissions

- `SYSTEM_ALERT_WINDOW` — asked at first enable (or by the `appops` line above) so the overlay window can
  sit on top of other apps.
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` — a small foreground service owns the overlay
  window so it survives leaving the app; its notice is the lowest-importance channel.
- `RECEIVE_BOOT_COMPLETED` — brings the overlay back after a reboot when it was left on.
- `POST_NOTIFICATIONS` — lets that service notice show on builds that gate it; never requested by the app.
- `INTERNET` — fetches only the iCal links in settings (the pasted calendar and the agenda feed);
  nothing else is sent anywhere. Not required for the clock itself.
- `ACCESS_WIFI_STATE` — reads Wi-Fi signal strength for the status icon; the SSID is never read.
- Notification access (a special access toggle, not a manifest permission) — the
  `NotificationListenerService` reads the newest notification for the pill, only after the owner
  grants it in system settings or over ADB (line above).

## Font licence

The bundled `Outfit` typeface (`app/src/main/res/font/outfit.ttf`) is copyright The Outfit Project Authors
([Outfit-Fonts](https://github.com/Outfitio/Outfit-Fonts)) and licensed under the SIL Open Font License 1.1; see
[`FONT-LICENSE-OFL.txt`](FONT-LICENSE-OFL.txt).

## Build and install

JDK 17 and Android SDK 34, as for the launcher. From the repo root:

```bash
cd addons/floating-clock && ./gradlew assembleRelease && cd ../..
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py --push addons/floating-clock/app/build/outputs/apk/release/app-release.apk /data/local/tmp/addon.apk
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'pm install -r /data/local/tmp/addon.apk; rm -f /data/local/tmp/addon.apk'
```

Press Home: the launcher asks once whether to show the card.

## Use it as the screensaver

Settings > Device Preferences > Screen saver > **Floating Clock** (the menu's name depends on the TV), or:

```bash
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'settings put secure screensaver_components io.github.shiruiliu.floatingclock/.FloatingClockDream'
```

To see it without waiting, start the screensaver now:

```bash
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'am start -n com.android.systemui/.Somnambulator'
```

## Remove

```bash
TV_HOST=<tv ip> tools/venv/bin/python -I tools/tv.py 'pm uninstall io.github.shiruiliu.floatingclock'
```

If it was the screensaver, pick another one in Settings.
