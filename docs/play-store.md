# Publishing Stillpoint on Google Play

Draft answers for the Play Console. Check each against what the form asks on the day, since Google
changes its forms.

## The file to upload

`./gradlew bundleRelease` makes `app/build/outputs/bundle/release/app-release.aab`.

When Play App Signing asks about the app signing key, choose to **use your own key** and give it the one
that signs the GitHub releases. Otherwise people who installed from GitHub would have to uninstall
before they could update from Play.

## Store listing

- **Name:** Stillpoint: App Limits & Focus
- **Short description:** App limits, focus sessions and grayscale. No ads, no accounts, no internet.
- **Category:** Productivity
- **Full description:**

> Stillpoint helps you spend less time on your phone, without watching you.
>
> - Daily limits for apps, or one shared limit for a group
> - Focus sessions, by hand or on a schedule
> - Ask before opening: a 10 second wait before the apps you open out of habit
> - Grayscale for only the apps you choose
> - Block adult sites in Chrome, Edge, Brave and JioSphere
> - A daily goal with a streak
> - A lock, puzzles and waits that make your own rules harder to undo on impulse
>
> Stillpoint has no internet permission, so nothing you do ever leaves your phone. It is free and open
> source, with no ads and no accounts.
>
> Blocking adult sites is optional and uses Android's AccessibilityService API, only to read the web
> address in those four browsers. Addresses are never saved or sent.

The pictures are in [`images/`](../fastlane/metadata/android/en-US/images/). The screens are Stillpoint's own, with made-up apps and times,
because Google doesn't allow other companies' logos. Upload them in this order, each with its alt text:

| File | Alt text |
|---|---|
| `icon.png` | |
| `featureGraphic.png` | Stillpoint. Your phone, on your terms. Rings filling around a still white point. |
| `phoneScreenshots/1.png` | Today page with time used, a daily goal with a streak, and limits for apps and a group |
| `phoneScreenshots/2.png` | Stop page saying Videos has used its 45 minutes and opens again at midnight |
| `phoneScreenshots/3.png` | Page asking whether to open Social, with a choice of how long to open it for |
| `phoneScreenshots/4.png` | Focus page with a work session running, apps to block, and two schedules |
| `phoneScreenshots/5.png` | Grayscale page with three apps set to open without colour |
| `phoneScreenshots/6.png` | Limits page with two apps that have daily limits and time used by the rest |
| `phoneScreenshots/7.png` | Protect page with adult site blocking, grayscale and the limit lock |

## App content

- **Privacy policy:** `https://github.com/jayant-baid/stillpoint/blob/main/docs/privacy-policy.md`
- **Ads:** No
- **App access:** Everything is available without signing in
- **Target age:** 18 and over
- **Data safety:** No data collected, no data shared. Data handled only on the phone doesn't count as collected.

## Accessibility declaration

- **Accessibility tool for people with disabilities?** No
- **Why it's used:** App functionality
- **Collects or shares personal or sensitive data through it?** No
- **Description:**

> Stillpoint is a self-control app. If the user turns on "Block adult sites", an AccessibilityService reads
> the address bar of four browsers (Chrome, Edge, Brave, JioSphere) and compares it with a list stored on
> the device. If it matches, the app presses Back and shows a stop page. This is a fixed rule set by the
> user. The service receives events from those four packages only. It lists the open windows to find a
> browser in a floating window or split screen, and reads only the package name of any other. Addresses are not stored or
> transmitted, and the app has no INTERNET permission. A separate consent screen appears before the
> user is sent to Android's settings.

**Video, about a minute, on YouTube as unlisted:**

1. Open Stillpoint and go to **Protect**.
2. Tap **Block adult sites**, then **Block adult sites** again. Hold still on "Let Stillpoint read web addresses?" long enough to read it.
3. Tap **Not now**, and show that the switch stayed off.
4. Do step 2 again, tap **Agree**, and turn Stillpoint on in Android's settings.
5. In a browser, open `stillpoint-test.xxx`, a made-up address, and show the stop page.

## Foreground service declaration

- **Type:** Special use
- **What it does:** Counts time in the app that is open, and shows the stop page when a limit chosen by the user runs out.
- **If it's delayed or stopped:** Limits and focus sessions stop working, because time isn't counted while it isn't running.
- **Video:** Set a limit, use the app until it runs out, and show the stop page and the notification.

## Before going public

A personal developer account created after 13 November 2023 needs a closed test with at least 12 people
who stay opted in for 14 days in a row.
