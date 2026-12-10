# To do

Open items from the full test + security round (2026-10-28). Tick them off as
they're done; anything bigger moves to `ROADMAP.md`.

## Testing not yet covered

The emulator round (Pixel, Android 15) covered every mini-app, edge cases,
offline, process death and large fonts. Still to do, mostly on a real phone:

- [ ] Older Android versions (minSdk is 29 / Android 10: run on 10–13 at least)
- [ ] Real bank SMS: capture, history import, categories, needs-review flow
- [ ] A real Bluetooth heart-rate sensor (chest strap or a watch broadcasting HR)
- [ ] The Play edition installed on a device (alongside the full edition)
- [ ] TalkBack: every screen readable and operable with the screen reader
- [ ] Move outdoors with real GPS: routes + ghost, PR alerts, elevation data
- [ ] Database upgrade on the phone (move.db v2 → v5) keeps all history

## Security follow-ups

- [~] **Release signing.** Done in code (2026-12-10): CI builds a signed `Quiver.apk`
      (full) + `Quiver-play.aab` from the `RELEASE_*` secrets. Still to do: add the 4
      GitHub secrets (RELEASE_KEYSTORE_B64, _PASSWORD, RELEASE_KEY_ALIAS, _KEY_PASSWORD),
      back up `~/.quiver-signing/`, and delete the committed `app/debug.keystore` from
      release use. Package is now `com.quiver.app`, so it installs as a new app:
      export a backup first.
- [ ] **AI web search can carry private text off the phone.** The agent can read
      notes/expenses, then search the web with them (DuckDuckGo). Only search
      when the user asks to, or confirm first. Fix the install screen's "never
      leaves the device" wording.
- [ ] **AI model download integrity.** Pin a fixed Hugging Face revision and
      check a SHA-256 before loading the model.
- [ ] **No keys in the APK.** `CARTESIA_API_KEY` / `HF_TOKEN` would be compiled
      into BuildConfig if set: move to user-entered or server-side.
- [ ] Decide one cloud-backup rule: quiver.db + prefs are in Google backup,
      move.db (location history) is not.
- [ ] Optional "hide in recent apps" (FLAG_SECURE) for Expenses and Notes.
- [ ] Optional at-rest encryption (SQLCipher) for quiver.db / move.db — after
      release signing is fixed.

## Decided

- Sharing an image to Quiver schedules its clean-up straight away, without a
  confirmation: auto-deletion is the point of Screenshots. (Any app can send that
  intent; accepted.)
