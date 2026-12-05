# Signed Android releases

Publish releases with `vMAJOR.MINOR.PATCH` tags. The release workflow derives
the APK version name and Android version code from the tag; prerelease tags may
append a hyphenated suffix. Stable release assets must be named
`Esper-<tag>.apk` so the in-app updater can locate the APK and verify its
GitHub-provided SHA-256 digest.

Keep the release keystore consistent across releases. Esper verifies the
release certificate before offering an APK to Android's package installer, so
rotating the signing key requires an explicit updater trust migration.
