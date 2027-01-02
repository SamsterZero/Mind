# Contributing to Mind

Thank you for your interest in contributing to **Mind**!

## How to Contribute

1. **Fork the repository** and create a feature or fix branch from `main`:
   ```bash
   git checkout -b feat/your-feature-name
   ```
2. **Make your changes** following the project's Kotlin and Jetpack Compose conventions.
3. **Verify locally** before pushing:
   ```bash
   ./gradlew testDebugUnitTest :database:api:test :database:common:test :database:runtime:test :database:drivers:postgresql:test :database:drivers:mysql:test :database:drivers:mariadb:test :database:drivers:couchdb:test :database:drivers:clickhouse:test :database:drivers:redis:test :database:drivers:valkey:test :database:drivers:cassandra:test :database:drivers:scylladb:test :database:drivers:mongodb:test :editor:core:test :editor:language-api:test :editor:language-runtime:test
   ./gradlew lintDebug
   ```
4. **Open a Pull Request** targeting `main` and fill out the [Pull Request Template](.github/PULL_REQUEST_TEMPLATE.md).

## Code Style & Guidelines

- Follow standard [Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html).
- Prefer Jetpack Compose best practices (stateless composables where possible, unidirectional data flow, Material 3 components).
- Manage dependencies and versions centrally in `gradle/libs.versions.toml`.
- Keep commits focused and write clear, descriptive commit messages.

## Reporting Bugs & Requesting Features

Please use the issue templates in `.github/ISSUE_TEMPLATE/` when opening a new issue so maintainers have the context needed to help quickly.
