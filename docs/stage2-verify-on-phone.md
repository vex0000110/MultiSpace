# Stage 2 on a real phone: what to do, in order, and what proves it

Stage 2 is the structural change: every space gets a copy of this app that is that space's profile
owner, so the space can have a store, its own home screen and its own apps. Everything in it is
written against documented platform behaviour, and two of its foundations cannot be proven without
a phone. This is the shortest run that proves or disproves them, in the order that costs least to
repeat.

Run each step on the phone that already has MultiSpace installed as device owner. After each step,
write down what the screen said, not what should have happened.

## 1. Create an extra space and watch for its admin

1. Create a space of type "extra user" with any name.
2. Open Settings, Users, and confirm the space exists with that name.
3. Open Settings, Security, Device admin apps (or the equivalent on this release) and confirm
   MultiSpace is listed as an active admin **inside** the extra user as well as on the personal
   side.

What this proves: whether the platform installs this package into a user created with
`createAndManageUser` and enables the admin receiver there. This is the unknown the whole stage
rests on. If the admin is not listed inside the space, nothing below can work and the stage needs a
different path (see the note at the end).

## 2. The space names itself

1. Switch to the space and open MultiSpace there.
2. Go back to Settings, Users on the personal side.

Expected: the space's name matches what you typed, because the copy inside the space applies it with
`setProfileName` on every setup pass. If the name is right in the list but wrong in Settings, the
in-space setup did not run.

## 3. The space gets a store

1. Inside the space, open the MultiSpace console.
2. Expected: the store row reads as ready, without asking you to do anything.
3. Tap the store icon in the space's app list.

Expected: the Play Store opens inside the space, signed out of any account.

What this proves: `enableSystemApp` for the store and the Google services it needs, as that space's
profile owner.

## 4. The space gets a home screen

1. Inside the space's console, tap the home-screen action.
2. Press the home button.

Expected: the space's own home screen opens, showing that space's apps. The personal side must
still offer the normal launcher and must never offer MultiSpace as a home screen candidate.

## 5. An app comes from the phone into the space

1. Inside the space's console, find the section that lists apps from the phone.
2. Pick a small app that is installed on the personal side and not in the space.
3. Watch the space's app list.

Expected: the app appears in the space within a few seconds, and disappears from the console's
"from your phone" list. Open it and confirm it runs with its own data, signed out of the account it
has on the personal side.

If instead the console reports that the space is not affiliated: the affiliation id did not reach
the copy inside the space. If it reports that the phone refused: the app is on the phone but the
platform will not install it into this user, which is the case for some system apps and for apps
that are not installed for any user at all.

## 6. The personal side is untouched

1. Open the app on the personal side and confirm it is still signed in, with its data intact.
2. Confirm the app you copied is still installed and signed in there.

Expected: no change. The copy inside the space is a separate installation; nothing in this stage
writes to the personal side's app data.

## 7. Remove the space

1. Remove the extra space from the personal side.
2. Confirm in Settings, Users that the user is gone, and that the personal side's app list no longer
   shows it.

Expected: the space and everything in it are gone, and the personal side is unaffected.

## If step 1 fails

The stage assumes the platform enables our admin inside a user created with
`createAndManageUser`. If the admin is not there, the fallback is the affiliation-and-bind path in
the Android multi-user guide: the device owner keeps a service in the space, binds to it with
`bindDeviceAdminServiceAsUser` after `getBindDeviceAdminTargetUsers`, and asks it to do the work.
That is a larger change and should not be built until a phone has shown the simple path failing,
because the simple path is the one the documentation describes.
