# hyphen-kt

[![CI](https://github.com/sesquialtera87/hyphen-kt/actions/workflows/ci.yml/badge.svg)](https://github.com/sesquialtera87/hyphen-kt/actions/workflows/ci.yml)

Hyphenation for Kotlin and Java with the Liang algorithm used by TeX.

- Loads TeX hyphenation pattern files (`hyph-xx.tex` from [hyph-utf8](https://github.com/hyphenation/tex-hyphen)) and their plain-text versions (`.pat.txt`, `.hyp.txt`), as well as LibreOffice hyphenation dictionaries (`.dic`)
- Exceptions supplied by your application, with priority over the patterns
- Hyphenation of running text, with a configurable hyphenation sign
- Unicode-aware: text in decomposed form is normalized (NFC), offsets always refer to the original text, and a break never splits a character
- Immutable, thread-safe hyphenators; no global state
- No dependencies besides the Kotlin standard library; Java 17+

## Installation

The library is not published to Maven Central yet. You can use it through [JitPack](https://jitpack.io):

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>

<dependency>
    <groupId>com.github.sesquialtera87</groupId>
    <artifactId>hyphen-kt</artifactId>
    <version>v0.2.0</version>
</dependency>
```

or build it locally with `mvn install` and depend on `org.mth:hyphen-kt:0.2.0`.

See the [changelog](CHANGELOG.md) for what changed in each version.

## Usage

### Words

```kotlin
val italian = PatternLoader.loadTex(Path.of("hyph-it.tex"))
val hyphenator = Hyphenator.of(italian)

hyphenator.hyphenate("allegro")             // [al, le, gro]
hyphenator.hyphenate("Allegro", "-")        // "Al-le-gro"
hyphenator.hyphenationPoints("allegro")     // [2, 4]
```

The minimum number of characters before and after a break is read from the pattern file and can be overridden:

```kotlin
val latin = PatternLoader.loadTex(Path.of("hyph-la-x-liturgic.tex"), leftMin = 1, rightMin = 1)

// or per hyphenator: the pattern trie is shared, so this is cheap
val lyrics = Hyphenator.builder(italian).minima(1, 1).build()
lyrics.hyphenate("amore")                   // [a, mo, re]
```

### Running text

`TextHyphenator` splits text into words, hyphenates them and inserts a hyphenation sign (a soft hyphen, U+00AD, by default):

```kotlin
val text = TextHyphenator(hyphenator, TextHyphenationOptions(hyphenationSign = "-"))
text.hyphenate("Dell'anima, un intervento socio-economico.")
// Del-l'a-ni-ma, un in-ter-ven-to so-cio-eco-no-mi-co.
```

- Elision is handled according to the patterns (`del-l'a-ni-ma` in Italian, `shouldn't` left alone in English)
- Parts of hyphenated compounds are hyphenated separately
- Numbers, identifiers (`snake_case`, `camelCase`), URLs and e-mail addresses are skipped
- Words that already contain soft hyphens keep exactly those break points, so hyphenating twice with the default sign changes nothing
- `tokenize()` and `breakOffsets()` give access to words, break points and offsets, e.g. to show them in an editor

See `TextHyphenationOptions` for all the options.

### Exceptions

Words with fixed break points are looked up first in the exceptions you inject, then in the `\hyphenation` list of the pattern file, and only then computed from the patterns. Words are matched case-insensitively.

```kotlin
val exceptions = InMemoryExceptions()
exceptions.add("Pa-le-stri-na")
exceptions.add("Bach")                      // no hyphens: never hyphenate this word

val hyphenator = Hyphenator.builder(italian)
    .exceptions(exceptions)
    .build()
```

Changes to the exceptions take effect immediately. Persistence is up to you: `toRawStrings()` and `addAll()` convert to and from the hyphen-delimited form (`"pa-le-stri-na"`).

`HyphenationExceptions` is a functional interface, so any lookup can be plugged in. It is called for every word and possibly from several threads, so it must be fast and thread-safe:

```kotlin
val hyphenator = Hyphenator.builder(italian)
    .exceptions { key -> myDictionary[key] }  // key: the lower-cased word
    .build()
```

### Java

```java
HyphenationData data = PatternLoader.loadTex(Path.of("hyph-it.tex"));
InMemoryExceptions exceptions = new InMemoryExceptions();
exceptions.add("Pa-le-stri-na");

Hyphenator hyphenator = Hyphenator.builder(data)
        .exceptions(exceptions)
        .build();

List<String> syllables = hyphenator.hyphenate("allegro");
String text = new TextHyphenator(hyphenator).hyphenate("L'amore muove il sole", "-");
```

## Pattern files

No patterns are bundled. The most complete collection is [hyph-utf8](https://github.com/hyphenation/tex-hyphen/tree/master/hyph-utf8/tex/generic/hyph-utf8/patterns/tex), also shipped with every TeX distribution.

The parser reads `\patterns{…}` and `\hyphenation{…}` blocks, `%` comments and the `^^xx` character notation, and takes the minima from the hyph-utf8 metadata header or from `\lefthyphenmin` / `\righthyphenmin`. Entries it cannot use are skipped and listed in `PatternLoader.parseTex(...).warnings`.

The plain-text files from the [`txt` directory](https://github.com/hyphenation/tex-hyphen/tree/master/hyph-utf8/tex/generic/hyph-utf8/patterns/txt) of hyph-utf8 work too: one pattern per line in `hyph-xx.pat.txt`, one exception per line in the optional `hyph-xx.hyp.txt`. They do not declare the minima, so pass them explicitly (the values are in the header of the corresponding `.tex` file):

```kotlin
val english = PatternLoader.loadTxt(
    Path.of("hyph-en-us.pat.txt"), Path.of("hyph-en-us.hyp.txt"),
    leftMin = 2, rightMin = 3,
)
```

LibreOffice hyphenation dictionaries (`hyph_xx_YY.dic`, also used by other libhyphen-based software) can be loaded too; the encoding and the minima are read from the file:

```kotlin
val english = PatternLoader.loadDic(Path.of("hyph_en_US.dic"))
```

Two libhyphen extensions are not supported and are reported in `PatternLoader.parseDic(...).warnings`: two-level hyphenation of compound words (`NEXTLEVEL`; only the second-level patterns are used, which lowers the quality of the German dictionary, so prefer hyph-utf8 for German) and non-standard hyphenation that changes letters (e.g. Hungarian `asz-szony`; those rules are skipped).

`PatternLoader.load(path)` picks the format from the file name (`.tex`, `.dic`, `.pat.txt` with its `.hyp.txt`, `.txt`), which is convenient when the files come from the user.

**Licensing.** Each pattern file or dictionary has its own license, often different from this library's (LPPL, MIT and others). If you distribute pattern files with your application, check the license stated in each file.

## License

[MIT](LICENSE)
