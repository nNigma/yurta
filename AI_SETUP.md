# AI_SETUP: installing and configuring Yurta with an AI agent

This file is for an AI agent with a terminal and `adb` (Claude Code or similar) that sets up Yurta for a human. Read all of it before running anything.

Legend: **[verified]** means the command or output was confirmed on a real Galaxy Z Fold 7 (SM-F966B, Android 17) while building the app. **[unverified]** means it comes from Android or Shizuku documentation or from the code and was not run on the phone. Do not present unverified things to the user as confirmed.

## 1. Goal

Install the Yurta APK, get Shizuku running, grant Yurta the Shizuku permission, let Yurta set `lock_screen_allow_rotation` (or set it by hand), and confirm that standing the phone in the tent pose makes Android report an override of the `TENT` device state.

Yurta works by running `cmd device_state state 1` (the `TENT` posture) with shell rights through Shizuku. It does not need root.

## 2. Who does what

Ask the human first:

1. Which phone is it? Yurta is verified only on the Galaxy Z Fold 7 (SM-F966B). Any other model means you follow section 6 and tell the human it is experimental.
2. Is `adb` installed on this computer, and is the phone connected by USB (or paired over Wi-Fi)?
3. Is it OK to change the system setting `lock_screen_allow_rotation`? (Ask, do not assume.)
4. Where does the APK come from? Only from this repository's Releases page, or built from this repository's source. Nothing else.

The human does these by hand. You cannot and must not do them:

- Enable Developer options and USB debugging (or Wireless debugging) on the phone.
- Tap "Allow" on the "Allow USB debugging?" dialog and confirm the computer's key.
- Install Shizuku from Google Play.
- Tap "Allow" in the Shizuku permission dialog that appears when Yurta asks for access.
- Allow notifications for Yurta if Android asks.

## 3. Steps

Run each command, compare with the expected output, and stop at the first mismatch (see section 7).

### 3.1 Phone is visible

```bash
adb devices
```

Expected: one line `<serial>	device`. Not `unauthorized`, not empty. [verified]

If several devices are listed, use `adb -s <serial>` for every command below. Do not print the serial back to the human unless needed.

### 3.2 Model check

```bash
adb shell getprop ro.product.model
adb shell getprop ro.build.version.release
```

Expected on the verified setup: `SM-F966B` and `17`. [unverified: the property names are standard Android, the values are what the verified phone is.]

If the model differs, continue only after reading section 6.

### 3.3 Device states

```bash
adb shell cmd device_state print-states
```

Expected: a list of states with identifiers and names, including one named `TENT` with identifier `1`. Output captured on a Fold 7 (SM-F966B, Android 17):

```
Supported states: [
  DeviceState{identifier=0, name='CLOSED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=1, name='TENT', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=2, name='HALF_OPENED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=3, name='OPENED', app_accessible=true, cancel_when_requester_not_on_top=false},
  DeviceState{identifier=4, name='CONCURRENT_INNER_DEFAULT', app_accessible=true, cancel_when_requester_not_on_top=true},
  DeviceState{identifier=5, name='CONCURRENT_OUTER_DEFAULT', app_accessible=true, cancel_when_requester_not_on_top=false},
]
```

Current state:

```bash
adb shell cmd device_state state
```

Expected: lines starting with `Base state:` and, when an override is active, `Override state:`, each with `name='...'`. [verified, this is what the app parses]

### 3.4 Shizuku installed and running

Ask the human to install Shizuku from Google Play, then check:

```bash
adb shell pm list packages moe.shizuku.privileged.api
```

Expected: `package:moe.shizuku.privileged.api`. [unverified command, standard `pm`]

Start Shizuku over adb:

```bash
adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
```

