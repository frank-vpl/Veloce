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

`build.sh` downloads the pinned Hiddify core library into
`app/libs/hiddify-core.aar`, then
runs the Kotlin unit tests and assembles the APK.

Useful variants:

```bash
bash build.sh --native-only   # core library only, no APK
```

## Tests

```bash
gradle :app:testDebugUnitTest
```

See [Testing](Testing.md) for the full checklist and device matrix.

## CI and the core cache

GitHub Actions (`.github/workflows/android.yml`) builds, tests, signs
and — on request — publishes releases. CI caches `hiddify-core.aar` with a key based on the pinned
Hiddify core version:

- Core unchanged → the cached AAR is reused and only the app builds.
- A new pinned Hiddify core version → the cache is invalidated
  and the new core library is downloaded.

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
