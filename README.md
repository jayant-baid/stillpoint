# Stillpoint

Daily app limits, shared limits across groups of apps, and grayscale that switches on only for the
apps you choose. For Android, open source, with no accounts, ads or
tracking.

<p>
  <img src="docs/today.png" width="160" alt="Today tab with time used, a daily goal with a streak, and daily limits">
  <img src="docs/focus.png" width="160" alt="Focus tab with a session running, apps to block, ask before opening, and schedules">
  <img src="docs/limits.png" width="160" alt="Limits tab with apps that have a daily limit and time used by the rest">
  <img src="docs/protect.png" width="160" alt="Protect tab with adult site blocking, grayscale and the limit lock">
  <img src="docs/stop-screen.png" width="160" alt="Stop screen shown when an app's limit runs out">
</p>

## What it does

- **App limits:** give an app a daily limit. When the time runs out, a full-screen stop page covers
  it until limits reset.
- **Groups:** apps in a group share one limit. Time in any of them counts against the same total,
  and when it runs out they all stop.
- **Per-app grayscale:** pick apps from a list. The screen turns gray while one of them is open and
  goes back to normal colours about a second after you switch away.
- **Focus sessions:** block the apps you choose for 15 minutes to 2 hours, or on a schedule such as
  work or before bed. Ending early takes a puzzle, or isn't possible at all with "No way out".
- **Ask before opening:** chosen apps make you wait 10 seconds, show how often you've opened them
  today, then ask how long you want. When that time is up they ask again.
- **Daily goal and streak:** set the most time you want in apps each day, and see how many days in a
  row you've met it, with the last 7 days listed.
- **Adult site blocking, no VPN and no DNS changes:** Chrome, Edge and Brave are given a built-in list
  of adult sites to refuse, through their own enterprise policies, and Google SafeSearch is turned on.
  The check happens inside the browser, so nothing slows down and browser settings stay open. It needs
  the Device Owner lock. Switching it off takes 48 hours: you ask, it stays on until then, and one tap
  keeps it on if you change your mind.
- **Hard to switch off on impulse:** turning all grayscale off takes a maths puzzle. Switching one app
  off asks whether to pause it for a few minutes, after which it comes back by itself, or, after a puzzle, for good.
- **Your own reset time:** limits reset at midnight by default, or any minute you choose. With a
  6:00 AM reset, an app you used up at 11 PM stays blocked until 6:00 AM.
- **Optional lock:** while it's on, limits can only be made stricter, and once one runs out it can't be
  changed or removed until limits reset.
  Switching the lock off takes a maths puzzle.
- **Works alongside UPI apps:** Stillpoint doesn't use an accessibility service, which is the
  permission that made Paytm refuse to run in earlier testing.

