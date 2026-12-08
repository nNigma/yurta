# Yurta

[Русская версия](README.ru.md) · [Instructions for an AI agent](AI_SETUP.md)

![Galaxy Z Fold 7 standing in tent pose with the outer screen on](docs/tent.jpg)

Yurta keeps the outer screen of a Samsung Galaxy Z Fold 7 on while the phone stands on a desk half-open, like a little tent (in Russian the pose is called a little house). The name is a yurta: a round tent that holds itself up. By default One UI turns that screen off as soon as the phone is unfolded past a small angle and switches to the inner one, so the "tent" pose is useless as a desk clock. There is no setting for it. Yurta notices the pose and holds the outer screen on, with a horizontal lock screen and Always On Display.

The app UI is in Russian for now. English strings are not done yet.

## How it works

- A foreground service listens to the hinge angle sensor (`TYPE_HINGE_ANGLE`). By default "tent" means 5 to 110 degrees.
- When the angle sits in that range and has not moved more than 5 degrees for 3 seconds, the app checks the posture with the accelerometer (see below). If that passes, it asks Android to pretend the device is in the `TENT` posture: `cmd device_state state 1`. The command runs with shell rights through [Shizuku](https://shizuku.rikka.app/), so the phone does not need root.
- Why `TENT` and not `CLOSED`: in `CLOSED` the stock Always On Display is vertical. In `TENT` Samsung shows it horizontally.
- Why the override is set only after you unfold: Android drops an override that was set while the hinge is closed as soon as the base state changes. So Yurta waits until the angle is already in the tent range and stable.
- Every 30 seconds, and after every command, the app reads `cmd device_state state`. If the override has disappeared, it is applied again (not more often than every 5 seconds).
- When the angle leaves the range, the app runs `cmd device_state state reset`, but only if the automation set the override. An override you set with the "Включить сейчас" button is left alone.
- Without Shizuku or its permission nothing breaks, the app only shows the reason in its notification and on the main screen.

### Posture check (accelerometer)

The hinge angle alone is not enough: a half-open phone held in your hands like a book, or standing like a laptop, has the same angle. With the setting "Проверять положение" on (default), the accelerometer is read only while the angle is in range and no override is set (it is unsubscribed otherwise, to save battery). The gravity vector is averaged over the stabilization window and the override is set only if all of this holds:

- the long edge is horizontal: `|gy| / |g| < 0.35`;
- the hinge is on top: `gx` is negative (the sensor sits in the half where the x axis points down in tent pose) and `|gx| / |g| > 0.4`;
- the phone is still: the mean spread of the vector over the window is below 0.12 m/s².

The main screen shows the current verdict: "стоит домиком" or the reason why not. Measured on a Fold 7 at 90 degrees: tent `g = (-8.98, 0.00, -4.14)`, book in hands `(0.23, 9.67, 0.72)`, laptop `(9.63, -0.14, 1.44)` or `(1.24, -0.11, 9.66)` depending on which half stands up. The thresholds and the sign are specific to this phone.

### Lock screen rotation

For the lock screen and AOD on the outer screen to be horizontal, the system setting `lock_screen_allow_rotation` must be 1 (scope `system`, not `secure`). With the setting "Горизонтальный экран блокировки" on (default) and Shizuku ready, Yurta reads it before the first override and, if it is not `1`, sets it. Locking the phone in another pose (for example as a book) can still bring the lock screen and AOD up vertically on the outer screen after you stand the phone in tent pose. For that, after setting the override Yurta also forces the outer display to landscape (`wm user-rotation -d 0 lock 3`, 270 degrees on the Fold 7) and releases it (`free`) before clearing the override. There is a short flash of the vertical AOD (about a second) before it turns. When you fold the phone, Yurta sets `lock_screen_allow_rotation` to 0 and puts the screen to sleep once, so that the AOD of the closed phone is vertical again (it is set back to 1 before the next tent pose). The previous value is saved, and the button "Вернуть как было" restores it. By hand it is:

```bash
adb shell settings put system lock_screen_allow_rotation 1
```

The app has no `INTERNET` permission, so it cannot send anything anywhere.

## Requirements

- Samsung Galaxy Z Fold 7 (SM-F966B), Android 17 / One UI. See "Tested on" below for what is and is not verified.
- [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api) from Google Play.
- Wireless debugging or USB debugging enabled (needed to start Shizuku).

## Install

1. Install Shizuku from Google Play.
2. Enable Developer options (Settings, About phone, Software information, tap "Build number" 7 times), then enable **Wireless debugging** or **USB debugging**.
3. Open Shizuku and start it. With wireless debugging you can do it on the phone itself, Shizuku has a step-by-step pairing guide. With USB debugging you can start it from a computer:
   ```bash
   adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
   ```
   Shizuku also shows the exact command in the app ("View command"), prefer that one if it differs.
4. Download `app-debug.apk` (the Yurta debug build) from [Releases](../../releases) and install it (allow installs from your browser or file manager when asked). It is a debug build, so Play Protect may warn you.
5. Open Yurta and tap **Выдать разрешение** ("Grant permission"). Shizuku shows a dialog, allow it. The Shizuku block on the main screen should say "Готов" (ready).
6. Make sure the **Авто** switch is on.
7. Check: stand the phone in the tent pose and wait 3 or 4 seconds. The outer screen should stay on.

### After a reboot

Shizuku does not survive a reboot (without root). After every restart start Shizuku again (step 3). Until then Yurta shows "Shizuku не запущен" in its notification, with a button that opens Shizuku, and does nothing else. Shizuku itself can start on boot over wireless debugging (an option inside the Shizuku app, needs Wi-Fi); that is Shizuku's feature, not Yurta's. Yurta itself is registered to start on boot, but that is not verified, see below. If it is not running, just open the app once.

## Settings

| Setting | Default | What it does |
|---|---|---|
| Авто | on | Turns the automation on or off |
| Минимальный / максимальный угол | 5 / 110 degrees | Angle range that counts as "tent" |
| Проверять положение | on | Accelerometer check (see above) |
| Горизонтальный экран блокировки | on | Sets `lock_screen_allow_rotation` through Shizuku, with a "restore" button |
| Задержка стабилизации | 3 s | How long the angle must stay steady before the override is set |
| Включить сейчас / Сбросить | | Set or clear the override by hand |
| Свои часы вместо AOD | off | Fallback: Yurta's own landscape clock on the outer screen (second clock with a city of your choice, notifications, pomodoro timer, 2% brightness). Use it only if the stock AOD does not suit you |

The main screen also shows the hinge angle, the base state and the override state.

## Build from source

You need JDK 17 and the Android SDK (platform 37.2, build-tools 37.0.0).

```bash
git clone <this repo>
cd yurta
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # path to your SDK
export JAVA_HOME=/path/to/jdk-17
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Stack: Kotlin, Jetpack Compose, AGP 9.5.3, Shizuku API 13.1.5.

## Tested on / Known limitations

Tested only on a **Samsung Galaxy Z Fold 7, SM-F966B, Android 17**. The scenario "fold, lock, unfold, stand in tent pose" gives the outer screen, a horizontal lock screen and a horizontal AOD. The posture check was tried on that phone: the tent pose (both ways round) sets the override, the book pose in hands and the laptop pose (both halves) do not.

Not verified:

- The Quick Settings tile (it exists in the code, not tried on a phone).
- Automatic start after reboot (`BOOT_COMPLETED`).
- Automatic setting of `lock_screen_allow_rotation` from a state other than `1`, and the "restore" button (on the test phone the value was already `1`).
- Battery drain. The service runs all the time and polls once a second, so expect some cost.
- The own-clock mode: the pomodoro timer and notifications on it were not checked on a phone.
- Any other phone. State numbers and names differ between devices, the app hardcodes state `1` as `TENT`. Other Samsung foldables may or may not work. See [AI_SETUP.md](AI_SETUP.md) for how to check.

Known quirk: when you unfold the phone out of the tent pose, the inner screen turns on with a delay of about a second, because the app wakes the screen twice after clearing the override.

## Undo everything

```bash
adb shell cmd device_state state reset
adb shell settings delete system lock_screen_allow_rotation
adb uninstall dev.rgb.yurta
```

The first command clears the override. The second removes the rotation setting (the app also has a "Вернуть как было" button that restores the value it saw before; if you had your own value, put it back with `settings put`). The third removes the app. A reboot also clears any override.

## License

MIT, see [LICENSE](LICENSE).
