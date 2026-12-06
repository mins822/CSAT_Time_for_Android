# App versioning and build management

## Version format

The Android app version name is `major.minor.patch.timestamp`.

- `major`: full redesign identifier. Change only on explicit user instruction; increment by at most one and reset minor/patch to zero.
- `minor`: significant feature revision. Change only on explicit user instruction; increment by at most one.
- `patch`: cumulative count of AI-authored or AI-modified executable code statements within the current major version. It is not reset when minor changes.
- `timestamp`: generated in `Asia/Seoul` using `yyyyMMddHHmmss` when Android Gradle Plugin resolves the variant output version metadata.

The current version state is stored in `gradle/app-version.properties`. Current major/minor are `1.0`. The patch count is `7116`; this includes 41 logical executable statements added or modified while implementing this version-management mechanism. Comments, blank lines, and documentation are not counted. Future AI code changes must update `patch` by the number of logical executable statements added or modified.

## versionCode

`versionCode` is stored in `gradle/app-version.properties` and is used for every APK/AAB output in a build invocation. After a successful `assemble*` or `bundle*` task, the Gradle finalizer increments the stored value by exactly one. Therefore, the artifact produced by the current build uses the current stored value; the next build uses the incremented value. Failed artifact builds do not advance the value.

Builds should be run sequentially from the same working tree so that the persisted counter is carried into the next build. The state file is intentionally updated locally after the build and should be committed with the corresponding release state.

## Timestamp timing constraint

An APK/AAB's manifest version name is embedded before packaging/signing completes. It is not technically possible to insert the exact end-of-build timestamp into an already signed artifact without rebuilding and signing it again (which would itself finish later). The embedded `timestamp` is therefore generated as late as the Android Gradle Plugin resolves output metadata. The exact Gradle build-completion timestamp is separately recorded at `app/build/outputs/versioning/last-build-completed.txt` after a successful artifact build.

The timestamp is not shown in ordinary app UI. Android's system App info page can display the version name. No additional in-app version screen is added by this mechanism.

## Build scope

The post-build counter applies to Gradle `assemble` and `bundle` tasks, including variant tasks such as `assembleDebug`, `assembleRelease`, and `bundleRelease`. Unit tests, IDE sync, lint, and other non-artifact tasks do not increment `versionCode`.
