# MultiSpace

Separate spaces on one Android phone: a managed profile, plus extra spaces as secondary users
when the phone allows them. Built for Android 7.0 (API 24) and up.

## Build

```bash
# Android SDK 36 + JDK 17 or newer
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug        # debug APK
./gradlew :app:testDebugUnitTest    # unit tests
./gradlew :app:lintDebug            # Android Lint, fails on any error
./gradlew :app:assembleRelease      # release APK (unsigned: add your own signing config)
```

Toolchain: Gradle 9.3.1, AGP 9.1.1, Kotlin 2.4.21, Compose Material3, version catalog in
`gradle/libs.versions.toml`.

## What it does

- **Spaces screen**: lists the spaces this phone has, with pause/resume, open, rename and delete.
- **Create space**: reads what the phone can actually do and offers only that. A managed profile
  through the system provisioning flow, or an extra Android user when the app is device owner.
- **Space detail**: the apps inside the managed profile, opening them there, adding one from this
  phone through the Play Store inside the profile, pause/resume, rename, delete, switch.

## How the two copies talk

The copy inside the managed profile is the profile owner; the copy on the personal side is not.
Only the profile-owner copy may call DevicePolicyManager, so the personal side sends commands over
a `Messenger` to `BridgeActivity`:

- `BridgeActivity` is declared `enabled="false"` and only the profile-owner copy enables it.
- It is protected by a signature-level permission, and from Android 14 it also checks that the
  launch came from this package.
- Every command carries a nonce; every reply carries `REPLY_AGENT_VERIFIED`, which a copy that is
  not the profile owner cannot set. The controller treats a reply without it as no reply at all.
- Package names are validated and profile names are normalised before anything is sent.

## Version behaviour

| Android | Managed profile | Extra spaces | Quiet mode |
| --- | --- | --- | --- |
| 7.0 - 7.1 (24-25) | yes | no (management APIs are 28+) | no, pause from the launcher |
| 8.0 - 8.1 (26-27) | yes | no | yes |
| 9 (28) and up | yes | yes, with device owner | yes |
| 10 (29) and up | yes, with the provisioning-mode step | yes | yes |

## What it cannot do

- Give every copy of an app its own device identity. That needs root.
- Run more than one extra space at the same time: they are Android users, and Android runs one
  user at a time. The managed profile can run alongside the personal side.
- Install apps silently. Adding an app opens the Play Store inside the space and waits for the
  install to finish, then says whether it did.
- Take over a profile someone else manages. If the profile-owner copy does not answer, the app
  reports a foreign profile instead of guessing.

## Tests

`app/src/test` covers the creation state machine, name rules, the space repositories, the bridge
contract and the detail view model (46 tests, no Android device needed).

## Checks

`.github/workflows/android.yml` runs on every push and pull request:

```bash
./gradlew :app:assembleDebug      # must compile
./gradlew :app:testDebugUnitTest  # all unit tests must pass
./gradlew :app:lintDebug          # lint, with abortOnError and warningsAsErrors on
```

Each step fails the job, and the job is the only required status check on `main`. Lint is
configured in `app/build.gradle.kts` with `abortOnError = true` and `warningsAsErrors = true`,
so a warning fails the branch the same way an error does.

Release builds are not part of CI: signing reads `keystore.properties` and the keystore, which
are never committed.
