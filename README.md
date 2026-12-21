# Secure Gallery (Native Android / Kotlin)

A high-performance native Android gallery app built with **Kotlin**, **Jetpack Compose**, **MediaStore**, **Room**, **Paging 3**, **Coil**, **Media3 (ExoPlayer)**, **WorkManager**, **Hilt**, **BiometricPrompt**, and **Google Tink (`StreamingAead` `AES256_GCM_HKDF_4KB`)** backed by the **Android Keystore**.

## Key Features

- **20,000+ Smooth Scrolling**: Room + Paging 3 (`LazyVerticalGrid`) with stable keys, content types, date section headers, and sized Coil thumbnails.
- **Accurate Date, Time & GPS**:
  - Strict read-only access — originals are never edited, re-saved, or compressed.
  - Handles Android 13+ granular media permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`), Android 14+ partial selection (`READ_MEDIA_VISUAL_USER_SELECTED`), and `ACCESS_MEDIA_LOCATION` (`MediaStore.setRequireOriginal`).
  - Date fallback chain: `DATE_TAKEN` → `EXIF DateTimeOriginal` → Filename (`IMG_`, `PXL_`, `VID-*-WA`, `Screenshot_`, epoch ms) → `DATE_MODIFIED`.
  - Background WorkManager batch scan caches EXIF dates and GPS coordinates in Room.
- **Hardware-Backed Encrypted Vault**:
  - Encrypts raw file bytes chunk-by-chunk with **Google Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`)** wrapped by Android Keystore — EXIF stays intact inside the encrypted blob, and multi-GB videos never load into RAM.
  - Binds `vaultId` as Associated Data (AAD) and verifies SHA-256 on both lock and restore.
  - Only deletes gallery originals via `MediaStore.createDeleteRequest()` (Android 11+) / `RecoverableSecurityException` (Android 10) *after* encryption & Room commit succeed. Cancelling rolls back cleanly.
  - **Zero plaintext on disk**: locked thumbnails decrypt in-memory via a custom Coil `Fetcher` (`diskCachePolicy(DISABLED)`), and locked videos play through a seekable Media3 `DataSource`.
  - `FLAG_SECURE` blocks screenshots and Recent-Apps previews across all vault screens, with automatic re-lock on app background (`ON_STOP`).
  - `BiometricPrompt` (fingerprint / face / device PIN fallback) required every time the vault opens.

## Opening & Building

1. Open `SecureGallery` in **Android Studio** (JDK 17, Android SDK 35).
2. Let Gradle sync using the version catalog in `gradle/libs.versions.toml` (Gradle `8.11.1`, AGP `8.9.1`, Kotlin `2.1.20`).
3. Run unit tests:
   - `./gradlew testDebugUnitTest` (or `gradlew.bat testDebugUnitTest` on Windows after syncing wrapper in Android Studio)
4. Install on an Android 10+ (API 29+) device or emulator:
   - `./gradlew installDebug`

> **Note:** On this machine, JDK and Android SDK were not pre-installed, so Gradle wrapper JAR / full compilation could not be executed locally. Opening the project in Android Studio will download/sync dependencies and run the build.

