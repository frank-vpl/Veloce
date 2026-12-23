# Building Veloce

[Documentation](README.md) · [Back to Veloce](../README.md)

## Requirements

| Tool | Version |
| --- | --- |
| JDK | 17 |
| Android SDK | platform 37, build tools 36 |

## Build from source

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

`build.sh` downloads the pinned sing-box (Hiddify) core library into
`app/libs/hiddify-core.aar` and the pinned Aether core (v2.5.0) Android
binaries into `app/src/main/jniLibs/<abi>/libaether.so` via
`scripts/aether.sh` — each archive is verified against the SHA-256
published with the upstream release, and only the `aether` executable
is installed (arm64-v8a, armeabi-v7a, x86_64; there is no upstream
32-bit x86 binary, so Aether is disabled on x86). It then runs the
Kotlin unit tests and assembles the APK. Legacy native-library
packaging (`useLegacyPackaging`) extracts `libaether.so` at install
time so it stays executable.

Useful variants:

```bash
bash build.sh --native-only   # sing-box (Hiddify) and Aether cores only, no APK
```

## Tests

```bash
gradle :app:testDebugUnitTest
```

See [Testing](Testing.md) for the full checklist and device matrix.

## CI and the core cache

GitHub Actions (`.github/workflows/android.yml`) builds, tests, signs
and — on request — publishes releases. CI caches `hiddify-core.aar` and
the Aether `jniLibs` with keys based on the pinned core versions:

- Cores unchanged → the cached cores are reused and only the app builds.
- A new pinned sing-box (Hiddify) or Aether core version → that cache is
  invalidated and the new core is downloaded and SHA-256-verified.
- CI verifies every APK carries `libaether.so` for its ABI (all three
  in the universal APK, none in the x86 split).

## Signing and releases

Releases are signed in an isolated CI job with the repository secrets
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`
(PKCS12, v1+v2+v3 signatures, 16 KB page alignment). Each release ships
the universal APK plus split APKs per ABI, each with a SHA-256 checksum.

To create a signing keystore, run the **Keystore generator** workflow
(`.github/workflows/keystore.yml`) and fill in the form; it produces
JKS, PKCS12 and base64 outputs as a short-lived artifact. Keep the
keystore and its password backed up offline — losing them means users
cannot update over an existing install.

Dispatch the build workflow with `publish=true` and a version to create
a GitHub release. Record the changes in [CHANGELOG.md](../CHANGELOG.md).
