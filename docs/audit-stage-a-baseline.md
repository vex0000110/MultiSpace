# Stage A: codebase analysis and measured baseline

Measured on 2026-12-09 against commit `ef83ea8` (all five CI gates green).

## Package

| Metric | Value |
| --- | --- |
| Release APK (R8, shrunk) | 1,372,913 bytes (1.37 MB) |
| Download size (compressed) | 1,100,874 bytes (1.10 MB) |
| DEX references | 13,785 |
| Methods defined in our code | 8,243 |
| Largest single package | `com.vex.multispace.bridge`, 6,834 methods (49% of our code) |
| Debug APK for comparison | 10,378,277 bytes |
| Previously shipped unshrunk release | 7,142,196 bytes |

Shrinking already took 7.1 MB to 1.37 MB. There is no fat left in resources (26 KiB) or assets
(9 KiB); the remaining size is code, and half of it is the bridge.

## Threading: the finding that matters

- `Dispatchers` appears zero times in `app/src/main`. `withContext` appears zero times.
- There are 15 `suspend fun`s in the data layer and 8 `getSystemService` calls; every one of them
  performs a binder call into `UserManager`, `DevicePolicyManager` or `PackageManager`.
- All 22 `viewModelScope.launch` blocks therefore run on `Dispatchers.Main.immediate`.

So every user-list query, profile check, package query, package install and user switch happens
on the main thread. Nothing has crashed yet because the emulator is fast and the lists are small,
but on a real phone with 60 installed packages, `loadSpaces()` and `PermissionsRepository.load()`
are main-thread binder bursts. This is the first thing Stage C must move and measure.

## Per-screen binder work (static count of call sites)

| Screen | Call sites | What they reach |
| --- | --- | --- |
| Spaces list | 5 | user list, profile list, per-space package counts, pause/resume, delete, switch |
| Space detail | 21 | package list in profile, install, clone, launch, rename, delete, switch, Google setup |
| Setup / diagnostics | 3 | full device inspection (users, profile owner, device owner, feature flags) |
| Permissions | 5 | 18 permission state queries, special-access checks, permission requests |
| Create space | 3 | capability check, create, rollback |

## Startup path

`MainActivity.onCreate` builds `AppContainer` (10 objects, 8 `getSystemService` lookups, all cheap
and cached by the framework), attaches the activity host, installs the crash handler, then
`setContent`. Nothing touches disk or the network before the first frame. `isProfileOwnerCopy` is
`by lazy`, so its binder call lands on first use rather than at startup. Startup is clean; the
cost sits in the first screen load, not in `onCreate`.

## Compose

- 55 composables, 24 `collectAsStateWithLifecycle` reads, 25 `remember`, 0 `derivedStateOf`.
- 4 of the 5 `items(...)` calls in lists are keyed; the fifth is a static list.
- Every screen takes one big state object (for example `SpacesScreen(state, error, ...)` with 11
  parameters), so any state change recomposes the whole screen body. There is no granular state
  and no `derivedStateOf`, so recomposition counts are proportional to the screen, not to the row
  that changed. Measurable in Stage C with a recomposition counter.

## Battery and background

- Manifest components: 5 activities, 1 receiver (the device-admin receiver), 0 services,
  0 providers, 0 jobs, 0 alarms, 0 wake locks, 0 foreground services.
- No `AlarmManager`, `JobScheduler`, `WorkManager` or `WakeLock` anywhere in the source.
- The app does nothing in the background by design, so there is no background battery cost to fix.

## Stage B and C inputs

Stage B (version behaviour 7 to 16) must cover, from this code: READ_SMS and READ_CALL_LOG grants
that Android refuses to non-default handlers from 10 onwards, QUERY_ALL_PACKAGES versus package
visibility on 11+, exact alarms, notification runtime permission on 13+, foreground service types
on 14+, scoped storage for the diagnostic log, and the per-app locale API used by the Arabic CI
job (13+ only).
Stage C must move the binder work off the main thread and prove the numbers: cold start, first
frame of the spaces list, binder time per screen, and recomposition count per screen.
