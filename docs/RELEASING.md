# Releasing

## One-time setup

Run this yourself and choose a password:

```bash
scripts/setup-release-key.sh
```

It creates `~/.android/atmotube-air-release.jks` and, if you agree, stores the key and its
password as GitHub Actions secrets (`ATMOTUBE_KEYSTORE_BASE64`, `ATMOTUBE_KEYSTORE_PASSWORD`).

**Back up the key file and the password.** Android only accepts updates signed with the same key,
so losing it means everyone has to uninstall and start over.

## Each release

1. In `app/build.gradle.kts` raise `versionCode` by one and set `versionName`
   (`2.0.0-beta.2`, later `2.0.0`).
2. Write `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, at most 500 characters.
   It becomes the GitHub release notes and the F-Droid changelog.
3. Commit, then tag and push:

   ```bash
   git tag v2.0.0-beta.1
   git push origin v2.0.0-beta.1
   ```

The [release workflow](../.github/workflows/release.yml) checks that tag, version and changelog
match, runs the tests, builds and signs the APK, and publishes it. A version with a `-` in it
becomes a pre-release. Obtainium picks it up at its next check.

## F-Droid

Ready: a free license (GPL-3.0-or-later, in `LICENSE`), store texts and icon in `fastlane/`, a
[draft build recipe](fdroid/com.gztproject.airlibre.yml), only open-source dependencies, no
Google services, an unsigned release build without keys.

Missing:

1. **A track record.** F-Droid asks for six months of public development, or proof that the app
   has users. Work on this app started in November 2026.
2. **A stable release.** Only betas are tagged so far, and the recipe would offer a beta to
   everyone.
3. **Screenshots** from a phone, as PNG files in
   `fastlane/metadata/android/en-US/images/phoneScreenshots/` (optional, but the listing is bare
   without them).
4. Issues turned on in the repository settings (forks have them off).
5. A merge request to [fdroiddata](https://gitlab.com/fdroid/fdroiddata) with the recipe, its
   version filled in. Say in it what the app uses the internet for, both only when asked: looking
   for and downloading a firmware update from Atmotube's server, and reaching an MQTT broker the
   user sets up. F-Droid may put a warning label on the firmware download.

F-Droid signs with its own key, so people cannot switch between the F-Droid and GitHub versions
without reinstalling.

[IzzyOnDroid](https://apt.izzysoft.de/fdroid/) asks for the license but not for the track record,
and takes the signed APKs from the GitHub releases, so it can come first.
