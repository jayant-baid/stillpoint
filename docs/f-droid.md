# Publishing Stillpoint on F-Droid

Stillpoint has [its own F-Droid repository](https://jayant-baid.github.io/stillpoint/fdroid/repo), which
needs nobody's approval. After each GitHub release, add it there with `add-release.sh` and `publish.sh`,
kept with the repository's private key on the developer's computer. The rest of this page is about the main
F-Droid repository.

F-Droid is free. It asks for six months of development in public first. Stillpoint's code went public on
6 November 2026, so **the earliest date is 6 May 2027**, or sooner if there is proof that people use it,
such as issues, stars or messages from users.

## Before applying

Make a new release, because F-Droid has to be able to build the exact same file. 0.15.1 and earlier can't
be used: they contain a block of data for Google that F-Droid refuses.

1. Raise `versionCode` and `versionName`, and add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, at most 500 characters.
2. Commit, merge to `main`, and wait for the checks. They print the checksum of the unsigned file, which a clean build on Windows matches exactly.
3. Build the release from a **fresh copy**, never from a folder that was built in before. Reused pieces change the result.

   ```bash
   git clone https://github.com/jayant-baid/stillpoint.git release && cd release
   # Copy local.properties here, for the SDK and signing paths.
   ./gradlew assembleRelease --no-build-cache
   ```

4. Tag that commit `v<versionName>` and attach `app-release.apk` to the GitHub release.

## Applying

This needs a free [GitLab](https://gitlab.com) account.

1. Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata) and make a branch called `com.stillpoint.app`.
2. Copy [`f-droid/com.stillpoint.app.yml`](f-droid/com.stillpoint.app.yml) to `metadata/com.stillpoint.app.yml`. Fill in the version name and code, both times, and the full commit hash.
3. Commit it as `New App: com.stillpoint.app` and open a merge request titled `New app: Stillpoint`.
4. Fill in their form, using the answers below, and fix anything their automatic checks report.

If GitLab asks for a phone number or a card to run the checks, don't give one. F-Droid says to leave a note
in the merge request instead.

## Answers for their form

**What it does.** Daily limits for apps and groups, focus sessions, a pause before opening chosen apps,
per-app grayscale, and closing adult sites in four browsers. It has no internet permission.

**Why, and what's different.** I wanted my own rules to be harder to undo on impulse, using puzzles, waits
and a lock, without an app that could see or send what I do. Grayscale applies to chosen apps rather than the whole
phone, and needs no computer on Android 15 and newer.

**Worth telling the reviewer**

- Accessibility access is optional. It hears from four browsers only and reads their address bar.
- `WRITE_SECURE_SETTINGS` can only be given over adb. It is used for grayscale on older phones and to keep accessibility access off outside browsers.
- Three of those four browsers, Chrome, Edge and JioSphere, aren't free software. Stillpoint works without any of them.
- Much of the code was written with an AI assistant, as the commit messages say.
- It has been tested on one phone.
