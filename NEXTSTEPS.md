# HealthCoach Release, CI/CD & Distribution Roadmap

This document outlines the operational roadmap for HealthCoach as it transitions to automated continuous integration, semantic versioning, multi-platform packaging (Windows, Linux, Android), public release distribution via GitHub Pages, and store deployments (Google Play Store and Flathub).

It is structured to provide:
1. **GitHub Contributors & Users**: Clear visibility into how HealthCoach builds, tests, packages, versions, and publishes releases while preserving strict local-first data sovereignty.
2. **Project Maintainer**: Explicit, step-by-step manual action items and configuration checklists required across Google Cloud, GitHub settings, Google Play Console, and Flathub.
3. **Automated Plan Reference**: Implementation details are tracked in the Junie delivery plan at `.junie/plans/cicd-packaging-and-store-distribution.md`.

---

## High-Level Architecture & Release Principles

* **User Data Sovereignty & Offline Independence**: All health metrics remain stored in an embedded SQLite database on the user's device with zero telemetry. Synchronization only occurs to endpoints chosen by the user (local folders, peer-to-peer Wi-Fi LAN, or a user-selected visible Google Drive folder).
* **Conventional Commits & Semantic Versioning (SemVer)**: Commit messages follow Conventional Commits (`feat:`, `fix:`, `perf:`, `chore:`). Automated workflows analyze commit history, generate changelogs, tag Git releases (`vMAJOR.MINOR.PATCH`), and inject the active version directly into Gradle builds and the in-app **About** screen.
* **Seamless Multi-Platform Desktop & Mobile Packaging**:
  - **Windows**: Bundles a standalone installer (`HealthCoach.msi`) containing an embedded Java runtime (via `jlink`/`jpackage`) and native SQLite DLLs. No external Java or driver installations required.
  - **Linux**: Distributed as a sandboxed **Flatpak** on Flathub, alongside standalone `.deb` and `.rpm` packages.
  - **Android**: Distributed as direct `.apk` downloads on GitHub and as signed Android App Bundles (`.aab`) on Google Play.
* **Visible-folder OAuth**: The folder-sync flow requests `drive.file` using the existing Google OAuth clients. Android registrations must match the application ID and signing certificate; do not create replacement clients just to change scopes or configuration names.
* **Public Landing Page & Client Discovery**: A static GitHub Pages site (`https://bigtlb.github.io/healthcoach/`) provides direct binary download buttons, full release history with categorized Conventional Commit changelogs, legal/privacy policies, and a web destination linked from within the desktop and mobile apps to facilitate peer-to-peer companion setup.

---

## Phase-by-Phase Roadmap & Action Items

### Phase 0: Medical & Health Disclaimer & Repository Badges

#### What's Happening
HealthCoach is personal wellness software. To comply with app store guidelines (Google Play Health Apps Policy, Apple App Store, and open source safety standards), clear health disclaimers are added across all user touchpoints (repository, app About screen, web landing page). Dynamic shields are also added to the top of `README.md` to display live CI build status and the latest release tag.

#### Maintainer Action Items
- [x] Review and approve the standard medical disclaimer text:
  > **Medical & Health Disclaimer**
  > 
  > *HealthCoach is designed and provided solely for personal health tracking, wellness organization, and informational purposes. HealthCoach is not a certified medical device and does not provide clinical diagnoses, medical advice, treatment plans, or emergency health intervention.*
  > 
  > *The clinical classifications (such as American Heart Association blood pressure categories) and metabolic calculations (such as Mifflin-St Jeor BMR and TDEE estimates) provided in this application are general educational references only. Always consult a qualified physician or licensed healthcare professional before making health, dietary, exercise, or medical decisions, or if you have concerns regarding your blood pressure readings, heart rate, or body weight.*

#### Implementation Deliverables
- [x] Create `DISCLAIMER.md` in repository root.
- [x] Add Medical Disclaimer section and dynamic CI/Release badges to `README.md`.
- [x] Add `AppInfo.MEDICAL_DISCLAIMER` in `AppInfo.kt` and render disclaimer card in `AboutTab.kt`.

---

### Phase 1: Google Cloud & Google Drive OAuth Setup

#### What's Happening
HealthCoach syncs to a visible, user-selected Google Drive folder using native authorization and the `drive.file` scope. Reuse the existing OAuth clients from the `HealthCoach Sync` project; scopes are requested by the app and are not tied to a new client ID. The app does not migrate, inspect, or prompt to delete old app-data contents.

