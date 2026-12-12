# From audited to production: Android 7 to 16, and what to build next

Written against `main` at `6d72747`. This is a behaviour document: every item below is either
something the phone does differently than the app assumes, or something a mature app in this
category ships that this one does not.

## How this was researched

- Version behaviour: the enterprise pages for each release
  (`developer.android.com/work/versions/android-8.0` through `android-16`), the per-release
  behaviour-change pages, and the API diffs that date each method (`sdk/api_diff/28` for
  `UserManager.requestQuietModeEnabled`).
- The space APIs: `DevicePolicyManager.createAndManageUser`, `installExistingPackage`,
  `getSecondaryUsers`, `setProfileName`, and `CrossProfileApps`, as documented on the Android 9
  enterprise page and in the AOSP javadoc.
- The category: Shelter (`f-droid.org/packages/net.typeblog.shelter`), Island
  (`island.oasisfeng.com`, its Play listing and its shortcut docs), Samsung Secure Folder
  (Samsung support pages).
- This app: read as code, file by file.

What is **not** in here: anything that needs a real phone to settle. Those items are marked
*verify on hardware*, and they are the reason stage 3 exists.

## 1. What Android actually gives a space-making app, release by release

| Release | What changed that touches spaces | What the app does today |
| --- | --- | --- |
| 7.0-7.1 (24-25) | Managed profile provisioning exists; there is no way to list, switch or remove secondary users, and quiet mode does not exist (`UserManager.requestQuietModeEnabled` arrives in API 28). | Correct: extra spaces are refused below 28, quiet mode is refused below 28. |
| 8.0-8.1 (26-27) | Background execution limits; implicit-broadcast limits for manifest receivers. | Nothing to break yet: the app has no services and no receivers except the admin and the bridge. |
| 9 (28) | Quiet mode plus `ACTION_MANAGED_PROFILE_AVAILABLE` / `_UNAVAILABLE`; `createAndManageUser`, `getSecondaryUsers`, `installExistingPackage` (with the affiliation condition), package caching via `setKeepUninstalledPackages`, `CrossProfileApps`, `UserOperationException`, `stopUser` / `startUserInBackground` / `logoutUser`, lock task for secondary users. | Uses create/remove/switch/getSecondaryUsers and maps `UserOperationException`. Does not use the availability broadcasts, the affiliation check, package caching, `CrossProfileApps`, or background start. |
| 10 (29) | SMS and call-log permissions restricted to the default handler; silent profile wipe; background activity launches restricted; work-profile provisioning gained the mode step. | Handles the restricted permissions per version. Background launch restriction matters only if the app ever starts a space's activity from the background; it does not today. |
| 11 (30) | Package visibility: `queryIntentActivities` and `getPackageInfo` return a filtered list. | `<queries>` covers the store, Google services and launcher apps, which is all it reads. |
| 12 (31) | Foreground services cannot be started from the background; `PendingIntent` mutability; every component with an intent filter must declare `android:exported`; stricter cross-profile privacy. | No services, no `PendingIntent`s, all components declare `exported`. |
| 13 (33) | `POST_NOTIFICATIONS`; offline provisioning needs `EXTRA_PROVISIONING_ALLOW_OFFLINE`; `PROVISIONING_LOGO_URI` deprecated; security-log additions. | The notification permission is offered from 13 only. |
| 14 (34) | Foreground services require a type; runtime-registered receivers must state their export behaviour; implicit-intent and `PendingIntent` restrictions; cross-profile contacts and caller-ID become explicit policy (`setManagedProfileContactsAccessPolicy`, `setManagedProfileCallerIdAccessPolicy`). | Registers no receivers at runtime yet. The isolation screen still uses the deprecated cross-profile contacts/caller-ID switches, which stop being the real policy on 14. |
| 15 (35) | Edge-to-edge enforced for targetSdk 35; `dataSync` foreground services time out after 6 h; background activity launches tightened; **Private Space** (`UserManager.USER_TYPE_PROFILE_PRIVATE`, `DISALLOW_ADD_PRIVATE_PROFILE`), which a third-party app can neither create nor manage, only be blocked on a corporate-owned device. | Edge-to-edge handled. Private Space is not mentioned anywhere in the app, so a phone that has one shows a space the app never explains. |
| 16 (36) | Edge-to-edge opt-out removed; predictive back required; adaptive layouts ignore orientation and resizability on large screens; safer intents; `setAutoTimePolicy` / `setAutoTimeZonePolicy`; enterprise setup education screens become redundant. | targetSdk is 35, so none of these apply yet. |

