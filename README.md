# Stillpoint

Daily app limits, shared limits across groups of apps, and grayscale that switches on only for the
apps you choose. For Android, open source, with no accounts, ads or
tracking.

<p>
  <img src="docs/today.png" width="200" alt="Today tab with time used, daily limits and other apps used">
  <img src="docs/limits.png" width="200" alt="Limits tab with groups of apps that share a daily limit">
  <img src="docs/protect.png" width="200" alt="Protect tab with adult site blocking, the strict filter, browser lock, grayscale and the limit lock">
  <img src="docs/stop-screen.png" width="200" alt="Stop screen shown when an app's limit runs out">
</p>

## What it does

- **App limits:** give an app a daily limit. When the time runs out, a full-screen stop page covers
  it until limits reset.
- **Groups:** apps in a group share one limit. Time in any of them counts against the same total,
  and when it runs out they all stop.
- **Per-app grayscale:** pick apps from a list. The screen turns gray while one of them is open and
  goes back to normal colours about a second after you switch away.
- **Adult site blocking, no VPN:** Android's own Private DNS is pointed at Cloudflare's family filter,
  so adult sites don't open in any app. No app sees a VPN. Switching it off takes 48 hours: you ask,
  it stays on until then, and one tap keeps it on if you change your mind.
- **Strict filter:** switches to CleanBrowsing's family filter, which also refuses the secure DNS
  services browsers use to get around Private DNS. It puts YouTube in Restricted Mode and blocks
  Reddit and VPN sites too. Going back to the standard filter while blocking takes a puzzle.
- **Browser lock:** while adult sites are blocked, browser settings screens don't open, so a
  browser's own secure DNS can't be switched back on. Browsers keep working. A browser whose settings
  can't be kept apart, such as Firefox, doesn't open. "Fix secure DNS" opens settings for 2 minutes
  after a puzzle, and switching the lock off takes a puzzle too.
- **Optional Device Owner lock:** set up once over USB, it locks Private DNS and VPN settings, stops
  Chrome, Edge and Brave using a DNS service of their own, and keeps Stillpoint from being
  uninstalled.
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

### Optional: grayscale and adult site blocking

Android doesn't let an app ask for the permission that controls the colour filter and Private DNS, so
this needs a computer with [adb](https://developer.android.com/tools/releases/platform-tools), once per install:

1. Turn on **Developer options > USB debugging** and connect your phone.
2. Run:

   ```bash
   adb shell pm grant com.stillpoint.app android.permission.WRITE_SECURE_SETTINGS
   ```

   On OnePlus, Oppo and Realme this can fail with a `SecurityException`. Turn on **Developer options
   > Disable permission monitoring**, restart the phone and run it again.

3. Turn Developer options off, then check that the steps in the Settings tab still say Done.

### Optional: the Device Owner lock

Without it, adult site blocking works, but you could change Private DNS in Android's settings, and a
browser set to its own secure DNS gets around the standard filter (the Strict filter and Browser lock
cover that without it). The lock closes both. Android only allows it
over USB, and only while the phone has no accounts:

1. In **Settings > Accounts**, remove every account for now: Google, WhatsApp, your phone maker's and
   any others. Turn off **App cloner** / **Parallel apps** / **Dual apps** too, since they add a second
   user. Nothing is deleted from the accounts themselves.
2. With USB debugging on, run:

   ```bash
   adb shell dpm set-device-owner com.stillpoint.app/com.stillpoint.app.service.OwnerReceiver
   ```

3. When it prints `Success`, add your accounts back.
4. In Chrome, open `chrome://policy` and check that `DnsOverHttpsMode` shows `off`.

While adult sites are blocked, Stillpoint now:

- sets Private DNS to the family filter and stops it being changed in Android's settings
- stops other VPN apps being set up, so none can route around the filter
- gives Chrome, Edge and Brave the policies `DnsOverHttpsMode = off` and `ForceGoogleSafeSearch`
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
| Device Owner (optional, set up over USB) | Locks Private DNS and VPN settings, gives browsers the DNS and SafeSearch policies, and prevents uninstalling while it is Device Owner | Only the locks in [`DeviceOwner`](app/src/main/java/com/stillpoint/app/service/DeviceOwner.kt), all taken back when blocking is switched off. Can be given up from inside the app |
| `WRITE_SECURE_SETTINGS` (optional) | Switches Android's colour filter and, if you block adult sites, Private DNS | Powerful in general, but the code writes only the colour filter settings, in [`GrayscaleController`](app/src/main/java/com/stillpoint/app/service/GrayscaleController.kt), and the Private DNS settings, in [`AdultFilterController`](app/src/main/java/com/stillpoint/app/service/AdultFilterController.kt) |
| `QUERY_ALL_PACKAGES` | Lists your apps so you can pick them | Stays on the phone |

- **No internet access at all.** Stillpoint can't send anything anywhere. With adult site blocking on,
  your phone itself sends the names of sites it looks up to Cloudflare, or CleanBrowsing with the
  Strict filter, through Private DNS. There's
  no analytics, no accounts and no ads.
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
- Adult site blocking needs Android 9 or newer. The Device Owner lock on Private DNS needs Android 10.
- A Wi-Fi or mobile network that blocks Private DNS (port 853) has no internet while blocking is on.
  Android says "Private DNS server cannot be accessed". Switch networks; it fails closed on purpose.
- A blocked site shows the browser's own "site can't be reached" page, not a Stillpoint stop screen.
- Switch adult site blocking off before uninstalling, so your Private DNS setting is put back.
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
