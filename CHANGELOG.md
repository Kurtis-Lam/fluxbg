# Changelog

All notable changes to **fluxbg** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

GitHub Actions reads `VERSION.txt` and the matching `## [<version>]` section in this file when creating releases.

## [2.3.0] - 2026-12-28

### Added
- Automatic GitHub Releases update detection (`Updater.kt`) checking `Kurtis-Lam/fluxbg` on app resume.
- Non-cancelable update dialog showing version delta, APK size, release notes, live download progress bar, unknown-apps permission prompt, and browser fallback.
- Built-in APK install flow via `ApkFileProvider` (`REQUEST_INSTALL_PACKAGES`).
- Version footer and manual **Check for updates** button on the main library screen.
- `VERSION.txt`, `CHANGELOG.md`, and `AGENTS.md`, plus updated `.github/workflows/release.yml` driven by `VERSION.txt` and `CHANGELOG.md`.

## [2.2.0] - 2026-10-25

### Changed
- Previous signed APK release published via GitHub Actions.