Three consequences worth stating plainly:

1. **A space's name is a device-policy fact, not an app preference.** `setProfileName` renames the
   caller's own profile or managed user, so only a copy running inside that space can rename it.
   The managed profile gets this right (`ProfilePostProvisioner`, `BridgeActivity`), but the app
   then reads its label back from its own `SharedPreferences`, and an extra space is renamed in
   those preferences only, because the device owner cannot rename a user it is not running in.
   So the list can disagree with the system, and a reinstall loses every name.
2. **A profile owner can install existing packages only into an affiliated user** (Android 9
   documentation of `installExistingPackage`). The app never checks `isAffiliatedUser()`, so on a
   phone where the profile is not affiliated the clone fails with a generic error.
3. **State changes arrive as broadcasts, not as polls.** Quiet mode toggled from the system
   launcher or Settings is invisible to this app until a screen is reopened.

## 2. What the mature apps in this category ship

- **Shelter** (work profile, open source): install or clone apps into the isolated space, freeze
  apps, and a file shuttle between the two sides.
- **Island**: isolate, clone, freeze, hide, per-side VPN, launcher shortcuts that start an app in
  the profile from the personal launcher, and "Managed Mainland" (device-owner mode that manages
  the whole personal side).
- **Samsung Secure Folder**: a copy of an installed app with its own data and its own accounts,
  opened from the personal launcher, with its own lock.

Against that, MultiSpace today has: a list of spaces, a managed profile that can take clones, an
extra user that cannot, per-space pause, and a diagnostics console. The gap that a user feels is
narrow and specific:

- an extra space is created empty and can never be given an app;
- nothing launches a space's app from the personal side except opening the space first;
- there is no way to freeze a single app, only the whole space;
- no shortcut, tile or search that reaches into a space.

## 3. Findings, ranked by what would make it fail or feel untrustworthy on his phone

**P0, fix first**

1. **Extra spaces can never contain an app.** `createExtraUser` already passes our own admin
   receiver as the profile owner of the new user, so the capability to install into that space
   exists; nothing inside the space uses it. Every extra space the user creates is an empty
   Android user with no store. *Cost: the structural change in stage 2.*
2. **The app offers itself as the phone's home screen.** `SpaceHomeActivity` is declared with
   `CATEGORY_HOME` and is enabled in every copy, including the personal one, so the system can
   offer MultiSpace as the default launcher and a user can end up with a phone whose home screen
   is a space list. It should be disabled unless the copy is inside a space. *Cost: small.*
3. **Names live in preferences, not in the system.** The managed profile is renamed properly and
   then read back from preferences; an extra space is renamed only in preferences. See
   consequence 1. *Cost: small.*
4. **A clone can fail with "unexpected" when the profile is not affiliated.** *Cost: small.*
5. **The space list is stale after any change made outside the app.** *Cost: small.*
6. **A crash on his phone records one line with no stack trace.** *Cost: tiny.*
7. **Nothing has run on hardware.** The diagnostics screen reports state (device owner,
   provisioning allowed, every permission) but runs no operation, so nothing in the app proves
   that creating a space, cloning an app, pausing or deleting actually works on his phone.
   *Cost: medium (stage 3).*

