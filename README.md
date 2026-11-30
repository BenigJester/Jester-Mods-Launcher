<div align="center">
  <img src="app/src/main/res/drawable/menu_icon.png" alt="Jester Mods emblem" width="132">

  # Jester Mods Launcher

  **Transparency source for the official signed Android game-mod launcher.**

  [![Android](https://img.shields.io/badge/platform-Android-7B2CBF?style=for-the-badge&logo=android&logoColor=white)](#compatibility) [![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-5A189A?style=for-the-badge&logo=kotlin&logoColor=white)](#technology) [![Flavors](https://img.shields.io/badge/flavors-Root_%7C_Non--root-3C096C?style=for-the-badge)](#execution-flavors) [![Source Available](https://img.shields.io/badge/source-available-240046?style=for-the-badge)](SOURCE_AVAILABLE.md)

  [![YouTube](https://img.shields.io/badge/YouTube-JesterMODS-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://youtube.com/@jestermods3.0) [![Ko-fi](https://img.shields.io/badge/Ko--fi-Buy_me_a_coffee-FF5E5B?style=flat-square&logo=kofi&logoColor=white)](https://ko-fi.com/jestermods) [![Security](https://img.shields.io/badge/security-private_advisories-6f42c1?style=flat-square&logo=github)](https://github.com/BenigJester/Jester-Mods-Launcher/security/advisories/new)

  [Downloads](https://github.com/BenigJester/Jester-Mods-Launcher/releases) · [Overview](#overview) · [Features](#features) · [Authenticity](#verify-an-official-apk) · [Build](#build-from-source) · [Security](#security-model) · [Privacy](#privacy-and-permissions)
</div>

---

> [!IMPORTANT]
> This is a **source-available transparency repository**, not an open-source distribution grant. Review [SOURCE_AVAILABLE.md](SOURCE_AVAILABLE.md) before copying, redistributing, rebranding, or publishing modified code or binaries.

## Overview

Jester Mods Launcher provides a single library for discovering supported games, installing verified modules, applying the appropriate Root or Non-root execution path, launching configured games, and managing updates.

This repository exists so users and security researchers can inspect the Android client's trust boundaries: network access, signed metadata, module integrity, launcher updates, device-bound access, and guarded launch authorization.

| | Details |
|---|---|
| **Publisher** | [JesterMODS](https://youtube.com/@jestermods3.0) |
| **Application ID** | Root: `com.moodtools.hub.root` · Non-root: `com.moodtools.hub.nonroot` |
| **Android target** | API 35 |
| **Root ABI** | `arm64-v8a` |
| **Non-root ABIs** | `arm64-v8a`, `armeabi-v7a` |
| **UI** | Kotlin + Jetpack Compose |
| **Native runtime** | C++ / JNI via CMake |
| **Build toolchain** | Gradle, JDK 17, Android SDK/NDK |

## Features

### Launcher experience

- [x] Unified game library with installed-state and compatibility detection
- [x] Browseable signed module catalog
- [x] Game, launcher, and module update workflows
- [x] Per-module changelog and launcher release history
- [x] Verified direct downloads and Google Play handoff where configured
- [x] Batch updates for installed modules
- [x] Repair and removal flows with explicit user confirmation
- [x] First-run language selection and localized launcher content
- [x] Smart cleanup for cached download artifacts
- [x] Per-game diagnostics with copy, export, sharing, and clear controls
- [x] BlackBox startup/crash reports and suspected-stall notices; Root crash reports

### 4.7.1 source update

- Fixes WebView profile ownership leaks during BlackBox startup retries.
- Checks Android activity-start command results in Root mode.
- Prevents incompatible companion game releases from being offered for download.
- Improves installer outcomes, direct-patch setup errors and BlackBox startup diagnostics.

**Signing-key change:** the original signing key was lost. Users must uninstall
the previous launcher before installing 4.7.1; uninstalling removes its local
settings and data. Package names remain unchanged.

Download the signed [4.7.1 release](https://github.com/BenigJester/Jester-Mods-Launcher/releases/tag/v4.7.1).
Both editions use build **471**. Game add-ons are published separately.

### 4.7.0 source update

- Supports 30-day launcher-only access keys for $5, with paid add-ons sold separately.
- Separates Linkvertise and access-key unlock options into themed cards with an OR divider.
- Adds a Ko-fi purchase button and product-aware access-key activation results.
- Improves key-entry keyboard behavior and large-text layouts, with translations for the new options.
- Purchased keys can be claimed through receipt-email verification without transaction IDs.
  Email verification and delivery are provided by the service; backend source is not included here.

Download the signed [4.7.0 release](https://github.com/BenigJester/Jester-Mods-Launcher/releases/tag/v4.7.0).
Both editions use build **470**. Game add-ons are published separately.

### 4.6.5 source update

- Requests the storage permission needed for OBB backup and installation on
  Android 12 and 12L, while keeping the backup-before-uninstall safeguard.
- Identifies recognized missing SDK classes in login failure reports without
  including arbitrary error messages or account data.
- Records BlackBox launch-dispatch failures that previously appeared only as
  launch-confirmation timeouts. These reports do not establish a game fix.

Download the signed [4.6.5 release](https://github.com/BenigJester/Jester-Mods-Launcher/releases/tag/v4.6.5).
Game add-ons are updated separately; this source update does not bundle games or
announce untested Google login support for additional games.

### 4.5.0 source update

- Adds Google account support through the separately installed ReVanced GmsCore
  companion for supported Non-root direct-patch games. Set up the account in the
  companion, then update the game's patch from Library. Support is controlled by
  the game's signed add-on; it is not available for every game or Google feature.
- Reduces false stalled-launch notices from background process restarts and fixes
  patch preparation after uninstalling the original game.
- Adds a bounded WebView profile-ownership safeguard for overlapping BlackBox
  processes without clearing existing browser data. Confirmation on the affected
  Samsung device is still pending.
- Improves Root launch reports and identifies failed download checks more clearly.
  Better reporting does not mean every reported failure is fixed.

### 4.4.0 source update

- Adds diagnostics for supported direct-patch games and identity shells alongside BlackBox
  session reports and Root crash reports. Existing patches must be reapplied and shells updated.
- Adds a themed, localized [Diagnostic Tutorial](https://youtube.com/shorts/Isl_ffWYpa4)
  button to diagnostic history, review notices, and installer diagnostics.
- Adds OBB expansion-file support for supported downloads and BlackBox launches.
- Improves BlackBox startup compatibility, Facebook callback routing, resume reliability,
  and module lifetime handling; avoids automatically replaying an unconfirmed resume.
- Expands startup, process-exit, ANR, resource, and menu-window evidence without treating
  an activity resume or window attachment as proof that gameplay is ready.
- Prefills GitHub reports with key details; saving and attaching the full report is optional.

Reports stay on the device unless shared. Review them before submitting a public issue.
Game-session history remains until manually cleared; diagnostic storage grows until cleared.
Diagnostics do not automatically identify a faulty hook or prove that a game reached its menu.

### Integrity and access

| Layer | Protection |
|---|---|
| **Launcher identity** | Official Root and Non-root APKs share a published signing-certificate fingerprint. |
| **Update metadata** | Launcher releases, catalogs, manifests, and module files are checked against signed metadata. |
| **Module delivery** | Protected downloads require fresh proof plus hardware-backed Android key attestation. |
| **Download integrity** | Artifacts are accepted only after their signed identity and expected digest are verified. |
| **Direct launch** | Patched games require a fresh package-bound, time-bound, nonce-bearing launch ticket. |
| **Release packaging** | Production builds fail closed unless the external keystore matches the configured trusted fingerprint. |

> [!NOTE]
> Production game modules, native targets, service code, signing keys, credentials, offsets, dumps, and operational material are intentionally excluded. The repository includes a neutral [`modules/com.example.module/`](modules/com.example.module/) template for architecture review.

## Execution flavors

| Flavor | Architecture | Runtime path | Intended environment |
|---|---|---|---|
| **Root** | `arm64-v8a` | Root execution bridge and native injector runtime | Rooted Android devices |
| **Non-root** | `arm64-v8a`, `armeabi-v7a` | Guarded compatibility, identity-shell, or supported direct-patch path | Devices without root access |

> [!WARNING]
> Some Non-root package-replacement flows change the game's signer. Android may erase the original app's local data during the first signer-changing replacement. Read each in-app confirmation before continuing.

## Verify an official APK

Download the official APKs from [GitHub Releases](https://github.com/BenigJester/Jester-Mods-Launcher/releases) or the [launcher download page](https://jester.moodtools.workers.dev/game/jester-mods-launcher).

Root and Non-root APKs starting with 4.7.1 use this signing-certificate SHA-256 fingerprint:

```text
D50BE0249EDBCD41095081BC08A2120F01BC99CF800BE29C2091C5EE51240745
```

Releases through 4.7.0 used
`AA65ABF5EB089BFD92E3138A9BFA0D6BA8E0F875FF0B26E295AF656D67CCDA29`.
The original signing key was lost. Package names remain unchanged, so users
must uninstall the old launcher before installing a release signed with the
replacement key. Uninstalling removes the launcher's local settings and data.

Verify a downloaded APK with Android SDK Build Tools:

```powershell
apksigner verify --verbose --print-certs .\Jester-Moods-Root.apk
Get-FileHash .\Jester-Moods-Root.apk -Algorithm SHA256
```

Use the Non-root filename when verifying that APK.

> [!CAUTION]
> Do not install an APK if its signer differs from the fingerprint above. The signing fingerprint proves publisher identity; also compare the APK's file hash with the SHA-256 published for that specific release and flavor.

<details>
<summary><strong>Why are locally built APKs different?</strong></summary>

Debug APKs use a local debug certificate. They are intentionally unable to use the protected production module channel, even when compiled from this repository. The official private signing key is never included here.

</details>

## Security model

```mermaid
flowchart LR
    A[Official launcher APK] --> B[Verify release signer]
    B --> C[Create non-exportable Android Keystore proof key]
    C --> D[Fresh nonce + hardware key attestation]
    D --> E{Authorization service}
    E -->|Approved| F[Short-lived path-scoped capability]
    F --> G[Signed metadata and verified module delivery]
    E -->|Rejected| H[Fail closed]
    G --> I[Package-bound launch ticket]
    I --> J[Authorized game launch]
```

The service binds access to the official package, release signer, device proof key, and access grant. Software-only attestation, revoked chains, mismatched packages or signers, stale capabilities, missing proofs, and replayed nonces are rejected.

> [!NOTE]
> These controls protect server delivery and make unauthorized direct launching harder; they do not claim unbreakable DRM on a device fully controlled by its owner. See the complete [security policy](SECURITY.md).

<details>
<summary><strong>Direct-patch authorization boundary</strong></summary>

The launcher creates a separate non-exportable key for guarded direct launches. A patched game receives only the public key and loads its module after verifying a fresh ticket bound to the target package, time window, and nonce. Publishing the verifier does not disclose either private key.

</details>

<details>
<summary><strong>Public source versus production service</strong></summary>

| Publicly reviewable | Kept private |
|---|---|
| Launcher UI and client trust logic | Production signing keys |
| Catalog and update verification | Authorization-service source |
| Root / Non-root execution bridges | Operational credentials |
| Module integrity checks | Production game modules and payloads |
| Neutral module template | Reverse-engineering work material |

A fork has a different signer and cannot receive protected production payloads from the service.

</details>

## Build from source

### Requirements

- JDK 17 or newer
- Android SDK Platform 35
- Android NDK
- CMake 3.22.1
- Ninja
- PowerShell on Windows

Build both debug flavors:

```powershell
.\gradlew.bat :app:assembleRootDebug :app:assembleNonrootDebug --no-daemon
```

The APKs are written below `app\build\outputs\apk\`. Debug builds are locally signed and cannot use the production module channel.

Production-only Root external-controller methods are excluded from this snapshot. The Root injection path remains available for review.

### Operator and test helpers

Run the interactive project manager:

```powershell
.\standalone-tools.cmd
```

Or use the direct build/install/device-test helper:

```powershell
.\test_helper.cmd
```

See [`scripts/README.md`](scripts/README.md) for embedded local-test modules, allowlisted private builds, guided device checks, and focused compatibility verification.

> [!WARNING]
> Production packaging requires an external release keystore and its matching trusted certificate fingerprint. The Gradle configuration refuses to create a production package when the required identity is absent or mismatched.

<details>
<summary><strong>Repository layout</strong></summary>

```text
.
├── app/
│   └── src/
│       ├── main/        # Shared Compose UI, catalog, updates, and trust logic
│       ├── root/        # Root execution bridge and runtime
│       └── nonroot/     # Non-root compatibility and guarded patch manager
├── identity-shell-template/
├── modules/
│   └── com.example.module/
├── scripts/             # Build, test, export, and verification helpers
├── third_party/         # Vendored components with separate license notices
├── build.gradle
├── settings.gradle
└── standalone-tools.cmd
```

</details>

## Technology

| Area | Stack |
|---|---|
| **Application** | Kotlin 2.0.21, Java 17 |
| **Interface** | Jetpack Compose + Material 3 |
| **State and async work** | Android Lifecycle + Kotlin Coroutines |
| **Native layer** | C++, JNI, CMake, Ninja |
| **APK verification** | Android `apksig` |
| **Build** | Android Gradle Plugin 9.0.1 |
| **Testing** | JUnit, AndroidX Test, Espresso, Compose UI Test |

## Compatibility

| Requirement | Root | Non-root |
|---|---:|---:|
| Android device | Required | Required |
| Root access | Required | Not required |
| `arm64-v8a` | Supported | Supported |
| `armeabi-v7a` | Not packaged | Supported |
| Official production service from a local build | Not available | Not available |

Compatibility also depends on each catalog module's declared package, version, ABI, and execution method.

## Privacy and permissions

The launcher does not require a conventional username/password account. It uses network access for signed metadata, access verification, updates, and protected module delivery.

| Permission / data | Purpose |
|---|---|
| Internet | Catalog, access, changelog, update, and module delivery |
| Package visibility | Discover supported installed games and launcher activities |
| Package installation | Install confirmed launcher, game, or supported patched-package updates |
| Package deletion | Complete explicit Non-root replacement and migration flows |
| Android Keystore proof | Bind protected access and launch authorization to an installation |
| Local app storage | Cache leases, catalogs, downloads, module artifacts, and library state |

Private proof keys remain non-exportable in Android Keystore. Game save files are not uploaded as part of the access or module-delivery protocol. Review the complete [privacy and data inventory](PRIVACY.md).

## Troubleshooting

<details>
<summary><strong>A local build cannot download production modules</strong></summary>

This is expected. A locally compiled APK has a different signing identity, and the production service accepts only the official package and release signer with valid device-bound proof.

</details>

<details>
<summary><strong>Gradle cannot find the SDK or NDK</strong></summary>

Install Android SDK Platform 35, the Android NDK, CMake 3.22.1, and Ninja through Android Studio's SDK Manager. Ensure your machine-local `local.properties` points to the Android SDK; it is intentionally excluded from Git.

</details>

<details>
<summary><strong>The wrong APK replaced my installed launcher</strong></summary>

Debug packages use an application ID suffix so they can sit beside production builds. Confirm the selected flavor and build type before installing, then verify its package and signer with `apksigner`.

</details>

<details>
<summary><strong>I found a security issue</strong></summary>

Open a [private GitHub Security Advisory](https://github.com/BenigJester/Jester-Mods-Launcher/security/advisories/new). Include the affected flavor, version/build, APK and signer hashes, affected component, reproduction steps, and expected versus observed behavior. Remove credentials, private payloads, identifiers, and user data.

</details>

## Project documents

| Document | Purpose |
|---|---|
| [Security policy](SECURITY.md) | Supported release, authenticity, threat boundaries, and private reporting |
| [Privacy notice](PRIVACY.md) | Service data, local storage, and reporting hygiene |
| [Source-available notice](SOURCE_AVAILABLE.md) | Rights, restrictions, and excluded production material |
| [Third-party notices](THIRD_PARTY_NOTICES.md) | Attribution and dependency license references |
| [Operator scripts](scripts/README.md) | Build, packaging, embedded-test, and device-test workflows |

## Reporting concerns

Use a private GitHub Security Advisory for vulnerabilities. For authenticity concerns, include the APK SHA-256, signer fingerprint, download URL, launcher flavor, and version/build. Never post active digital keys, recovery identifiers, device identifiers, certificate chains, private module payloads, or unreleased module details in a public issue.

## Credits

Created and maintained by **[JesterMODS](https://youtube.com/@jestermods3.0)**.

Enjoying the project? [Buy JesterMODS a coffee on Ko-fi](https://ko-fi.com/jestermods).

Third-party components remain governed by their own licenses. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [`THIRD_PARTY_LICENSES/`](THIRD_PARTY_LICENSES/).

<div align="center">

  [![Watch JesterMODS on YouTube](https://img.shields.io/badge/Watch_JesterMODS_on_YouTube-FF0000?style=for-the-badge&logo=youtube&logoColor=white)](https://youtube.com/@jestermods3.0) [![Support JesterMODS on Ko-fi](https://img.shields.io/badge/Support_JesterMODS_on_Ko--fi-FF5E5B?style=for-the-badge&logo=kofi&logoColor=white)](https://ko-fi.com/jestermods)

  <sub>Official binaries are identified by their release signing certificate—not by filename, mirror, or visual appearance.</sub>
</div>
