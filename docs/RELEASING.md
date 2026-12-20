# Releasing Quiver

## The flow
1. Open a PR. **CI** runs (tests, lint, both editions compile). Nothing is released, no version is used.
2. Put one label on the PR to say what kind of release it is:

   | Label | Use for | Example |
   |---|---|---|
   | `release:patch` | bug fix, small improvement (**default if no label**) | 1.4.2 → 1.4.3 |
   | `release:minor` | new feature | 1.4.2 → 1.5.0 |
   | `release:major` | big or breaking change | 1.4.2 → 2.0.0 |
   | `release:none` | docs, CI, refactor: merge without releasing | no change |

3. Merge to `main`. **Release** runs once: it picks the next version from the latest tag, builds the signed
   APK (full) and AAB (Play), creates the GitHub Release, and uploads the AAB to Google Play.
4. To release without a PR (or pick a different Play track): Actions → Release → Run workflow.

## Naming
- Git tag and GitHub Release: `vMAJOR.MINOR.PATCH` (e.g. `v1.5.0`), title `Quiver 1.5.0`.
- `versionName` = `1.5.0`. `versionCode` = `major*10000 + minor*100 + patch` (1.5.0 → 10500), so it always rises.
- Play release name = `1.5.0`; "What's new" = the PR title.
- Labels are always `release:<type>`. Only merges to `main` create versions; branches and PRs never do.

## One-time setup
1. Labels: `./.github/labels.sh`
2. Play Console → Setup → API access: link a Google Cloud project, create a **service account**, grant it
   "Release manager" (or Release apps to testing tracks) on this app, create a JSON key.
3. The very first AAB must be uploaded by hand in the Play Console (and the app listing finished). Until the app
   has been released once, set repository variable `PLAY_STATUS=draft`.
4. GitHub → Settings → Secrets and variables → Actions:
   - secret `PLAY_SERVICE_ACCOUNT_JSON` = the whole JSON key
   - (existing) `RELEASE_KEYSTORE_B64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`
   - optional variables: `PLAY_TRACK` (default `internal`), `PLAY_STATUS` (default `completed`)
5. Optional: Settings → Branches → protect `main`, require the **CI / check** status.

Promote internal → production in the Play Console, or run the workflow with `track: production`.
