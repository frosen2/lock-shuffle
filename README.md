# Lock Shuffle

Shows a different photo (from ones you add from your gallery) on your lock screen every time you turn on your phone.
It swaps the photo when the screen turns off, so the new one is already there when you wake the phone.

## Install on your phone

1. On your phone, open this repo's **Releases** page (the newest one is at
   `https://github.com/frosen2/lock-shuffle/releases/latest`) and download `LockShuffle.apk`.
   If Chrome says "File might be harmful", tap **Download anyway**. If you can't find the file,
   open Chrome → **⋮ → Downloads** and tap it there.
2. Open the downloaded file. If Android asks, allow your browser or Files app to
   *install unknown apps*, then tap **Install**.
   If Play Protect warns about an unrecognized app, tap **More details → Install anyway**.

## Set it up

1. Open **Lock Shuffle** and tap **Add photos**. Pick as many photos as you like from your gallery.
   (The app keeps its own copies, so deleting them from your gallery later is fine.)
2. Tap **Turn on**.
3. Tap **Keep it running (battery setting)** and choose **Allow**, so Motorola's battery saver doesn't stop it.
4. Lock your phone and turn it on again: you'll see a new photo each time.

A small silent notification ("Lock Shuffle is on") stays while it's running, because Android requires one
for apps that work in the background. Long-press it to turn that notification off; the app keeps working.

## Notes
- Photos are chosen at random, never the same one twice in a row. Tap **Add photos** again any time to add
  more; **Remove all photos** starts over (your gallery isn't touched).
- Only the lock screen changes; your Home screen wallpaper stays the same.
- If it stops after a while, open the app and check that it says "On". Also check
  **Settings → Apps → Lock Shuffle → App battery usage → Unrestricted**.

## Building it yourself

Every push to GitHub builds the APK with GitHub Actions and publishes it as a release.
To build locally you need the Android SDK and JDK 17: `./gradlew assembleRelease`.
