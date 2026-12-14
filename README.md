# Secure Authenticator for iPhone

A native SwiftUI two-factor authenticator (TOTP/HOTP) that keeps every secret on the device. It is the iOS companion to the Secure Authenticator Android app, with the same features and look, and the same encrypted backup format, so a backup made on one platform restores on the other.

## Features

- **Codes:** TOTP (RFC 6238) and HOTP (RFC 4226), SHA-1/SHA-256/SHA-512, 6–8 digits, 10–300 s periods, live countdown rings.
- **Adding accounts:** scan a QR code with the camera (torch supported), scan from a photo, or enter the setup key by hand. Duplicates are detected by secret or by name.
- **Organizing:** search, filters (favorites, time-based, counter-based), sort (custom order, A–Z, recent), favorites pinned to the top, custom icons and colours.
- **Copying:** tap a card to copy. The clipboard copy is device-only (no Universal Clipboard) and iOS removes it after the time you choose. Optional local "code expired" alert.
- **App lock:** 6-digit PIN with persistent exponential lockout, optional Face ID / Touch ID, lock on leaving the app or after inactivity, "hide codes until tapped", and a privacy cover in the app switcher.
- **Encrypted backup and restore:** `.sabackup` files protected by Argon2id + AES-256-GCM. You preview and pick accounts before importing, and duplicates are flagged.
- **Security score:** shows what to turn on next.
- **Themes:** dark, light and system.

## Security design

| What | How |
|---|---|
| Account secrets | AES-256-GCM, random 96-bit nonce, fixed AAD. The 256-bit key is a Keychain item (`WhenUnlockedThisDeviceOnly`: never synced, never in backups). |
| Account database | JSON in Application Support with `NSFileProtectionComplete` (encrypted by iOS while the phone is locked), excluded from iCloud and computer backups. It stores only encrypted secrets. |
| PIN | PBKDF2-HMAC-SHA256 (120,000 iterations, random salt), then HMAC-SHA256 with a random "pepper" key held in the Keychain. Constant-time comparison. After 5 wrong attempts the lockout is 30 s, doubling each time up to 1 h, and it persists across restarts. |
| Face ID / Touch ID | Not just a yes/no callback. A random token is stored in a Keychain item with `.biometryCurrentSet` access control, and unlocking must read it back through the Secure Enclave. Re-enrolling biometrics invalidates it, so the PIN is needed again. |
| Backups | Argon2id v1.3 (64 MiB, 3 passes) derives the key from your password, then AES-256-GCM encrypts the data. The whole header (format, version, KDF parameters, salt, nonce) is authenticated as associated data. Work factors in a file are bounds-checked before use. |
| Network | None. The app has no networking code, analytics, ads or crash reporting. |
| Reinstall | iOS keeps Keychain items after an app is deleted, so on the first launch of a fresh install the app erases its leftover Keychain items. |

Argon2 uses the official reference C implementation (`Packages/CArgon2`, CC0/Apache-2.0). HMAC, AES-GCM and SHA come from Apple CryptoKit, and PBKDF2 from CommonCrypto.

## Honest limitations

- **Screenshots and screen recording can't be blocked.** iOS gives apps no equivalent of Android's `FLAG_SECURE`. The app covers itself in the app switcher, and you can hide codes until tapped.
- **The IPA from CI is unsigned.** It has to be signed when you install it (see below). With a free Apple ID the signature expires after 7 days and must be renewed. A paid Apple Developer account ($99/year) gives one year.
- **Bulk-export QR codes aren't supported.** Google Authenticator's `otpauth-migration://` codes are rejected with a clear message. Add each account from its own QR code, or move accounts with a `.sabackup` backup.
- **Deleting the app deletes all accounts.** Make a backup first.
- **Tested in the simulator only.** The test suite runs in the iOS Simulator in CI. Camera scanning and Face ID were written against Apple's APIs but haven't been run on physical hardware by the author of this build.

## Install the IPA on your iPhone

1. Download `SecureAuthenticator-unsigned.ipa` from the latest successful **Actions** run (Artifacts), or from a Release.
2. Install **Sideloadly** (Windows/macOS) from sideloadly.io, plus iTunes and iCloud from Apple's website (not the Microsoft Store) on Windows.
3. Connect the iPhone by USB and trust the computer. Drag the IPA into Sideloadly, enter your Apple ID, and press **Start**.
4. On the iPhone, go to **Settings → General → VPN & Device Management**, tap your Apple ID and choose **Trust**.
5. iOS 16 or later also needs **Settings → Privacy & Security → Developer Mode** turned on, followed by a restart.