**P1, production quality**

8. Long operations (create a user, provision a profile, clone an app) keep their state in a view
   model; leaving the screen loses the outcome.
9. Android 14 deprecates the cross-profile contacts and caller-ID switches the isolation screen
   still uses.
10. Private Space on Android 15 is never mentioned, so a phone that has one shows a user the app
    does not explain.
11. No accessibility pass: content descriptions, touch targets, TalkBack reading order.
12. Arabic and English string parity is not checked by anything.
13. targetSdk 35 while Android 16 is current: predictive back, adaptive layouts and the
    auto-time policy APIs are all untouched.

**P2, reach**

14. Launcher shortcut to an app inside a space (Island does this).
15. A quick-settings tile for pause/resume.
16. Freeze a single app rather than the whole space.
17. Share a file between spaces.

## 4. Stages

**Stage 1, behaviour truth (no structural change).** Items 2 to 6. Small, verifiable, and each one
is something the user would otherwise hit himself.

**Stage 2, extra spaces become real spaces (the structural change).** Item 1. Give every space a
copy of this app that is its profile owner, and let that copy: enable the system Play Store in the
space, install an app that exists on the phone into the space (`installExistingPackage`), apply the
space's name with `setProfileName`, and serve the space's own home screen. Consequence: the space
becomes a phone you can use, and "add an app to this space" stops being a feature only the managed
profile has. Cost: a new provisioning path plus bridge direction, roughly the size of the current
bridge, and it needs a real phone to settle whether the platform installs the DPC package into a
user created with `createAndManageUser` (verify on hardware).

**Stage 3, an instrument he can trust.** Items 7, 8 and the diagnostics export: a self-check screen
that actually creates a space, clones one app, pauses and resumes, and prints a pass/fail line per
step with the real error text; long operations moved off the view model; the log exportable as a
file.

**Stage 4, reach.** Items 14 to 17.

**Stage 5, current-Android work.** Items 9 to 13, ending with another strict audit round on the
result.

Each stage lands as its own commits, green on the existing gates, with the per-version emulator
matrix as the floor and the user's phone as the final word.

## 5. Where stage 5 stands

- **9, cross-profile contacts and caller ID on Android 14+.** Done. The space sets the package
  policy on 34+ and the deprecated boolean below it, and reads both back through the matching
  getters, so the switches on screen come from the platform instead of from memory.
- **10, Private Space.** Explained in the limits screen in both languages. It is not listed as a
  space: the only public detector is a flagged API and the profile is hidden while locked, so a
  wrong row would be worse than the honest paragraph.
- **11, accessibility.** Done. The isolation rows are single switch nodes with the whole line
  tappable, and the two one-shot controls (home screen, time zone) are buttons that say what they
  do and confirm when they ran, because Android has no getter that could make a switch there tell
  the truth. The space cards, app rows and space home rows carry the action in the row's own node,
  the self-check steps are one node each with the step read before its result, the log is one node
  per entry in time, tag, message order, a copy is announced when it happens, and a progress line
  is announced when it appears. An instrumented test reads the real semantics tree for the two
  read-only screens, so a regression fails the emulator matrix rather than being noticed later.
- **12, string parity.** Done earlier; the parity test fails the build on any missing translation.
- **13, targetSdk 36.** The manifest already opts into predictive back and declares no orientation
  or resizability locks, and the app is edge-to-edge, so the bump is a build-config change the
  emulator matrix has to confirm rather than a rewrite.

## 6. Where stage 4 stands

- **15, quick-settings tile.** Done. The tile shows the profile state the phone reports (running,
  paused, no space, needs Android 9), a tap asks for the opposite and re-reads the phone instead of
  showing what was asked for, and a tap when there is nothing to pause opens the app. The component
  is declared off and only the personal copy switches it on, and only when it really is the device
  owner; the copy inside a space switches it off, because a profile cannot pause itself. On Android
  13 and newer the setup screen can ask the system to add the tile, and says what the system
  answered; older versions are told where the tile is added by hand.
