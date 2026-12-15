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

Ready: store texts and icon in `fastlane/`, a [draft build recipe](fdroid/com.gztproject.atmotube.yml),
only open-source dependencies, no internet permission, no Google services, an unsigned release
build without keys.

Missing:

1. **A license.** F-Droid only accepts apps where all the code has a free license. This repository
   has none, and it is forked from `atmotube/atmotube-pro2-android`, which has none either. Most of
   `core/DataParser.kt` and parts of `ble/AtmotubeBleManager.kt` are still Atmotube's code, so only
   they can license those parts. Either:
   * ask Atmotube to add one (their older `atmotube-android-ble` sample is Apache-2.0), or
   * replace those parts with new code written from their public API documentation.

   Then add a `LICENSE` file and fill in `License:` in the draft recipe.
2. **Screenshots** from a phone, as PNG files in
   `fastlane/metadata/android/en-US/images/phoneScreenshots/` (optional, but the listing is bare
   without them).
3. A published tag, and issues turned on in the repository settings (forks have them off).
4. A merge request to [fdroiddata](https://gitlab.com/fdroid/fdroiddata) with the recipe.

F-Droid signs with its own key, so people cannot switch between the F-Droid and GitHub versions
without reinstalling.

The name contains the Atmotube trademark. The texts say the app is unofficial, but it is worth
mentioning when asking Atmotube about the license.