AltStore works the same way. With a free Apple ID, re-sign within 7 days. Your data stays as long as you refresh the app rather than delete it.

## Build from source (macOS)

```bash
brew install xcodegen
xcodegen generate
open SecureAuthenticator.xcodeproj
```

Run the tests:

```bash
xcodebuild test -project SecureAuthenticator.xcodeproj -scheme SecureAuthenticator -destination 'platform=iOS Simulator,name=iPhone 16'
```

The tests cover:

- RFC 4226/6238 vectors and RFC 4648 Base32.
- The otpauth parser, validation, PIN hashing and lockout, the auto-lock state machine, and the storage layer, which must never write a plaintext secret.
- Backup round trip, tamper detection, and the RFC 9106 Argon2id vector.
- `testRestoresAndroidBackup`, which decrypts a backup file produced by the Android app's own code (`SecureAuthenticatorTests/Fixtures/android-backup.sabackup`).

## Project layout

```
SecureAuthenticator/
  App/        App entry, AppModel (state / view-model)
  Core/       Models, Base32, HOTP/TOTP, otpauth parser, validator, duplicates
  Security/   Keychain, secret cipher, PIN manager, biometrics, auto-lock
  Storage/    Account repository (file-protected JSON, encrypted secrets)
  Backup/     Backup format, Argon2id/AES-GCM, export/restore service
  Scanner/    AVFoundation QR scanner + photo QR decoding
  UI/         Theme, components and screens
Packages/CArgon2/   Argon2 reference implementation (Swift package)
SecureAuthenticatorTests/
.github/workflows/build.yml   CI: tests + unsigned IPA
```

---

# Secure Authenticator for Windows (`desktop/`)

A native Windows desktop version built with Kotlin and Compose Multiplatform. It shares the
code generator, backup format and design with the Android app, so `.sabackup` files move freely
between Windows, Android and iPhone.

## Features
- 6- and 8-digit TOTP and HOTP codes (SHA-1, SHA-256, SHA-512), countdown rings, favorites, search, filters, sorting and custom order.
- Add accounts by **scanning a QR code shown anywhere on screen**, opening a QR image file, pasting an `otpauth://` link, or typing the key. Duplicates are detected.
- Encrypted backup and restore with a preview of what will be imported.
- Dark, light and system themes; security score with suggestions.

## Security design
- **Encrypted vault:** all accounts live in `%APPDATA%\SecureAuthenticator\vault.sav`, encrypted with AES-256-GCM.
  The key is derived from the master password with Argon2id (64 MiB, 3 passes) and only kept in memory while unlocked.
- Saves are atomic (write, flush, rename), and the previous version is kept as `vault.sav.previous`.
- Wrong passwords: 5 free attempts, then lockouts that double from 30 seconds up to 1 hour, surviving restarts.
- Auto-lock after inactivity and when minimized; Ctrl+L locks immediately. Locking wipes keys and codes from memory.
- Copied codes are excluded from Windows clipboard history (Win+V) and cloud clipboard sync, and are cleared after 30 seconds by default.
- Screen-capture protection: the window shows as blank in screenshots, recordings and screen sharing (Windows 10 version 2004 or later).
- No network access, no analytics, no telemetry.

## Honest limitations
- **A forgotten master password cannot be recovered.** Keep an encrypted backup.
- Anyone who copies `vault.sav` can try to guess the master password offline; Argon2id makes this slow, but a strong password is what really protects it.
- No Windows Hello unlock yet, and no webcam scanning (scan from the screen or an image instead).
- The installer is not code-signed, so Windows SmartScreen shows "Windows protected your PC" on first run: click **More info → Run anyway**.

## Install
Download the `SecureAuthenticator-Windows` artifact from the latest **Desktop (Windows) build & test** run in GitHub Actions and unzip it:
- `SecureAuthenticator-1.0.0.msi` — installer (per-user, no admin rights needed); adds Start-menu and desktop shortcuts.
- `SecureAuthenticator-1.0.0-setup.exe` — the same installer as an .exe.
- `SecureAuthenticator-1.0.0-portable.zip` — no install: unzip and run `Secure Authenticator.exe`.

## Build from source
Requires JDK 17 or later.
```bash
cd desktop
./gradlew test          # unit tests
./gradlew run           # start the app
./gradlew packageMsi    # Windows installer (run on Windows)
```