#### Maintainer Action Items
- [ ] **Select the existing Cloud project**: Open [Google Cloud Console](https://console.cloud.google.com/) and select `HealthCoach Sync`. Do not create a replacement project for this setup.
- [ ] **Confirm the API and consent scope**:
  1. In **APIs & Services → Library**, confirm both **Google Drive API** and **Google Picker API** are enabled. The native desktop/mobile Picker flow does not require a Picker API key.
  2. In **Google Auth Platform → Data Access** (or **APIs & Services → OAuth consent screen → Scopes**), ensure `https://www.googleapis.com/auth/drive.file` is declared. Keep the existing app name, audience, support email, and test-user configuration unless they independently need updating.
- [ ] **Inventory and reuse the existing clients**: In **Google Auth Platform → Clients** (or **APIs & Services → Credentials**), retain the existing `Desktop`, `Android Local`, `Android CI/CD`, and `Android Google Play Store` clients. Do not create replacements, rename them, or delete them as part of this setup. Use the existing Desktop client ID and its associated secret for desktop builds.
- [ ] **Verify Android client registrations before assigning them to builds**:
  1. Run `./gradlew :androidApp:signingReport`. The debug application ID is `com.lbthomas.healthcoach.debug`; the release application ID is `com.lbthomas.healthcoach`.
  2. Compare each existing Android OAuth client's registered package name and SHA-1 with the build/install path that will use it. The direct-release signing SHA-1 can be checked in `signingReport` or from the configured release keystore with `keytool -list -v`.
  3. Separately check the **Play App Signing** SHA-1 in Google Play Console under **Setup → App integrity**. Use the existing client registered for that exact package/SHA-1 pair; do not assume the Play and direct-release fingerprints are interchangeable.
  4. If an existing registration does not match the needed package/SHA-1 pair, stop and resolve the registration choice before configuring that build. Do not substitute a mismatched client ID or create a replacement as part of this setup.

The client names are descriptive labels only. Android OAuth registration is determined by the package name and signing certificate SHA-1, while the client ID values injected by the build are configuration values; a client ID does not register or change an Android package/signing certificate. This flow uses native authorization with `drive.file`; it needs the Google Picker API enabled, but no JavaScript Picker API key or additional Android manifest permission.

---

### Phase 2: Local Development Environment Setup

#### What's Happening
Local development continues using standard `./gradlew` commands. Credentials and SDK configurations are kept strictly in `local.properties` (ignored by Git) without requiring Docker or remote CI secrets.

#### Maintainer Action Items
- [ ] Keep the existing OAuth entries in `/local.properties`; do not add new client IDs or secrets for folder sync:
  ```properties
  sdk.dir=/path/to/your/Android/Sdk
  google.clientId.desktop=EXISTING_DESKTOP_CLIENT_ID.apps.googleusercontent.com
  google.clientSecret.desktop=EXISTING_DESKTOP_CLIENT_SECRET
  google.clientId.android=EXISTING_ANDROID_CLIENT_ID.apps.googleusercontent.com
  ```
  These are the original property names. `shared/build.gradle.kts` uses these same values for native `drive.file` authorization; it does not read separate folder-sync client properties. Use an existing Android client registered for the package/signing identity of the build; the client ID does not replace that registration. The Desktop client secret is included in the distributed native app and is not a security boundary; keep it out of source control nonetheless. Keep `local.properties` out of version control.
- [x] Verify local build and test suite:
  ```bash
  ./gradlew check
  ```

---

### Phase 3: Conventional Commits & AI Coding Agent Guidelines

#### What's Happening
To automate changelog generation and semantic version tagging, commit messages follow the Conventional Commits specification:
* `fix(<scope>): <description>` $\rightarrow$ Increments **PATCH** (`1.0.0` $\rightarrow$ `1.0.1`)
* `feat(<scope>): <description>` $\rightarrow$ Increments **MINOR** (`1.0.0` $\rightarrow$ `1.1.0`)
* `feat(<scope>)!:` or `BREAKING CHANGE:` $\rightarrow$ Increments **MAJOR** (`1.0.0` $\rightarrow$ `2.0.0`)
* `chore:`, `docs:`, `test:`, `refactor:`, `ci:` $\rightarrow$ Excluded from version bumps

#### Maintainer Action Items
- [x] Adopt Conventional Commit formatting for personal Git commit messages (e.g. `feat(sync): add companion client discovery`).
- [ ] Configure IDE Git commit message templates or plugins if desired.

#### Implementation Deliverables
- [x] Configure AI coding agent guidelines (`.junie/guidelines.md`) for Conventional Commit enforcement.
- [x] Add Git tag SemVer derivation logic in `build.gradle.kts` and code-generate `AppBuildConfig.APP_VERSION`.

---

### Phase 4: GitHub Repository Settings & Secrets

#### What's Happening
GitHub Actions workflows require permissions to publish release tags, create release assets, and deploy to GitHub Pages. Private signing keys and API secrets are securely stored in GitHub Secrets, while non-sensitive IDs are kept in GitHub Variables.

#### Maintainer Action Items
- [x] **Workflow Permissions**: On GitHub, navigate to **Settings** → **Actions** → **General** → set **Workflow permissions** to **Read and write permissions**.
- [x] **Configure GitHub Secrets** (**Settings** → **Secrets and variables** → **Actions** → **Secrets**):
  - `RELEASE_KEYSTORE_BASE64`: Base64-encoded Android release keystore used by release builds. Generate the value with `base64 -w 0 release.keystore` on Linux or `base64 -i release.keystore` on macOS.
  - `RELEASE_KEYSTORE_PASSWORD`: Password for that keystore.
  - `RELEASE_KEY_ALIAS`: Alias of the release key (the Gradle default is `healthcoach` if no value is supplied).
  - `RELEASE_KEY_PASSWORD`: Password for that key alias.
  These Android signing values are separate from Google OAuth. Phase 1 covers OAuth clients only; use the certificate that actually signs the direct-release APK when registering its Android OAuth client.
- [x] **Reuse the existing Google OAuth Actions Variables** (**Settings** → **Secrets and variables** → **Actions** → **Variables**):
  - `GOOGLE_CLIENT_ID_DESKTOP`: Existing Desktop OAuth client ID.
  - `GOOGLE_CLIENT_SECRET_DESKTOP`: Existing Desktop client secret value, already consumed from Variables by the prior workflows.
  - `GOOGLE_CLIENT_ID_ANDROID`: Existing Android OAuth client ID used by release workflows.
  No new `*_DRIVE_FILE` Variables or Secrets are needed. Android client IDs are configuration values, not secrets. The workflows use these original names, and Gradle maps them to the folder-sync authorization configuration. The Desktop client secret is extractable from a distributed native application, so it is not a security boundary. The native folder flow uses `drive.file`; no Picker API key is required.
- [x] **Enable GitHub Pages**: In repository **Settings** → **Pages**, select **Deploy from a branch** (`main` / `/docs` folder).

---

### Phase 5: Automated CI/CD & Multi-Platform Packaging Matrix

#### What's Happening
Two primary workflows automate verification and release builds:
1. **PR Validation (`.github/workflows/pr-validation.yml`)**: Runs on pull requests to execute unit tests, Android lint, and SqlDelight migration verification (`verifyMigrations = true`) in a fork-safe manner without requiring access to repository secrets.
2. **Release Packaging (`.github/workflows/release.yml`)**: Triggered by release tags (`v*`) or manual dispatch. Builds all native binaries in parallel across Windows and Ubuntu runners, generates categorized changelogs from Conventional Commits, and publishes the GitHub Release.

#### Maintainer Action Items
- [x] Trigger the initial release workflow via manual dispatch or by pushing a version tag (e.g., `v1.0.0`).
- [x] Verify that generated binary artifacts (`HealthCoach-<version>.msi`, `HealthCoach-<version>-windows.zip`, `HealthCoach-<version>.apk`, `HealthCoach-<version>.aab`, `HealthCoach-<version>.flatpak`, `healthcoach_<version>_amd64.deb`, `healthcoach-<version>-1.x86_64.rpm`) attach cleanly to the GitHub Release.

---

### Phase 6: GitHub Pages Landing Page, Release History & In-App Companion Links

#### What's Happening
As soon as the initial release artifacts are published, the public GitHub Pages site is deployed at `https://bigtlb.github.io/healthcoach/`. It provides immediate binary downloads, hosts the full release history with commit summaries, displays the privacy policy and medical disclaimer, and serves as the destination for in-app companion client discovery links.

#### Maintainer Action Items
- [x] Verify the live landing page at `https://bigtlb.github.io/healthcoach/`.
- [x] Review the published Privacy Policy (`docs/privacy-policy.html`) and Medical Disclaimer (`docs/terms.html`).

#### Implementation Deliverables
- [x] Create static landing page (`docs/index.html`) with direct download buttons for latest MSI, APK, and Flatpak/DEB binaries.
- [x] Create release history view (`docs/releases.html`) with Conventional Commit changelog categories.
- [x] Add `AppInfo.WEBSITE_URL` and add website links in `AboutTab.kt` and `SyncTab.kt` (companion client discovery banner for peer-to-peer sync).

---

### Phase 7: App Store Registrations & Listings (Google Play & Flathub)

#### What's Happening
HealthCoach is prepared for distribution via official application catalogs: the Google Play Store for Android and Flathub for Linux.

#### Maintainer Action Items (Google Play Console)
- [x] Register Google Play Developer account at [Google Play Console](https://play.google.com/console/signup) ($25 one-time fee) and complete verification.
- [x] Create app listing (`HealthCoach`), set default language to `en-US`, Free app.
- [x] Complete store listing assets (512x512 icon, 1024x500 feature graphic, screenshots, descriptions).
- [x] Complete policies:
  - **Privacy Policy**: `https://bigtlb.github.io/healthcoach/privacy-policy.html`
  - **Data Safety Form**: Declare "No data collected / No data shared".
  - **Health App Declarations**: Declare health tracking (weight, blood pressure, nutrition).
- [ ] Upload initial signed `.aab` (from Phase 5 release) to **Internal Testing** track to activate Play App Signing.
- [ ] After Play App Signing is active, go to **Setup → App integrity** and copy the **App signing key certificate SHA-1**. Compare it with the direct-release SHA-1 from Phase 1 and verify that an existing Android OAuth registration matches the Play package/SHA-1 pair. Do not assume the direct-release and Play signing fingerprints are interchangeable. The Play workflow uses the existing `GOOGLE_CLIENT_ID_ANDROID` Actions Variable; its value does not replace the package/SHA-1 registration.
- [ ] Enable **Google Play Developer API** in Google Cloud, create a Service Account with Release Manager permissions, download JSON key, and add to GitHub Secrets as `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`.
- [ ] Add Google Play badge to `docs/index.html` and version shield to `README.md`.

#### Maintainer Action Items (Flathub)
- [ ] Author AppStream metadata (`com.lbthomas.healthcoach.metainfo.xml`), `.desktop` file, and 512x512 icon.
- [ ] Fork `flathub/flathub`, create branch `com.lbthomas.healthcoach`, add Flatpak manifest, and submit PR.
- [ ] Once approved, add `FLATHUB_DEPLOY_KEY` to GitHub Secrets.
- [ ] Add Flathub badge to `docs/index.html` and version shield to `README.md`.

---

### Phase 8: Repeatable Store Publishing Workflows

#### What's Happening
Publishing updates to Google Play and Flathub is separated into independent, repeatable manual workflows (`workflow_dispatch`). This allows the maintainer to review release notes, choose target rollout percentages, or select specific test tracks before deploying.

#### Workflows Overview
1. **Google Play Deployment (`.github/workflows/deploy-play-store.yml`)**:
   - Maintainer selects `track` (`internal`, `alpha`, `beta`, `production`), `user_fraction` (e.g. `0.1` for 10%), and inputs "What's New" text.
   - Builds signed `.aab` and uploads via Google Play API using `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`.
2. **Flathub Deployment (`.github/workflows/deploy-flathub.yml`)**:
   - Maintainer selects release tag (e.g., `v1.1.0`) and enters changelog notes.
   - Computes SHA-256 hash of Linux binary, updates the Flathub repository manifest, and submits the update.

---

## Maintainer Action Items Checklist

Use this quick checklist to track all manual setup tasks across platforms:

### 📋 Initial Setup & Credentials
- [x] Approve sample Medical & Health Disclaimer text.
- [ ] Select the existing Google Cloud project `HealthCoach Sync`, confirm Google Drive API and `drive.file`, and verify/reuse the existing Desktop and Android OAuth clients in Phase 1.
- [ ] Confirm the existing Android clients match the debug, direct-release, and (if its SHA-1 differs) Play App Signing package/certificate pairs; do not create replacement clients as part of this setup.
- [ ] Keep the existing OAuth entries in `/local.properties` as described in Phase 2; no `driveFile` overrides are required.
- [x] Enable GitHub Actions read/write permissions in repository settings.
- [x] Reuse the existing `GOOGLE_CLIENT_ID_DESKTOP`, `GOOGLE_CLIENT_SECRET_DESKTOP`, and `GOOGLE_CLIENT_ID_ANDROID` GitHub Actions Variables in Phase 4; do not add new suffixed credentials.
- [x] Enable GitHub Pages in repository settings.

### 📋 App Store Onboarding (Post Initial Release)
- [ ] Register Google Play Developer account ($25 fee) and fill in store listing details.
- [ ] Upload the initial `.aab` to Google Play Console to activate Play App Signing, then compare its **App signing key certificate SHA-1** with the direct-release certificate and follow the separate-registration instructions in Phase 7.
- [ ] Create Google Play API Service Account and add `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` secret to GitHub.
- [ ] Submit Flathub onboarding PR to `flathub/flathub` and add `FLATHUB_DEPLOY_KEY` secret.
- [ ] Add store badges to `docs/index.html` and store shields to `README.md`.
