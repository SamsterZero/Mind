# Mind

An Android application built with Kotlin and Jetpack Compose.

## Tech Stack

- **Language:** Kotlin (`2.5.0`)
- **UI:** Jetpack Compose (Material 3, Compose BOM `2026.12.00`)
- **Navigation:** AndroidX Navigation Compose (`2.10.2`)
- **Editor:** Custom Kotlin/Compose SQL editor (in-house)
- **Build System:** Gradle Kotlin DSL (AGP `9.5.3`)
- **Target / Min SDK:** Android 37 (`compileSdk` 37.2, `minSdk` 37, `targetSdk` 37)
- **JVM Target:** Java 17

## Project Structure

```text
Mind/
├── .github/                  # CODEOWNERS, PR & issue templates
├── app/
│   ├── build.gradle.kts      # App module configuration & dependencies
│   └── src/main/             # AndroidManifest, resources, and app sources
├── gradle/
│   └── libs.versions.toml    # Version catalog
├── build.gradle.kts          # Top-level Gradle configuration
└── settings.gradle.kts       # Project settings and module includes
```

## Getting Started

### Prerequisites

- Android Studio (compatible with AGP `9.5.3` and JDK 17)
- Android SDK 37

### Build & Test

```bash
# Build debug APK
./gradlew assembleDebug

# Run unit tests
./gradlew testDebugUnitTest

# Run Android lint checks
./gradlew lintDebug
```

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

## Security

If you discover a security vulnerability, please see [SECURITY.md](SECURITY.md) for reporting instructions.
