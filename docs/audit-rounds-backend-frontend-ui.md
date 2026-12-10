# Five audit rounds: backend, frontend and UI/UX

Written after five rounds of strict review of this repository, each round fixing what it found
before the next one started. The rounds are ordered by theme; every round looks at the data layer,
the screen layer and what the person using the app actually sees.

An Android app has no separate server, so "backend" here means the layer that talks to the system:
the gateways over `DevicePolicyManager`, `UserManager`, `PackageManager` and `LauncherApps`, the
repositories over them, the bridge to the profile-owner copy, and the diagnostics log. "Frontend"
means the view models and the navigation/state that drives the screens. "UI/UX" means the Compose
screens, the words on them, Arabic and RTL, dark mode and accessibility.

## Round 1 - a failure must say what really happened

Found and fixed:

- Suspending the personal apps read the app list with `getOrElse { emptyList() }`. A refused list
  suspended nothing and still reported success with a count of zero. The failure now travels up,
  and a suspend that finds nothing to pause says so instead of leaving the switch looking on.
- A new extra space whose stable id Android would not report was saved under the key `-1`, which
  the next such space would overwrite. The space is removed again and the reason is reported.
- `USER_OPERATION_ERROR_UNKNOWN` was shown as "multi-user is switched off". The phone says only
  "unknown"; that sentence is now kept for phones where `UserManager` really reports multiple
  users unsupported.
- The profile setup returned success even when the bridge activity could not be enabled, which
  leaves every later command unreachable. Enabling is checked against the state Android reports.
- A rename showed the typed text rather than the name the phone stored.

Also: the setup screen, the permission console and the log screen did their reads on the main
thread (package manager, device policy and app-ops calls, a signature digest, a 64 KB file read).
They now take an injectable dispatcher like the other three view models, and four tests record the
thread the data layer is reached on.

## Round 2 - state that outlives the screen

- The activity log is a file, and every screen wrote to it from a `LaunchedEffect` on the main
  thread. The write now happens on the IO dispatcher.
- The permission console read every permission twice per answer, one of them on the calling
  thread, to work out whether a denial was final. One read now does both jobs, off the main thread.
- An install chip that still said "waiting" for an app that had arrived, or that nobody was
  watching any more, stayed on screen. Both are cleared.
- The detail and isolation screens built the same view model factory twice; it is one helper now.

## Round 3 - screens that told half-truths

- The delete dialog said "Delete this space?" for both kinds of space and never named it. It now
  names the space and says whether a work profile or an Android user is erased.
- After reading the profile, a missing Play Store was still shown as an unknown state. A profile
  that was read and has no store is a fact.
- The install progress line printed the package name; it prints the app name now.
- Clearing the log wiped it on the first tap. It asks first.
- The action rows on the spaces list and the detail header were single `Row`s: four Arabic button
  labels on a 360dp screen ran off the edge. They wrap now.

## Round 4 - dark mode, Arabic and screen readers

- The app draws a dark theme from the system setting, but the window theme was fixed to a light
  one, so the first frame and the system bars were white on a phone set to dark. A
  `values-night/themes.xml` fixes that.
- The permission state line was built by gluing "State" to a colon and the value. It is one
  formatted string per language now.
- Section titles are headings for a screen reader, so it can jump between sections instead of
  reading every line of a long console.

## Round 5 - the space home screen and dead code

- The space home screen read the app list from `LauncherApps` on the main thread in `onCreate`.
  It is a home screen, so it sits on the critical path of every press of the home button: the read
  moved to the IO dispatcher, with a loading line while it runs.
- A tap that opened nothing was swallowed by `runCatching`. It now says which app could not be
  opened and why.
- `PermissionsRepository.rowFor` and `stateOf` were the "read every permission twice" path left
  over from round 2. Both are gone.

## What is deliberately not changed

- `config/detekt/baseline.xml` still records long composables (`SpaceDetailScreen`, `SpacesScreen`,
  `SetupScreen`) and the long `BridgeActivity.execute` dispatch. They are readable as they are, and
  splitting a Compose screen into more functions to satisfy a counter would make it harder to
  follow, not easier. The entries are visible in the baseline, not hidden behind a `@Suppress`.
- Package visibility in the manifest covers the store, Google services and launcher apps, which is
  everything the app reads today. A future feature that lists other packages needs its own
  `<queries>` entry at the time, because Android 11+ returns a short list instead of an error.