- **16, freeze a single app.** Done, in the space's own console: each app in the space gets a
  freeze switch, freezing hides it from that space's user so it cannot run or notify, nothing is
  uninstalled and its data stays, and the row stays on screen with an unfreeze so the app can never
  be lost from here. The console reads the result back from the phone instead of showing what was
  asked for, and it refuses to freeze itself, which would remove the only way back. A frozen app
  disappears from the launcher, so the set of frozen packages is written down and checked one
  package at a time against the phone when the console opens; a package the phone no longer hides
  is dropped rather than shown as frozen. Freezing from the personal side without switching into
  the space needs a bridge read-back and is not built yet.
- **14, launcher shortcut into a space.** Done, for the managed profile. The personal copy
  republishes one launcher shortcut per app in the space every time it opens, sorted by name and
  capped at what the launcher will keep, and each one starts this app with the package it wants
  opened. The open itself goes over the existing signed-permission bridge: the copy inside the
  space resolves the app's own launcher entry there, so what opens is the copy that lives in the
  space and not the one on the phone, and a refusal is said out loud and written to the log rather
  than leaving a tap that did nothing. A secondary user is not covered: Android has no public way
  to start an activity in another user from outside it, so a shortcut promising that would be a tap
  that fails.
- **8, long operations outlive the screen.** Done. Creating a user, cloning an app and waiting for
  the store to install one now run in a scope that belongs to the process instead of the screen's
  view model, so leaving the screen neither cancels them nor loses the outcome: the next screen
  reads the same record and shows what the phone did, including a refusal. The end of every
  operation is written to the diagnostics log, so the result outlives the app even though the
  operation does not. One clone at a time per space and one install per package, so a second tap
  cannot overwrite a running one.
- **17, file shuttle.** Started with the data path, which is where the risk is: a file travels in
  128 KiB pieces because one bridge message cannot carry more, and the receiving side refuses an
  empty file, an oversized one, a piece that arrives twice, a piece outside the file, and a name
  that could leave the space's own folder, then checks the pieces add up to the announced size
  before anything is written. The bridge now carries the three steps (announce, piece, write) and
  the sending end is written the same way: announce, send every piece in order, and only then ask
  the space to write, stopping at the first refusal so nothing half-sent is left waiting. Both ends
  have unit tests, including the exact order of the bridge calls and that a refused piece stops the
  transfer before the write. The personal side has a picker on the space's own screen, and the
  space's console lists what arrived, newest first, so a file that crossed the boundary is visible
  where it landed instead of being invisible until someone browses storage.

## 7. Audit round after stages 1 to 5

Read for behaviour that is wrong on the versions in the matrix, not for style. Found and fixed:

1. **Shortcut publishing ran on the main thread.** It reads the launcher's app list, which is disk
   work, while an activity is starting. The dispatcher switch now lives inside `SpaceShortcuts`, so
   a caller cannot get it wrong. The shortcut open path moved off the main thread too, and its
   failure is shown back on the main thread, because a Toast needs a looper and the first version
   of that fix would have thrown on a background thread.
2. **A picked file was read whole before being checked against the size cap.** A two gigabyte pick
   would have been loaded into memory and only then refused. The read now stops one byte past the
   cap and reports the file as too big without ever holding more than the cap.
3. **The tile's pause could be cancelled by the shade closing.** A tile service is destroyed as
   soon as the shade closes, which is exactly while the pause call is still waiting for the phone to
   apply quiet mode. The coroutine is no longer cancelled on destroy: the request is one bounded
   call that finishes on its own, and the tile re-reads the phone the next time it is shown.
