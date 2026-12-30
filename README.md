# Stillpoint

Daily app limits, shared limits across groups of apps, and grayscale that switches on only for the
apps you choose. For Android, open source, with no accounts, ads or
tracking.

**[Website and install guide](https://jayant-baid.github.io/stillpoint/)**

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
  work or before bed. Ending early takes a puzzle, or isn't possible at all with "No way out". Each
  schedule can block its own apps.
- **Ask before opening:** chosen apps make you wait 10 seconds, or up to a minute the more often you open
  them, show how often you've opened them and said no today, then ask how long you want. When that time
  is up they ask again.
- **Daily goal and streak:** set the most time you want in apps each day, and see how many days in a
  row you've met it, with the last 7 days listed.
- **Each app's week:** its last 7 days and average when you set a limit, with a suggestion about a
  quarter lower.
- **Adult site blocking:** adult sites and searches close as soon as they open in Chrome, Edge, Brave or
  JioSphere. Stillpoint reads the address bar and checks it against a list on the phone. No VPN, no DNS
  changes and no computer. Switching it off takes 48 hours, and one tap keeps it on if you change your mind.
- **Hard to switch off on impulse:** turning all grayscale off takes a maths puzzle. Switching one app
  off asks whether to pause it for a few minutes, after which it comes back by itself, or, after a puzzle, for good.
  Two short pauses of each app a day are free. More, or longer than 30 minutes, take a puzzle.
- **Backup and restore:** save your rules and history to a file, and bring them back after reinstalling.
  Restoring only works while nothing is set up, so an old backup can't loosen your rules.
- **A warning before time runs out:** a short, silent note at the top of the screen 5 minutes before a
  limit ends, once a day for each. Limits of 10 minutes or less warn 1 minute before. Optional.
- **Your own reset time:** limits reset at midnight by default, or any minute you choose. With a
  6:00 AM reset, an app you used up at 11 PM stays blocked until 6:00 AM.
- **Optional lock:** while it's on, limits can only be made stricter, and once one runs out it can't be
  changed or removed until limits reset.
  Switching the lock off takes a maths puzzle.
- **Works alongside UPI apps:** everything except adult site blocking runs without accessibility access,
  the permission that made Paytm refuse to run in earlier testing.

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

### Or with the F-Droid app, for automatic updates

In [F-Droid](https://f-droid.org), open **Settings > Repositories**, tap **+** and add:

```
https://jayant-baid.github.io/stillpoint/fdroid/repo?fingerprint=AA40E5AFD5EE03D9C37201844521C5EA39D7D109E2719603532AE9F3A47CDC60
```

Then search for Stillpoint. This is the developer's own repository, not F-Droid's main one, and F-Droid
hasn't reviewed it. The app is the same file as in Releases, so you can switch between them.

### Optional: grayscale

**Android 15 or newer:** open **Protect > Grayscale**, tap **Allow grayscale** and switch it on. Android
calls it Do Not Disturb access, but notifications and calls aren't affected. No computer is needed. The
colour fades out over about three seconds.

**Older phones:** Android doesn't let an app ask for the permission that controls the colour filter, so
this needs a computer with [adb](https://developer.android.com/tools/releases/platform-tools), once per install:

1. Turn on **Developer options > USB debugging** and connect your phone.
2. Run:

   ```bash
   adb shell pm grant com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS
   ```

   On OnePlus, Oppo and Realme this can fail with a `SecurityException`. Turn on **Developer options
   > Disable permission monitoring**, restart the phone and run it again.

3. Turn Developer options off, then check that the steps in the Settings tab still say Done.

## Permissions and privacy

This app asks for trust, so here is exactly what it does with it.

| Permission | Why | Limit on it |
|---|---|---|
| Usage access (`PACKAGE_USAGE_STATS`) | Shows which app is in front, about once a second, so it can count time and apply your rules | Reveals which apps you open and when, but not what's inside them |
| Display over other apps (`SYSTEM_ALERT_WINDOW`) | Lets the stop screen cover an app whose limit has run out, and shows a note shortly before | Used only for Stillpoint's own stop screen and that note |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED` | Keep counting running, including after a restart | The restart receiver does nothing except start the counting service |
| Accessibility (optional) | Closes adult sites | Limited to four browsers in [`site_block_service.xml`](app/src/main/res/xml/site_block_service.xml), and to their address bar in [`SiteBlockService`](app/src/main/java/com/stillpoint/app/service/SiteBlockService.kt) |
| Do Not Disturb access, `ACCESS_NOTIFICATION_POLICY` (optional, Android 15 and newer) | Turns the screen gray | Used only for one mode that takes the colour away and lets every notification through, in [`GrayscaleMode`](app/src/main/java/com/stillpoint/app/service/GrayscaleMode.kt) |
| `WRITE_SECURE_SETTINGS` (optional, for older phones) | Switches Android's colour filter | Powerful in general, but the code writes only the colour filter settings, in [`ColourFilter`](app/src/main/java/com/stillpoint/app/service/ColourFilter.kt), keeps Stillpoint's own accessibility access on only while a browser is open, once you've turned on Block adult sites, in [`SiteBlockService`](app/src/main/java/com/stillpoint/app/service/SiteBlockService.kt), and, once after updating from a version before 0.12, puts your own Private DNS setting back, in [`PrivateDnsCleanup`](app/src/main/java/com/stillpoint/app/service/PrivateDnsCleanup.kt) |
| Seeing other apps, `<queries>` | Lists the apps you can open so you can pick them, and finds browsers | Only apps you can open, home screens, browsers, the phone app and Android Auto. The rest are hidden from Stillpoint, and Today counts their time together as "Other apps" |

The [privacy policy](docs/privacy-policy.md) says the same in plain words.

- **No internet access at all.** Stillpoint can't send anything anywhere. There's no analytics, no
  accounts and no ads.
- **No VPN.** Nothing goes through Stillpoint, so no app sees a VPN.
- **Accessibility only for adult sites, and only if you turn it on.** Android tells the service about those
  four browsers and no other app. It reads the address bar, not the page or what you type. To find a
  browser in a floating window or split screen it goes through the open windows, and of any other app's
  window it reads only which app it is.
- **Your data stays on the phone.** Limits and usage are stored only in the app's private storage,
  and are excluded from cloud backup and device transfer. A backup file is made only if you ask for one.
- **Almost nothing to call into.** Other apps can open the launcher screen and nothing else. The
  restart receiver is exported only because Android requires it, for system broadcasts other apps
  can't send.

To take the computer-given grayscale permission back without uninstalling:

```bash
adb shell pm revoke com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS
```

## Good to know

- Time is counted only while the phone is unlocked with the app on screen. Background audio isn't
  counted.
- Floating windows and split screens follow the same rules as full screen. Android can only turn the whole
  screen gray, so everything is gray while a grayscale app is in a floating window. Stillpoint can't close
  a floating window itself, so after you leave the stop page you have a few seconds to do it. From Android
  10 the small picture-in-picture player some video apps have is covered too.
- Changing the phone's clock doesn't end a wait, a focus session or the day: Stillpoint goes by the time
  Android gets from the network. After a restart without a connection, time carries on from where it was, so
  limits can reset late until the phone is online. Before Android 13 Stillpoint can't ask for that time, so
  a clock changed by hand is only noticed until the phone restarts.
- Raising or removing a limit takes a puzzle once only a fifth of it, or 5 minutes, is left, even without
  the lock. So does changing the reset time then.
- A blocked app or a grayscale change can take about a second to apply after you switch apps.
- This is a tool for self-control, not a parental control. Removing Usage access stops all limits,
  even with the lock on.
- Adult site blocking covers a list of well-known sites, names that give a site away, and searches. A site
  it doesn't recognise opens, and so does anything inside other apps. Browsers it can't read stay closed
  while it's on. If accessibility access is turned off, every browser stays closed until it's back on.
- Some banking apps, such as iMobile, don't open while any app has accessibility access. **Protect >
  Banking app won't open?** turns it off while you bank. If you gave Stillpoint the `WRITE_SECURE_SETTINGS`
  permission from a computer, this happens by itself: access is on only while a browser is open.
- Before 0.13 this needed Device Owner. Updating puts back everything that changed, including your own
  Private DNS setting, and Stillpoint stops being Device Owner.
- Streaks need Stillpoint running each day. A day with no record ends one.
- Changing the reset time keeps time already used, and it can't be changed while the lock is on.
- If you already use Android's colour correction, your setting is saved and put back when a grayscale
  app closes.
- On phones older than Android 15, if you uninstall while the screen is gray, turn it off in **Settings > Accessibility > Colour
  correction**.
- If limits stop counting after a while, your phone's battery manager may be stopping the app. Set
  Stillpoint's battery use to unrestricted.

## Build

Requires JDK 17 and the Android SDK (platform 36).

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