Expected: the script prints some lines and finishes without an error, and the Shizuku app shows "Shizuku is running". [partly verified: on the verified phone Shizuku was started over adb with the command that the Shizuku app shows under "View command", which pointed to a `libshizuku.so` path inside the app's install directory (it was run again later in the same way and worked). If `start.sh` does not exist, ask the human to open Shizuku, tap "View command", and give you that command.]

Do not run `adb tcpip`, do not change any other debugging setting to start Shizuku.

### 3.5 Install the APK

```bash
adb install -r path/to/app-debug.apk
```

Expected: `Success`. [verified]

If the install fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signature differs from an earlier build), ask the human before running `adb uninstall dev.rgb.yurta`, because uninstalling wipes the app's settings.

### 3.6 Grant the Shizuku permission

This is the human's step. Ask them to open Yurta and tap "Выдать разрешение" ("Grant permission"), then tap Allow in the Shizuku dialog. The Shizuku block in Yurta should read "Готов, разрешение выдано." [verified]

You can open the app for them:

```bash
adb shell monkey -p dev.rgb.yurta -c android.intent.category.LAUNCHER 1
```

[unverified, standard `monkey` launch]

### 3.7 Rotation setting

Yurta sets this itself through Shizuku before the first override (switch "Горизонтальный экран блокировки", on by default) and remembers the previous value ("Вернуть как было" restores it). Do the manual steps below only for reference, for rollback, or if the switch is off. Read the current value first and remember it for rollback:

```bash
adb shell settings get system lock_screen_allow_rotation
```

Expected: `null` (not set) or `0` or `1`. [verified, returned `1` on the test phone]

Then, with the human's OK, if Yurta is not going to do it:

```bash
adb shell settings put system lock_screen_allow_rotation 1
```

Expected: no output. [verified] The scope must be `system`. `secure` does not work.

Besides this setting, after the override Yurta runs `wm user-rotation -d 0 lock 3` on the outer display (it becomes display 0 under the override) and `wm user-rotation -d 0 free` / `-d 1 free` before clearing it. When the phone is folded after the tent pose, Yurta also sets `lock_screen_allow_rotation` to 0 and sends `KEYCODE_SLEEP` (the AOD of the closed phone stays horizontal otherwise); it sets 1 again before the next override. If the outer screen is left rotated after a failure, run both `free` commands. [verified on the test phone: `lock 3` gave the correct landscape, `lock 1` gave it upside down]

### 3.8 Auto mode

Ask the human to check that the "Авто" switch in Yurta is on (it is on by default). Yurta's UI is in Russian.

## 4. Verify the result

Ask the human to stand the phone on a desk in the tent pose (hinge on top, long edges on the desk) (about 5 to 110 degrees) and wait 4 to 5 seconds. Then:

```bash
adb shell dumpsys device_state | grep -E "mBaseState|mOverrideState|Override Request"
```

Expected while in the tent pose: `mBaseState` shows `HALF_OPENED`, `mOverrideState` shows the `TENT` state (not empty), and the Override Request shows `active true`. [verified for the grep and the field names. On the verified phone, a manual override showed `mOverrideState` set and `Override Request active true`, and after reset it was empty and `active false`. The `TENT` value specifically is by design, and the human confirmed the visible result.]

Yurta checks the posture with the accelerometer before it sets the override, so holding the half-open phone in hands like a book, or standing it like a laptop, must NOT produce an override (on the test phone neither did). The main screen of Yurta shows the verdict under "Положение". The hinge sensor reports only on change, so right after install the angle may show "?"; Yurta then falls back to the base state (`HALF_OPENED`) and lets the accelerometer decide.

The human-visible result: the outer screen stays on and shows a horizontal lock screen or AOD.

After unfolding the phone beyond the range (above 110 degrees) or closing it, the override should clear within about 5 seconds. [verified by design and manual use, timing approximate]

Logs, if something looks wrong:

```bash
adb logcat -s Yurta
```

[verified]

## 5. Not verified on any phone

Say this to the human instead of promising it works:

- The Quick Settings tile.
- Start after reboot (`BOOT_COMPLETED`).
- Battery drain.
- Pomodoro and notifications in the own-clock mode.

After every phone reboot Shizuku must be started again by the human or by you (step 3.4). That is how Shizuku works without root.