4. **The shuttle started the space's bridge activity once per 128 KiB piece.** A 64 MB file would
   have been 512 activity starts, and Android restricts background activity starts, so a long
   transfer could be cut short by something the user did not do. Pieces now travel four to a call,
   which is 512 KiB and still inside what one message may carry; the receiving end splits a payload
   by the same rule the sender uses, so the two ends cannot disagree about boundaries. The failure
   mode is unchanged and honest: a refused call stops the transfer and nothing partial is written.
5. **A string resource with an unescaped apostrophe reached CI.** It fails in Android's resource
   compiler, not in Kotlin or ktlint, so it cost a whole round. `StringEscapingTest` now reads both
   strings files and fails on an unescaped apostrophe or quote.

## 8. What the CI matrix cannot see

Written down so nobody mistakes a green matrix for a verified app. Every line here is something
only the phone, or a device like it, can answer.

- **Whether a space can be provisioned at all on his phone.** `createAndManageUser` is documented,
  but whether the platform installs this app into the user it just created, and whether
  `installExistingPackage` then works, depends on the OEM. Stage 2 exists for exactly this.
- **Whether the two copies stay apart.** The shortcut and the tile rely on the personal copy
  starting an activity in the space. Nothing in the matrix proves that what opens is the copy
  inside the space rather than the personal one, because both have the same package name.
- **Whether hiding an app actually stops its notifications** on his Android version. The freeze
  switch reports what the platform reports, which is not the same as what he will notice.
- **Whether the shade keeps the tile** after the system's add request, and whether a tap while the
  screen is locked applies quiet mode or is refused.
- **Whether the launcher keeps four dynamic shortcuts** and whether it shows them at all on his
  home screen.
- **Whether a file survives the crossing** on his storage, and what happens if the phone is locked
  halfway: a background activity start can be refused, and the transfer then stops with an error
  rather than half-writing.
- **A process kill in the middle of a creation, a clone or a store install.** The operation runs in
  the process, so it dies with the process. What survives is the log line for anything that
  finished; a half-done creation is left exactly as the phone left it, and the app neither resumes
  it nor rolls it back.
- **Low memory.** Addressed where it can be: when the provider states the file's size, the picked
  document is now streamed a call's worth of pieces at a time and never held whole, so the peak is
  one batch rather than the file. A provider that reports no size still falls back to a bounded
  whole read, which is the remaining low-memory case.
- **Accessibility beyond the two read-only screens.** The self-check and the log have an
  instrumented test that reads the real semantics tree. The other screens are single nodes by
  construction, which is a claim about the code, not a test result.

## 9. What the self-check proves, step by step

The check runs real operations and reports what the phone answered, never what was asked for.

1. **This app is the device owner.** A plain query. Without it every later step is skipped.
2. **The phone allows more than one user.** A platform capability query.
3. **A test space is created.** Creates one extra user and reports the phone's own error if it
   refuses. It touches no personal app.
4. **The phone lists the new space.** Reads the user list back; a read that failed is a failure.
5. **The space holds a copy of this app.** The question stage 2 hangs on. Android will not let the
   personal side read the admin state inside another user, so the step answers the part that is
   answerable, whether the package is installed there: passed when it is, failed when the phone
   says it is not, and skipped with the phone's refusal when it will not say.
6. **An app can be brought into that space.** Reported as skipped, with the reason on screen: only
   the copy inside a space can install into it, and a space that was just created has not run
   anything yet. There is no public call from the personal side that installs into another user,
   and pretending otherwise would mean a call that acted on the wrong user.
7. **The test space is removed.** Reports the phone's own error if the removal is refused.
8. **The space is gone from the list.** A read that failed is a failure, not an absence.
9. **The copy inside the managed profile answers.** Skipped with the reason when there is no
   managed profile.
10. **Nothing was left behind.** Again a read that failed is a failure.

What it still cannot prove: whether the admin is enabled inside a space (no public getter from
outside), whether an app can be installed into an extra space (no public call from outside), and
anything about the managed profile beyond the fact that its copy answers.
