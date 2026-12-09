# Stage B: Android version-behaviour audit (7 to 16, API 24 to 36)

Against commit `b941c35`. Read as behaviour, not API levels.

## What the code already handles correctly

- User switching is guarded: `DevicePolicyManager.switchUser` only on API 28+ (`AndroidSpaceGateway`).
- Cloning is guarded: `enableSystemApp` first, then `installExistingPackage` only on API 28+; on
  7-8 the caller is told to use the store instead of failing silently (`BridgeActivity`).
- `UserManager.UserOperationException` is cast behind an API 28 check.
- The per-app locale and permission-introspection calls are behind TIRAMISU and R checks.
- No `PendingIntent`, no runtime `registerReceiver`, no services, no alarms. So the Android 12
  mutability rule, the Android 14 receiver-flag rule and the Android 14 foreground-service-type
  rule have nothing to break here.
- Scoped storage is not an issue: the diagnostic log writes to `filesDir`, and nothing writes to
  shared storage.

## Real gaps found

### 1. Back does not go back (all versions, and worse from 13)

There is no `BackHandler` and no `OnBackInvokedCallback` anywhere. Navigation is a `route` state
variable inside `MainActivity`, so system back on the detail, setup, permissions, limits and log
screens finishes the activity and drops the user out of the app instead of returning one screen.
From Android 13 the predictive-back animation makes this look like a deliberate exit. Fix in
Stage D: a `BackHandler` that maps route to parent route, and `onBackInvoked` registered so the
gesture is animated rather than an app kill.

### 2. SMS and call-log permissions can never be granted from Android 10

`READ_SMS`, `READ_CALL_LOG` and `WRITE_CALL_LOG` are declared and the console offers an Allow
button. From API 29 these are restricted to the default SMS or dialer handler, or a privileged
app. Tapping Allow on any phone from Android 10 does nothing: no dialog, state stays not granted,
and the user concludes the app is broken. The console must say this per version instead of
offering a tap that cannot work.

### 3. Two declared permissions with no feature behind them

`POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE` are declared, but the app never posts a
notification (no `NotificationManager`, no channel) and never writes to shared storage
(`isExternalStorageManager` is only read to display state). Both are dead weight: they scare the
user at install time and cost Play review friction. Either wire them to a real feature or drop
them from the manifest.

### 4. Android 15 edge-to-edge enforcement is untested

`targetSdk` is 35, so from Android 15 the window is edge-to-edge whether the app asks or not.
There is no `enableEdgeToEdge()` call and no window-inset configuration; `Scaffold` handles content
insets, but the status-bar scrim and the navigation-bar overlap of the bottom action have never
been seen on API 35. The emulator jobs run API 34, so this is invisible to the gates.

### 5. Package visibility is only partly covered

`<queries>` declares the store, Google services and the launcher intent, which is what the app
uses. Any future listing of non-launcher packages would silently return a short list on 11+
instead of failing loudly.

## Proposed Stage D fixes

1. `BackHandler` per route plus predictive-back registration.
2. Per-version, per-permission truth in the console: restricted permissions state "Android does
   not give this to an ordinary app from version X" and the Allow button becomes an explanation.
3. Remove or justify `POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE`.
4. `enableEdgeToEdge()` plus a real API 35 emulator job so Android 15 behaviour is seen, not
   assumed.
5. A short note in the setup screen for packages the app cannot see on 11+.

## Decision on the two permissions with no feature behind them

`POST_NOTIFICATIONS` and `MANAGE_EXTERNAL_STORAGE` stay declared. The user asked for the console to
list every permission the app declares and every one it cannot hold, however sensitive, because he
grants or denies each one himself on his own phone, and he asked not to be brought these choices
again. The row stays honest through `usedByFeature = null`, which the screen shows as "no feature
uses this today".

They are declared for completeness and for features that do not exist yet, not because anything
uses them now: the app posts no notification and writes nothing outside its own folder. Play review
cost does not apply here, since a device-owner app cannot be published publicly on Play.
