# Contributing to Stillpoint

Thanks for helping. You don't need to write code to contribute. These are all useful:

- **Test it on your phone** and report what happens, especially on brands other than OnePlus and in
  light mode.
- **Suggest changes,** or tell me what should be removed. Open an issue.
- **Send a pull request.** For anything large, open an issue first so we can agree on the approach.

## Rules that protect users

This app holds powerful permissions, so these aren't up for negotiation in a pull request:

1. **No internet, and no VPN.** Stillpoint never connects to anything, and never changes DNS.
2. **Accessibility only for adult sites.** `SiteBlockService` hears from the listed browsers only, reads
   only their address bar, and stays optional. Nothing else may depend on it: banking and UPI apps treat
   that permission as a fraud risk, and Paytm refused to run alongside it.
3. **`WRITE_SECURE_SETTINGS` is used only for the colour filter,** once to undo the Private DNS change that
   versions before 0.12 made, and to switch Stillpoint's own accessibility access on and off if the
   person asked for that. It never touches another app's access, and never gives the first consent.
4. **Do Not Disturb access only takes the colour away.** `GrayscaleMode` must never silence a
   notification.
5. **No Device Owner.** `OldDeviceOwner` is only there to step down on phones where a version before
   0.13 was set up as one.
6. **Nothing new is exported** without a clear reason explained in the pull request.
7. **No hiding from other apps' security checks.** If a payment app objects to Stillpoint, the fix
   is to need less access, never to disguise it.
8. **New permissions and dependencies need a justification** in the pull request. Fewer is better.

## Building and testing

Requires JDK 17 and the Android SDK (platform 36). You don't need a signing key.

```bash
./gradlew testDebugUnitTest assembleDebug
```

Then install the debug build. It can't be installed over a release build, so uninstall that first.
On phones older than Android 15, testing grayscale also needs the grant from the README.

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Please add unit tests for changes to the rules in `core/`, which has no Android dependencies. For
anything involving the service, also try it on a real device, and say in your pull request which
phone and Android version you used.

## Project layout

| Path | What's there |
|---|---|
| `core/` | Limit rules, reset time logic, saved format. Pure Kotlin, covered by unit tests |
| `data/` | Saved state and the installed app list |
| `service/` | Foreground app detection, grayscale switching and the stop screen |
| `ui/` | Compose screens and the design system |

## Design

Quiet blues, so that app icons are the brightest thing on the page. An icon turns gray only when its
app is out of time, or on the Grayscale page when it opens without colour. `colorScheme.error` only
ever means that time is running out, has run out, or something went wrong. Please keep it that way,
and avoid decorative animation.

## Testing pitfalls

- **Screenshots don't show the grayscale filter.** Check it by eye, or read
  `adb shell settings get secure accessibility_display_daltonizer_enabled`. With Do Not Disturb access
  instead, look at `Global saturation` in `adb shell dumpsys color_display`.
- **Try a payment app** if your change touches permissions, and say which one in your pull request.

By contributing, you agree that your work is released under the [GPL-3.0](LICENSE).