Inspired by [Mindful](https://github.com/akaMrNagar/Mindful). Stillpoint is a separate app with its
own code, and isn't affiliated with that project.

## Project status

Early, and looking for feedback. It has been tested on **one phone: a OnePlus on Android 16, in dark
mode**, installed over USB, with Paytm as the only payment app tried. Other brands, light mode,
tap-to-install, other payment apps and long-term battery use are untested, and reports on any of
them are the most useful thing you can send.

## Install

1. Download `app-release.apk` from [Releases](../../releases) and tap it to install. Android may warn
   you about installing an app from outside the Play Store.
2. Open Stillpoint and go to **Settings**.
3. Allow **Usage access**, then **Display over other apps**.

That's all you need for limits and groups. No computer is required.

If a permission is grayed out, go to **App info > ⋮ > Allow restricted settings** and try again.

### Optional: grayscale

Android doesn't let an app ask for the permission that controls the colour filter, so
this needs a computer with [adb](https://developer.android.com/tools/releases/platform-tools), once per install:

1. Turn on **Developer options > USB debugging** and connect your phone.
2. Run:

   ```bash
   adb shell pm grant com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS
   ```

   On OnePlus, Oppo and Realme this can fail with a `SecurityException`. Turn on **Developer options
   > Disable permission monitoring**, restart the phone and run it again.

3. Turn Developer options off, then check that the steps in the Settings tab still say Done.

### Optional: the Device Owner lock, for adult site blocking

Only a Device Owner can give browsers a list of sites to refuse. Android allows setting one up only
over USB, and only while the phone has no accounts:

1. In **Settings > Accounts**, remove every account for now: Google, WhatsApp, your phone maker's and
   any others. Turn off **App cloner** / **Parallel apps** / **Dual apps** too, since they add a second
   user. Nothing is deleted from the accounts themselves.
2. With USB debugging on, run:

   ```bash
   adb shell dpm set-device-owner com.stillpoint.app/com.stillpoint.app.service.OwnerReceiver
   ```

3. When it prints `Success`, add your accounts back.
4. Switch on **Block adult sites** in Protect. In Chrome, open `chrome://policy` and check that
   `URLBlocklist` is listed.

While adult sites are blocked, Stillpoint:

- gives Chrome, Edge and Brave the policies `URLBlocklist` and `ForceGoogleSafeSearch`
- hides other browsers, such as Firefox, that ignore those policies (their data stays)
- locks the date and time, so the 48-hour wait can't be skipped by moving the clock. Automatic time
  keeps working, but you can't change the time zone by hand while blocking is on

When blocking switches off, after its 48 hours, all of that is taken back at once. As long as Stillpoint is Device
Owner it can't be uninstalled, whether blocking is on or off. To uninstall, switch blocking
off, then tap **Device Owner lock > Stop being Device Owner** in Settings.

## Permissions and privacy

This app asks for trust, so here is exactly what it does with it.

| Permission | Why | Limit on it |
|---|---|---|
| Usage access (`PACKAGE_USAGE_STATS`) | Shows which app is in front, about once a second, so it can count time and apply your rules | Reveals which apps you open and when, but not what's inside them |
| Display over other apps (`SYSTEM_ALERT_WINDOW`) | Lets the stop screen cover an app whose limit has run out | Used only for Stillpoint's own stop screen |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED` | Keep counting running, including after a restart | The restart receiver does nothing except start the counting service |
| Device Owner (optional, set up over USB) | Gives browsers the list of blocked sites and the SafeSearch policy, locks date settings, and prevents uninstalling while it is Device Owner | Only the locks in [`DeviceOwner`](app/src/main/java/com/stillpoint/app/service/DeviceOwner.kt), all taken back when blocking is switched off. Can be given up from inside the app |
| `WRITE_SECURE_SETTINGS` (optional) | Switches Android's colour filter | Powerful in general, but the code writes only the colour filter settings, in [`GrayscaleController`](app/src/main/java/com/stillpoint/app/service/GrayscaleController.kt), and, once after updating from a version before 0.12, puts your own Private DNS setting back, in [`PrivateDnsCleanup`](app/src/main/java/com/stillpoint/app/service/PrivateDnsCleanup.kt) |
| `QUERY_ALL_PACKAGES` | Lists your apps so you can pick them | Stays on the phone |

- **No internet access at all.** Stillpoint can't send anything anywhere. There's no analytics, no
  accounts and no ads.
- **No VPN.** Nothing goes through Stillpoint, so no app sees a VPN.
- **No accessibility service.** It can't read your screen, what you type or your messages.
- **Your data stays on the phone.** Limits and usage are stored only in the app's private storage,
  and are excluded from cloud backup and device transfer.
- **Almost nothing to call into.** Other apps can open the launcher screen and nothing else. The
  restart receiver is exported only because Android requires it, for system broadcasts other apps
  can't send.

To take the grayscale permission back without uninstalling:

```bash
adb shell pm revoke com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS
```

## Good to know

- Time is counted only while the phone is unlocked with the app in front. Background audio isn't
  counted.
- A blocked app or a grayscale change can take about a second to apply after you switch apps.
- This is a tool for self-control, not a parental control. Removing Usage access stops all limits,
  even with the lock on.
- Adult site blocking covers a fixed list of well-known sites in Chrome, Edge and Brave. A site that
  isn't on the list opens, and so does anything inside other apps.
- A blocked site shows the browser's own "blocked by your administrator" page.
- Updating from a version before 0.12 puts your own Private DNS setting back. If blocking was on, it
  does nothing until the Device Owner lock is set up, and Protect says so.
- Streaks need Stillpoint running each day. A day with no record ends one.
- Changing the reset time keeps time already used, and it can't be changed while the lock is on.
- If you already use Android's colour correction, your setting is saved and put back when a grayscale
  app closes.
- If you uninstall while the screen is gray, turn it off in **Settings > Accessibility > Colour
  correction**.
- If limits stop counting after a while, your phone's battery manager may be stopping the app. Set
  Stillpoint's battery use to unrestricted.

## Build

Requires JDK 17 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

## Contributing

Suggestions and pull requests are welcome, including ideas for what to remove. See
[CONTRIBUTING.md](CONTRIBUTING.md). Please report security problems privately, as described in
[SECURITY.md](SECURITY.md).

## License

[GPL-3.0](LICENSE). The Archivo font is under the
[SIL Open Font License](app/src/main/assets/fonts/OFL-Archivo.txt).
