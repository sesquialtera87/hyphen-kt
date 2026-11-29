# Changelog

All notable changes to this project are documented in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.2.0] - 2026-11-29

### Added

- `PatternLoader`, a single entry point for all pattern formats: `loadTex`, `loadTxt`, `loadDic`, the matching
  `parse…` methods returning a `PatternFile` with its warnings, and `load`, which picks the format from the file name.
- Plain-text pattern files of hyph-utf8 (`hyph-xx.pat.txt` and, optionally, `hyph-xx.hyp.txt`), from a `Path`,
  `InputStream` or `Reader`. These files do not declare the minima, which default to 2.
- LibreOffice/libhyphen hyphenation dictionaries (`hyph_xx_YY.dic`), from a `Path`, `InputStream` or `ByteArray`,
  with the encoding and the minima read from the file. Two-level compound hyphenation (`NEXTLEVEL`) and
  non-standard hyphenation are not supported: only the second-level patterns are used, non-standard rules are
  skipped, and both are reported as warnings.

### Changed

- `TexPatternFile` is renamed `PatternFile`, since it is now returned for every format.
- Patterns that are identical after normalization (e.g. the `'` and `’` variants in the plain-text files, or Greek
  letters with oxia and with tonos) are kept once, so `HyphenationData.patternCount` counts distinct patterns.

### Deprecated

- `TexPatterns`, `TexPatternParser` and `TexPatternFile`: use `PatternLoader` and `PatternFile`. They still work
  (from Kotlin, `TexPatternFile` is an alias of `PatternFile`; Java code must use `PatternFile`) and will be removed
  in 1.0.

## [0.1.0] - 2026-11-28

First release, extracted from the hyphenation package of JLilyEditor.

### Added

- Liang (TeX) hyphenation with `Hyphenator`, configured through a builder: minima, injected exceptions, result cache.
  Instances are immutable and thread-safe; the pattern trie is built once per `HyphenationData` and shared.
- `TexPatterns` loads TeX hyphenation files (`hyph-xx.tex` from hyph-utf8) from a `Path`, `InputStream`, `Reader`
  or `String`. The parser handles comments, `^^` notation and the minima declared in the metadata header or with
  `\lefthyphenmin` / `\righthyphenmin`; skipped entries are reported in `TexPatternFile.warnings`.
- Injectable exceptions through the `HyphenationExceptions` functional interface, with the thread-safe
  `InMemoryExceptions` implementation. Injected exceptions take priority over the `\hyphenation` list of the file.
- `TextHyphenator` hyphenates running text with a configurable hyphenation sign: elision according to the patterns,
  compounds, skipped numbers, identifiers, URLs and e-mail addresses, existing soft hyphens kept.
- Unicode support: words, exceptions and patterns are normalized to NFC, break offsets always refer to the original
  text, and a break never splits a character (combining marks, surrogate pairs).
- Usable from Java; `Automatic-Module-Name` is `org.mth.hyphen`.

### Fixed

Compared with the code in JLilyEditor:

- The minima declared in the pattern data were ignored.
- Lower-casing depended on the default locale (e.g. Turkish) and could change the length of a word.
- Exceptions did not match capitalized words.
- Exceptions with leading, trailing or consecutive hyphens were accepted and produced empty syllables.

[Unreleased]: https://github.com/sesquialtera87/hyphen-kt/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/sesquialtera87/hyphen-kt/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/sesquialtera87/hyphen-kt/releases/tag/v0.1.0