## 6. Other models, or no `TENT` state

Yurta hardcodes `cmd device_state state 1` as `TENT`. On a different model the number may mean something else.

1. Run `adb shell cmd device_state print-states`. [unverified output format]
2. If there is no state named `TENT`, Yurta will not work as designed. Stop and tell the human. Do not try other numbers on your own.
3. If `TENT` exists with an identifier other than `1`, the source needs a change: in `app/src/main/java/dev/rgb/yurta/Yurta.kt`, function `apply()`, replace `"1"` with that identifier, then rebuild (`./gradlew assembleDebug`) and reinstall. Tell the human that this is untested on their model.
4. Before experimenting by hand, know that `adb shell cmd device_state state reset` always undoes an override, and a reboot does too.
5. Check that the model has a hinge angle sensor at all. The app logs "датчик угла шарнира не найден" in `adb logcat -s Yurta` if it does not.

## 7. Common failures

| Symptom | Likely cause | What to do |
|---|---|---|
| `adb devices` shows nothing | Debugging off, bad cable, charge-only mode | Ask the human to enable USB debugging and pick "File transfer" mode |
| `unauthorized` | RSA key not confirmed | Ask the human to tap Allow on the phone. Never bypass it |
| Yurta says "Shizuku не запущен" | Shizuku not running (typical after reboot) | Start Shizuku (step 3.4) |
| Yurta says "Запущен, но разрешения нет" | Permission not granted | Human taps "Выдать разрешение" and Allow in Shizuku |
| Yurta says "Разрешение есть, подключаюсь…" for long | Shizuku service just restarted | Wait a few seconds, then reopen Yurta |
| Shizuku stops by itself | Wireless debugging was turned off or the Wi-Fi network changed | Start Shizuku again |
| `start.sh` not found | Different Shizuku version or path | Use the command from Shizuku's "View command" screen |
| Override never appears | Auto off, the posture check rejects the pose (the main screen shows the reason under "Положение"), angle outside 5 to 110, or angle not steady for 3 s | Check the Yurta main screen (angle, Base state), adjust range |
| Override appears, screen still turns off | Not in the verified setup, or another app/policy interferes | Check `dumpsys device_state`, report to the human, do not guess |
| Lock screen or AOD is vertical | Rotation setting missing | Step 3.7, and make sure it is `system` scope |
| Screen black for a second after unfolding | Known behavior, the app wakes the screen twice | Nothing to fix |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Earlier build with another signature | Ask before uninstalling, it wipes settings |

## 8. What you must not do

- Do not install APKs from third-party sites, mirrors, or messages. Only this repository's Releases or a build from this source.
- Do not change security settings (Play Protect, developer security options, `adb tcpip`, unknown-sources policy, permissions of other apps) without asking the human first and explaining why.
- Do not tap through permission dialogs on the phone with `adb shell input` to grant things the human should grant. The Shizuku permission and the adb key confirmation are the human's decision.
- Do not try other `device_state` numbers on your own. Use `print-states` and section 6.
- Do not print the phone's serial number or account details into shared logs or issue reports.
- Do not leave the phone in a modified state if something fails halfway: roll back (next section).

## 9. Roll back

```bash
adb shell cmd device_state state reset
```

Clears the override. [verified]

```bash
adb shell wm user-rotation -d 0 free
adb shell wm user-rotation -d 1 free
```

Releases the forced rotation of the displays, if Yurta left it. [verified]

```bash
adb shell settings put system lock_screen_allow_rotation <value from step 3.7>
```

If step 3.7 returned `null`, remove the setting instead:

```bash
adb shell settings delete system lock_screen_allow_rotation
```

[unverified `delete`, standard `settings`]

Remove the app (this also wipes its settings, ask first if the human wants to keep them):

```bash
adb uninstall dev.rgb.yurta
```

[verified]

Shizuku is separate. The human can stop it from its own app or uninstall it like any other app. A phone reboot stops Shizuku and clears any override.
