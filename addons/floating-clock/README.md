# Floating Clock

A minimalist floating `HH:mm.ss` clock screensaver over a subtle, slow-shifting ambient glow: the first five digits
and separators float gently in place with staggered offsets and soft tilt, drifting slowly upward only across a carry
(±1.6 s), while the last second digit flows continuously upward as a swaying vertical stream that fades at the edges.
The whole clock drifts imperceptibly around the screen for burn-in protection, drawn live on the TV with no network.

On cleanyourtv's Home it is also a module card, **Floating Clock**: press OK on it to start the clock at once, and
any key to return. The app adds two tiles: **Floating Clock** opens the clock; **Floating Clock settings** opens
the small settings screen, which also starts the clock.

- Package: `io.github.shiruiliu.floatingclock`
- Author: [@shirui-liu](https://github.com/shirui-liu)
- Tested on: TCL Google TV (`TCL C02_2K_GLB`, Android 9)

## Clock over other apps

The settings screen (the **Floating Clock settings** tile) can also pin a small drifting clock **on top of
other apps** — the same
hand, `HH:mm` on a dim pill, wandering slowly inside its corner for burn-in protection. Turn **Clock over
other apps** on; the first time, Android asks for the "display over other apps" permission. Position (a
screen corner), size and opacity each cycle on OK. The window never takes the remote: it is
`FLAG_NOT_TOUCHABLE` + `FLAG_NOT_FOCUSABLE`, and it only repaints while the screen is on. It comes back by
itself after a reboot.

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

Still no `INTERNET` permission: nothing leaves the TV.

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
