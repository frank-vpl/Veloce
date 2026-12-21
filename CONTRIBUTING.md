# Contributing

Thanks for helping improve Veloce.

## Before you start

- Search existing issues first; open an issue for bugs and feature ideas.
- For security problems, contact the maintainer privately on Telegram
  [@h3dev](https://t.me/h3dev) instead of a public issue.

## Development setup

Requirements: JDK 17, Go 1.26, Android SDK platform 37, NDK r28c.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh          # core + tests + APK
bash build.sh --native-only   # Go core only
```

## Code style

- **Go**: `gofmt` formatting, English comments, small focused functions.
- **Kotlin**: ktfmt (kotlinlang style), English comments, Compose UI in
  `app/src/main/java/com/pira/veloce/`.
- Every source file starts with a one-line English header comment that
  says what the file does.
- Keep changes minimal and consistent with the existing pattern.

## Tests

```bash
go test ./core/internal/feed
gradle :app:testDebugUnitTest
```

CI runs the Go tests, Kotlin tests, builds, signs and (on request)
publishes split + universal APKs.

## Pull requests

- One topic per PR, with a clear title and description.
- Describe what changed and how you tested it.
- By contributing you agree your work is licensed under GPL-3.0.
