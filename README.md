# TRAZO for Android

**A native strength-training app, backed by a training engine that adapts as you train.**

TRAZO helps lifters follow a structured programme, record each session and track progress over time. The Android app is the mobile client for the TRAZO platform; plan generation, progression rules and account entitlements are handled by the backend.

[Backend and administration repository](https://github.com/jl-hita/Trazo)

## In the app

<p align="center">
  <img src="landing-screenshots/en/02-plan.png" width="190" alt="Training plan" />
  <img src="landing-screenshots/en/03-session.png" width="190" alt="Workout session" />
  <img src="landing-screenshots/en/18-adaptation.png" width="190" alt="Training adaptation" />
  <img src="landing-screenshots/en/19-progress.png" width="190" alt="Training progress" />
</p>

## What it does

- **Personalised plans.** A guided setup captures training goal, experience, weekly availability, session length, equipment and limitations. The server generates the programme and decides what comes next.
- **Structured training.** Macrocycle phases, training blocks, weekly schedules and exercise prescriptions are presented in the app.
- **Workout tracking.** Record sets, repetitions, loads, RIR and session feedback. Workouts can be logged for the day they actually took place, including previous days.
- **Journal, analysis and sporting profile.** A calendar of every workout, any period beside an equivalent one, week, month and year summaries, milestones and image cards the user chooses to share. The figures come from the backend (`docs/training-journal.md` there); a server without those routes is reported as not offering them yet.
- **Import workout history.** Import CSV exports from Strong or Hevy from the Account screen. The app previews the file, lets the user match exercises that cannot be recognised confidently, and supports removing the imported history. Imported workouts appear in the journal and progress views, but remain separate from TRAZO workout logs and are not used by plan generation, progression or adaptation.
- **Progression and adaptation.** The backend uses training history and feedback to adjust upcoming loads, volume and intensity. The app displays those decisions and their context.
- **Exercise catalogue.** Browse and filter exercises, inspect details and replace an exercise with a suitable alternative.
- **Flexible scheduling.** Plans can use a calendar or rotate sessions in sequence, without fixed weekdays.
- **Home-screen widget.** Shows the next session using the plan stored on the device. Its account-specific content is cleared on sign-out.
- **Account and communication.** Email/password and Google sign-in, email verification, password recovery, optional TOTP two-factor authentication, review requests and conversations. The account can be deleted from the Account screen (with the password or a fresh Google sign-in, plus the 2FA code when enabled), and the privacy policy and terms of use are linked there and on the sign-in screen.
- **Referrals and subscriptions.** Referral invitations and reward status, with Google Play Billing integration and subscription access controlled by the backend. Paid access enforcement is configurable and is off by default.
- **Notifications.** Firebase Cloud Messaging delivers review updates and announcements. Firebase configuration is supplied by the API at runtime.
- **Language support.** The UI is translated into 29 languages: English, Spanish, Catalan, Galician, Basque, Brazilian Portuguese, French, Italian, German, Dutch (also offered as Flemish), Danish, Norwegian Bokmål, Swedish, Finnish, Polish, Czech, Slovak, Slovenian, Croatian, Serbian (Latin alphabet), Bosnian, Macedonian, Russian, Greek, Turkish, Arabic, Simplified Chinese, Japanese and Korean. English is the fallback for any other device language. Translations have not been reviewed by native speakers yet. Weights and decimals follow the decimal separator of the app language. The app sends its language preference to the API; server-generated explanatory text is currently available in Spanish and English, with English used as the fallback for other languages.

## Technical overview

| Area | Implementation |
| --- | --- |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3, Manrope typeface and TRAZO brand palette |
| Networking | Retrofit, OkHttp |
| Async work | Kotlin Coroutines |
| Navigation | Navigation Compose |
| State and lifecycle | AndroidX Lifecycle |
| Authentication | Credential Manager, Google Identity, JWT |
| Local protection | Android Keystore-backed token storage |
| Push | Firebase Cloud Messaging |
| Distribution | Google Play App Bundle, R8 |
| Minimum Android version | Android 8.0 (API 26) |

The application uses a versioned REST API. The backend owns the training rules and validates subscription access; the Android client is responsible for interaction, local workout state and presenting the server's responses.

The visual system uses Manrope typography, a navy base with blue action accents and teal for decisions made by TRAZO, plus a restrained logo mark and consistent tonal surfaces across light and dark themes. Workout layouts are designed to keep set entry usable on short and landscape screens.

## Local development

### Requirements

- Android Studio with a compatible Android Gradle Plugin (the project currently uses AGP 8.13.2).
- JDK 17.
- Android SDK 36.
- The Gradle wrapper included in this repository.
- A reachable TRAZO API for authenticated and server-backed features.

Build the debug APK:

```bash
./gradlew --no-daemon :app:assembleDebug
```

Run unit tests:

```bash
./gradlew --no-daemon :app:testDebugUnitTest
```

### API endpoint

The debug build defaults to the Android emulator's host bridge:

```text
http://10.0.2.2:5001/
```

You can override the endpoint without changing source code:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PapiScheme=https \
  -PapiHost=your-api-host.example \
  -PapiPort=443
```

Or provide a complete base URL:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PapiBaseUrl=https://your-api-host.example/
```

Cleartext HTTP is restricted to debug builds. Release builds require HTTPS and must be compiled with the intended API endpoint.

### Google Sign-In

Configure a Web OAuth client ID as `googleWebClientId`:

```bash
./gradlew --no-daemon :app:assembleDebug \
  -PgoogleWebClientId=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

The backend must be configured with the matching client ID. Register the Android OAuth client for package `com.trazo.android` and the signing certificate fingerprints used by your builds. No Google client secret belongs in the APK.

See [configuration](docs/configuration.md) for the full setup.

## Reliability and data

Authentication tokens are stored using Android Keystore-backed protection. The app also keeps local workout drafts and pending records so an interrupted session is not immediately lost.

Local workout drafts, caches, history and the pending-record queue are encrypted at rest (`LocalCipher`, Keystore-backed). Pending records are delivered by a WorkManager job (`WorkManagerSyncScheduler`) as well as by the app flows that refresh the plan; delivery is serialised, so the two cannot submit the same entry twice, and each record keeps its `ClientRequestId` across retries. An expired session keeps the queue and the drafts for the next sign-in of the same account (another account never receives them); signing out, after a warning, and deleting the account erase them. A log refused for lack of Premium stays with its reason. A workout log is saved in that queue before it is sent and leaves it only on a final answer from the server; one the server refuses stays on the phone, with the reason, until the user retries or deletes it, and a queue that cannot be decrypted is kept and merged back once it can be read. Both are covered by unit tests; behaviour across process death and network changes has not yet been validated on real devices. The instrumented tests (`androidTest`) cover signing in and the plan, progress and account tabs, with accessibility checks; CI runs them on an emulator. To run them, start `python tools/mock-api/server.py --lang en` and use `./gradlew :app:pixelApi34DebugAndroidTest -PapiBaseUrl=http://10.0.2.2:8099/` (or `:app:connectedDebugAndroidTest` on a running emulator); without that address the signed-in test is skipped.

Unexpected crashes and unreadable API failures can be reported to the backend's error-ticket system. Release builds upload their R8 mapping file when the CI secret is configured, allowing supported crash traces to be de-obfuscated for investigation.

## Tests and delivery

GitHub Actions runs `:app:lintDebug`, `:app:testDebugUnitTest`, `:app:assembleDebug` and `:app:bundleRelease`, plus `:app:pixelApi34DebugAndroidTest` on a managed emulator using the mock API. The separate `Android Release` workflow runs on pushes to `main` (and manual dispatch on `main`): when its required signing, Play service-account and API/OAuth secrets are present, it waits for Android CI to pass for the exact commit, builds and signs the AAB, optionally uploads the R8 mapping, preserves release artifacts for 90 days and publishes to the configured Play track (`PLAY_STORE_TRACK`, default `alpha`). If required secrets are missing, publication is skipped. See [release process](docs/release.md) for the full contract.

These checks are useful regression safeguards, but they are not a substitute for testing the complete experience on a physical device.

## Related documentation

- [Build and configuration](docs/configuration.md)
- [Release process](docs/release.md)
- [Backend architecture and training engine](https://github.com/jl-hita/Trazo/tree/main/docs)

---

The Android client is under active development alongside the [TRAZO backend](https://github.com/jl-hita/Trazo).
