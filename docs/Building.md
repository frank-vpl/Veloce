# Building Veloce

[Documentation](README.md) · [Back to Veloce](../README.md) · [Veloce Core](../core/README.md)

## Requirements

| Tool | Version |
| --- | --- |
| JDK | 17 |
| Go | 1.26 |
| Android SDK | platform 37, build tools 36 |
| Android NDK | r28c (`28.2.13676358`) |

## Build from source

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

`build.sh` downloads the sing-box core and the Iran rule sets, runs the
Go tests, binds the core with gomobile into `app/libs/veloce.aar`, then
runs the Kotlin unit tests and assembles the APK.

Useful variants:

```bash
bash build.sh --native-only   # Go core only, no APK
WITH_NAIVE=1 bash build.sh    # include the Naive outbound (needs Cronet)
```

## Tests

```bash
go test ./core/internal/feed
gradle :app:testDebugUnitTest
```

See [Testing](Testing.md) for the full checklist and device matrix.

## CI and the core cache

GitHub Actions (`.github/workflows/android.yml`) builds, tests, signs
and — on request — publishes releases. The native core is the slow part,
so CI caches `veloce.aar` and the Iran rule sets with a key based on the
hash of `core/**` and `build.sh`:

- Core unchanged → the cached AAR is reused and only the app builds.
- Any change under `core/` or in `build.sh` → the cache is invalidated
  and the core is rebuilt and retested.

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
