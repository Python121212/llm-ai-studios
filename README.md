# LLM AI Studios

Android app for LLM AI Studios. The first milestone ships a signed,
installable APK (currently a blank white launcher screen) plus the build and
release pipeline around it.

- **App ID:** `com.llmaistudios.app`
- **Min / target SDK:** 21 / 34
- **Version:** 0.1.0 (versionCode 1)

## Download

Signed APKs are published under **Releases** in this repository.

```bash
adb install -r llm-ai-studios-0.1.0-release.apk
```

Each release asset carries a `.sha256` checksum file.

## Layout

```
android/app/src/main/        app sources (standard Android layout)
  AndroidManifest.xml
  java/com/llmaistudios/app/MainActivity.java
  res/values/strings.xml
scripts/
  provision-tools.sh         downloads the pinned toolchain into .tools/
  build-apk.sh               build -> zipalign -> optional release signing
  zipalign.py                dependency-free zipalign replacement
  make-release-keystore.sh   creates the release key (once)
.github/workflows/android-release.yml
build/                       build output (git-ignored)
```

## Build locally

```bash
scripts/provision-tools.sh        # once: JDK, aapt2, d8, ecj, apksigner, android.jar
scripts/build-apk.sh              # build/llm-ai-studios-<version>-unsigned.apk
```

To produce a release-signed APK you need the release key:

```bash
scripts/make-release-keystore.sh  # once: creates .secrets/release.keystore + .secrets/release.env
source .secrets/release.env
scripts/build-apk.sh --sign       # build/llm-ai-studios-<version>-release.apk
```

Version overrides: `VERSION_CODE=2 VERSION_NAME=0.2.0 scripts/build-apk.sh --sign`.

### Toolchain notes

The build deliberately avoids Gradle and the Google SDK download servers, so it
runs in restricted environments. Everything is fetched from PyPI / npm into
`.tools/` and pinned by SHA-256 in `scripts/provision-tools.sh`:

| Tool | Version | Source |
| --- | --- | --- |
| java / keytool | Temurin JDK 25 | `jdk4py` wheel (PyPI) |
| aapt2 | 2.20 | `aaptjs3` (npm) |
| d8 (R8) | 8.2 | `@drxiaozhi/minapk` (npm) |
| ecj | 3.45 | `@drxiaozhi/minapk` (npm) |
| apksigner | — | `@drxiaozhi/minapk` (npm) |
| android.jar | API 34 stubs | `@drxiaozhi/minapk` (npm) |

The Linux x86_64 bundle is what CI and this sandbox use. When the app needs
AndroidX, Compose or a large dependency graph, migrating `android/` to a normal
Gradle project is the natural next step — the source layout already matches.

## Release signing

The app is signed with a dedicated release key:

- RSA 4096, `SHA256withRSA`, validity ~27 years
- alias `llm-ai-studios`, PKCS#12 keystore
- signed with APK Signature Scheme **v1 + v2 + v3**

The keystore and its passwords are **never committed**. Locally they live in
`.secrets/` (git-ignored); in CI they come from repository secrets:

| Secret | Contents |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | `base64 -w0 release.keystore` |
| `ANDROID_KEY_ALIAS` | `llm-ai-studios` |
| `ANDROID_KEYSTORE_PASSWORD` | store password |
| `ANDROID_KEY_PASSWORD` | key password (same as store for PKCS#12) |

> Keep a backup of the keystore. If it is lost, updates to this app can no
> longer be signed with the same identity, and installed copies cannot be
> upgraded in place.

## Releasing

```bash
git tag v0.1.0 && git push origin v0.1.0
```

The `Android release APK` workflow builds, signs, verifies, uploads the APK as a
build artifact and attaches it (plus its checksum) to the GitHub Release for
that tag. Manual runs from the Actions tab use the same signing key.
