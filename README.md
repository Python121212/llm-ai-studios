# LLM AI Studios

Android app for LLM AI Studios: a native chat UI (plain framework widgets,
no AndroidX, no WebView) plus the build and release pipeline around it.

- **App ID:** `com.llmaistudios.app`
- **Min / target SDK:** 21 / 34
- **Version:** 0.2.0 (versionCode 2)

## UI (0.2.0)

Everything is drawn with stock `android.widget` views, so the whole app is ~47 KB
and starts instantly.

- **App bar** — app name, subtitle, and a 44 dp "new chat" button.
- **Empty state** — greeting plus four suggestion chips; tapping one sends it
  immediately, so the first message costs a single tap.
- **Bubbles** — gradient bubbles for you (right), bordered surface bubbles for
  the assistant (left, with an avatar); 78 % max width, 15 sp text, 4 dp extra
  line spacing.
- **Typing indicator** — three dots animating while the reply is produced.
- **Composer** — grows from one to five lines, send button stays disabled and
  dimmed until there is something to send, and it is disabled while a reply is
  in flight.
- **Feedback** — light haptics on send/new chat, long-press any bubble to copy
  it (toast confirms), keyboard opening re-scrolls to the newest message.
- **Theming** — light and dark palettes via `values/` + `values-night/`; the
  system bars follow the palette and switch icon colour.
- **Accessibility** — Japanese labels, content descriptions on the icon buttons,
  ≥ 44 dp touch targets.

Replies are canned (`MockReplies.java`) so usability can be judged without a
backend; wiring a real API later touches only that class.

## Download

Signed APKs are published under **Releases** in this repository.

```bash
adb install -r llm-ai-studios-0.2.0-release.apk
```

> 0.2.0 is signed with a **new** release key (the 0.1.0 key only existed in a
> throwaway build sandbox). If you installed 0.1.0, uninstall it first —
> `adb uninstall com.llmaistudios.app` — then install 0.2.0.

Each release asset carries a `.sha256` checksum file.

## Layout

```
android/app/src/main/        app sources (standard Android layout)
  AndroidManifest.xml
  java/com/llmaistudios/app/ MainActivity.java, Ui.java, MockReplies.java
  res/layout/                activity_main, view_empty, view_chip, item_message, item_typing
  res/drawable/              bubbles, chips, avatar, send button, icons
  res/values{,-night}/       colours, strings, theme
dist/                        already-signed APKs published by CI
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

The `Android release APK` workflow then builds, signs and verifies the APK,
uploads it as a build artifact and attaches it (plus its checksum) to the
GitHub Release for that tag. Manual runs from the Actions tab behave the same.

### Where CI gets the signing key

1. **Repository secrets (authoritative).** If `ANDROID_KEYSTORE_BASE64` is set,
   CI signs the fresh build itself with the release key and publishes it.
2. **`dist/` fallback.** Until those secrets exist, CI cannot sign. It then
   re-verifies the pre-signed APK committed at
   `dist/llm-ai-studios-<version>-release.apk` and publishes that one, with a
   warning in the run summary.
3. **No signed APK for the version.** CI builds an unsigned APK as an artifact
   only and does not touch the Release.

So to cut a new signed release either add the secrets (option 1, recommended)
or drop a signed APK into `dist/` first (option 2). Delete old `dist/` files
once the secrets are in place — CI then stops depending on them.
