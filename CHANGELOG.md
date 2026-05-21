# Inheritance Lens Changelog

## [0.1.3] - 2026-05-21

### Fixed

- Deferred inherited-member editor refreshes and Code Vision collection while IntelliJ IDEA indexes are unavailable, preventing `IndexNotReadyException` crashes when toggling summary rows during dumb mode.

## [0.1.2] - 2026-05-20

### Fixed

- Anchored inherited-member summary rows to the declaration line for nested classes and records.
- Matched editor inlay filtering with Code Vision by skipping anonymous classes and type parameters.
- Excluded Java language root types by default to reduce noisy inherited rows from `Object`, `Record`, `Enum`, and `Annotation`.
- Prevented editor viewport jumps while typing by debouncing inherited-inlay refreshes and preserving scroll position during inlay rebuilds.
- Kept expanded ghost rows inside their own class or record body when PSI exposes synthetic members with null or generated ranges.

### Changed

- Migrates the old default `java.lang.Object` exclusion setting to the expanded default list while preserving custom exclusion lists.
- Lowers the supported IntelliJ IDEA baseline to 2024.2 and verifies compatibility from that baseline forward.

## [0.1.1] - 2026-05-18

### Added

- Initial Java-first Inheritance Lens implementation.
- Compact inherited-member summary inlays for Hybrid and Code Vision-only modes.
- Visible-by-default ghost rows for inherited Java members.
- Settings for display mode, member types, ancestry depth, row style, row limit, and exclusions.
- Collapsed Hybrid mode by default, with click-to-expand inherited summaries.
- Inherited text size and opacity settings.
- Explicit inherited color reset button in settings.
- Distinct ghost row styles: signature-only rows, muted source-label rows, and accent source-label rows.
- Collector tests for superclass, interface, override, shadowing, and ancestry-depth behavior.
- README, screenshot, and publishing documentation for the first Marketplace release.
