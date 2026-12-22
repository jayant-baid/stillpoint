# Contributing to Stillpoint

Thanks for helping. You don't need to write code to contribute. These are all useful:

- **Test it on your phone** and report what happens, especially on brands other than OnePlus and in
  light mode.
- **Suggest changes,** or tell me what should be removed. Open an issue.
- **Send a pull request.** For anything large, open an issue first so we can agree on the approach.

## Rules that protect users

This app holds powerful permissions, so these aren't up for negotiation in a pull request:

1. **No internet, and no VPN.** Stillpoint never connects to anything, and never changes DNS.
   Adult sites are blocked by the browser's own policies.
2. **No accessibility service, and no reading screen content.** Banking and UPI apps treat that
   permission as a fraud risk, and Paytm refused to run alongside it.
3. **`WRITE_SECURE_SETTINGS` is used only for the colour filter,** and once to undo the Private DNS
   change that versions before 0.12 made.
4. **Device Owner powers stay narrow.** Only the locks in `DeviceOwner` that protect the adult site
   block, all taken back when it's switched off, and a way to step down from inside the app.
5. **Nothing new is exported** without a clear reason explained in the pull request.
6. **No hiding from other apps' security checks.** If a payment app objects to Stillpoint, the fix
   is to need less access, never to disguise it.
7. **New permissions and dependencies need a justification** in the pull request. Fewer is better.

## Building and testing

Requires JDK 17 and the Android SDK (platform 35). You don't need a signing key.

```bash
./gradlew testDebugUnitTest assembleDebug
```

Then install the debug build. It can't be installed over a release build, so uninstall that first.
Installing also needs the grant from the README if you're testing grayscale.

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
  `adb shell settings get secure accessibility_display_daltonizer_enabled`.
- **Try a payment app** if your change touches permissions, and say which one in your pull request.

By contributing, you agree that your work is released under the [GPL-3.0](LICENSE).
