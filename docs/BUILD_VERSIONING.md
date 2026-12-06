# App version and build management

App version metadata is maintained manually as literal constants in `app/build.gradle.kts`, inside `android.defaultConfig`.

```kotlin
versionCode = 2165007
versionName = "1.0.7116.20261207000331"
```

Rules:
- Edit these two constants directly when preparing a build. No Gradle task, timestamp provider, generated properties file, or post-build counter modifies them.
- `versionCode` is increased by exactly 1 for each new build. The person preparing that build updates the integer literal before building.
- `versionName` follows `x.y.z.p`, where `p` is entered manually as the build timestamp in KST (`YYYYMMDDHHmmss`).
- `x` and `y` change only on the user's explicit instruction. `z` is maintained manually according to the project's code-change counting rule.
- Update the constants only when preparing a build; ordinary source edits do not automatically alter version metadata.
- The timestamp is not exposed in ordinary in-app UI.
