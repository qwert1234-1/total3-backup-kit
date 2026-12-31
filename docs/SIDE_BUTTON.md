# The side button

**Status: built and tested offline only; not yet tried on a unit.** That the button sends `F11` is also still to be
confirmed on a unit. Since K54 (2026-12-30) every image contains the app; no image with it has been built or booted
yet.

On the AOSP image the physical side button does nothing. The app in `sources/button/` ("Side button",
`com.clip.button`) gives it a job. A **short press opens the volume control**: the unit has no volume keys. It is an
accessibility service that only receives keys: it acts on the side button, lets every other key through, cannot read
the screen and requests no permissions.

## Choosing what it does

Open **Side button** in the app list and tap the action under each kind of press. Changes apply at once.

| Press | Default | Timing |
|---|---|---|
| Short | Volume control | on release |
| Long | Nothing | after holding 0.5 s; with nothing set, a slow press counts as short |
| Double | Nothing | second press within 0.3 s; with an action set, a short press waits those 0.3 s |

Actions: nothing, volume control, volume up / down, mute, play / pause, home, back, recent apps, notifications, quick
settings, screenshot, lock the screen, power menu, or open any app that is in the app list.

## In every image (K54)

`./provision.sh build` puts the app in the image, both profiles, with no option to give:

| In the image | What |
|---|---|
| `/system/app/ClipButton/ClipButton.apk` | the app, built by setup and signed with this machine's key |
| `/system/etc/init/clip_button.rc`, `/system/etc/clip_button.sh` | turn the service on after the first boot |

The script runs after every boot as the `shell` user and acts **once per data**: it adds the service to
`enabled_accessibility_services` and leaves the marker `clip_button_default_set` in the secure settings. Turn the
service off in the Accessibility settings and it stays off. A wipe starts over: the service is on again. A flash
with `--no-wipe` over data that never had the marker turns it on too.

On a machine set up before K54 the app is not built yet, and `build` stops with `the Side button app is not built`.
Build it once, from the repo folder:

```sh
setup/build_sources.sh        # or ./kit setup: builds what is missing
```

After the flash: `adb shell settings get secure enabled_accessibility_services` names
`com.clip.button/com.clip.button.ButtonService`, and `adb logcat -d -s clip_button` shows the line of the first boot.

## Build by hand

On a machine where `./kit setup` has run (SDK tools and this machine's app key), from the repo folder:

```sh
( . setup/env.sh; sources/button/build.sh )      # host test, then sources/button/out/button.apk
```

If the button turns out to send another key, change `KEY` in `ButtonService.java`, then run
`setup/build_sources.sh` (it rebuilds when a source file is newer) and build the image again.

## Install and turn on by hand (a unit flashed before K54)

```sh
adb -s <serial> install -r sources/button/out/button.apk
# add the service; those already on stay on
adb -s <serial> shell 'k=enabled_accessibility_services
  rest=$(settings get secure $k | tr ":" "\n" | grep -v -e "^com.clip.button/" -e "^null$" -e "^$" | tr "\n" ":")
  settings put secure $k "${rest}com.clip.button/com.clip.button.ButtonService"
  settings put secure accessibility_enabled 1; settings get secure $k'
```

Or, on the unit: the app shows a button to the Accessibility settings while the service is off. An update must be
signed with the same key, so build on the same machine (or uninstall first). The same holds for an update over the
copy in the image: `adb install -r` of a build signed with another key is refused.

## Turn off or uninstall

In the Accessibility settings, or:

```sh
adb -s <serial> shell 'k=enabled_accessibility_services
  rest=$(settings get secure $k | tr ":" "\n" | grep -v -e "^com.clip.button/" -e "^null$" -e "^$" | tr "\n" ":")
  if [ -n "$rest" ]; then settings put secure $k "${rest%:}"; else settings delete secure $k; fi'
adb -s <serial> uninstall com.clip.button
```

The copy inside an image cannot be uninstalled: there, `uninstall` only removes an update installed over it. Turn
the service off instead.

## Limits

- **Screen on only.** With the screen off, Android 15 does not pass the key to accessibility services (from its
  source; not yet seen on a unit).
- After a restart with a screen lock, it works once the unit has been unlocked for the first time.
- "Force stop" in the app's settings turns the service off.
- `adb shell input keyevent F11` does not test it: Android hides injected keys from accessibility services. Press the
  button; `adb logcat -s SideButton` shows each press and its action.
- A unit flashed with an image from before K54 has it only as an ordinary app: there a wipe removes it.
