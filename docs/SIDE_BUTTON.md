# The side button

**Status: built and tested offline only; not yet tried on a unit.** That the button sends `F11` is also still to be
confirmed on a unit.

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

## Build

On a machine where `./kit setup` has run (SDK tools and this machine's app key), from the repo folder:

```sh
( . setup/env.sh; sources/button/build.sh )      # host test, then sources/button/out/button.apk
```

If the button turns out to send another key, change `KEY` in `ButtonService.java`.

## Install and turn on

```sh
adb -s <serial> install -r sources/button/out/button.apk
# add the service; those already on stay on
adb -s <serial> shell 'k=enabled_accessibility_services
  rest=$(settings get secure $k | tr ":" "\n" | grep -v -e "^com.clip.button/" -e "^null$" -e "^$" | tr "\n" ":")
  settings put secure $k "${rest}com.clip.button/com.clip.button.ButtonService"
  settings put secure accessibility_enabled 1; settings get secure $k'
```

Or, on the unit: the app shows a button to the Accessibility settings while the service is off. An update must be
signed with the same key, so build on the same machine (or uninstall first).

## Turn off or uninstall

In the Accessibility settings, or:

```sh
adb -s <serial> shell 'k=enabled_accessibility_services
  rest=$(settings get secure $k | tr ":" "\n" | grep -v -e "^com.clip.button/" -e "^null$" -e "^$" | tr "\n" ":")
  if [ -n "$rest" ]; then settings put secure $k "${rest%:}"; else settings delete secure $k; fi'
adb -s <serial> uninstall com.clip.button
```

## Limits

- **Screen on only.** With the screen off, Android 15 does not pass the key to accessibility services (from its
  source; not yet seen on a unit).
- After a restart with a screen lock, it works once the unit has been unlocked for the first time.
- "Force stop" in the app's settings turns the service off.
- `adb shell input keyevent F11` does not test it: Android hides injected keys from accessibility services. Press the
  button; `adb logcat -s SideButton` shows each press and its action.
- It is an ordinary app: a wipe removes it, and `provision.sh build` does not include it.
