# LifeVault for Android

LifeVault is an Android personal-organiser and private-vault project. This repository currently contains the first Android MVP shell and a local Android Keystore encryption primitive.

## Current milestone

- Native Android app using Kotlin and Jetpack Compose.
- Dark/light appearance switch.
- Dashboard entry points for Files, Passwords, Notes, Finance, Camera, Recorder, Calendar and Scanner.
- Initial AES-256-GCM encryption helper backed by Android Keystore.
- GitHub Actions workflow to build and publish a debug APK artifact.

## Build

The project uses Android Gradle Plugin 8.7.3, Kotlin 2.0.21 and Java 17. Run:

```bash
gradle assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

A GitHub Actions workflow runs on pushes to `main` and can also be started manually from the Actions tab.

## Security status

The encryption helper currently uses a device-bound Android Keystore key. It is an initial local encryption primitive, not a complete production vault. Cross-device key recovery, secure key wrapping, key rotation, biometric gating, encrypted backup/restore, and cloud synchronisation still need to be designed, implemented and tested.

Do not upload plaintext private files, passwords, database credentials, API secrets or encryption keys to this repository. Cloud storage must receive client-encrypted content only.

## Backend

The planned LifeVault API endpoint is:

`https://vsultapi.ncc-pcoy.org.ng/`

Backend integration has not yet been connected to this Android MVP.
