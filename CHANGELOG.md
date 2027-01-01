# Change Log
All notable changes to this project will be documented in this file. This change log follows the conventions of [keepachangelog.com](https://keepachangelog.com/).

## [Unreleased]
### Added
- Sökfönster för sparade objekt, inklusive arkiverade objekt.
- Flera bilder per objekt, med omslagsbild och bläddring i bildförhandsvisningen.
- Valfri visningsstatus, datum och tid samt arkivering av bostadsobjekt.
- Objektlistan visar besökta och kommande visningar och kan visa arkiverade objekt.

### Changed
- Kortare och mer kompakt instruktion i KALP-fliken.
- Förkortade och tydliggjorde README-beskrivningen av bolånekalkylen,
  KALP-kalkylen och den lokala databasen för bostadsobjekt.

## [0.1.1] - 2026-08-21
### Changed
- Documentation on how to make the widgets.

### Removed
- `make-widget-sync` - we're all async, all the time.

### Fixed
- Fixed widget maker to keep working when daylight savings switches over.

## 0.1.0 - 2026-08-21
### Added
- Files from the new template.
- Widget maker public API - `make-widget-sync`.

[Unreleased]: https://github.com/johandersson/svensk-bolanekalkylator/compare/0.1.1...HEAD
[0.1.1]: https://github.com/johandersson/svensk-bolanekalkylator/compare/0.1.0...0.1.1
