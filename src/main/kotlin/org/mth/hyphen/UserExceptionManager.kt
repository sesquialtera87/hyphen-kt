/*
 * MIT License
 *
 * Copyright (c) 2026 Mattia Marelli
 *
 * Permission is hereby granted, free of charge, to any person obtaining
 * a copy of this software and associated documentation files (the "Software"),
 * to deal in the Software without restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
 * and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 * IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
 * ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE
 * OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package org.mth.hyphen

import org.tinylog.Logger
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages user-defined hyphenation exceptions at runtime.
 *
 * Exceptions are kept per language in immutable maps (lower-cased word → exception) that are replaced
 * atomically on every change, so lookups from [Hyphenator] are lock-free $O(1)$ and never copy.
 * Persistence uses a UTF-8 [Properties] file written atomically.
 *
 * Words are case-insensitive: `"Allegro"` and `"allegro"` are the same exception.
 *
 * @author Mattia Marelli
 */
object UserExceptionManager {

    /**
     * Language code → (lower-cased word → exception). The inner maps are never mutated after publication.
     */
    private val runtimeCache = ConcurrentHashMap<String, Map<String, HyphenationException>>()

    @Volatile
    private var config: ExceptionManagerConfig? = null

    @Volatile
    private var targetFile: File? = null

    /**
     * Configures the manager and loads existing exceptions from disk, replacing those in memory.
     */
    @Synchronized
    fun configure(configuration: ExceptionManagerConfig) {
        this.config = configuration
        this.targetFile = File(configuration.storageDirectory, configuration.fileName)
        loadSettings()
    }

    /**
     * Clears all in-memory exceptions for every language (and saves, if auto-save is enabled).
     */
    fun clearInMemory() {
        runtimeCache.clear()
        autoSave()
    }

    /**
     * Clears all exceptions registered for [language] (and saves, if auto-save is enabled).
     */
    fun clearFor(language: HyphenationLanguage) {
        if (runtimeCache.remove(language.code) != null) autoSave()
    }

    /**
     * Returns the exceptions registered for [language], sorted by word.
     */
    fun getExceptionsFor(language: HyphenationLanguage): List<HyphenationException> {
        return runtimeCache[language.code]?.values?.sortedBy { it.word } ?: emptyList()
    }

    /**
     * Looks up an exception. [key] must be lower-cased with [hyphenationKey].
     */
    internal fun find(language: HyphenationLanguage, key: String): HyphenationException? {
        return runtimeCache[language.code]?.get(key)
    }

    /**
     * Adds or replaces the given exceptions for [language].
     */
    fun addExceptions(language: HyphenationLanguage, exceptions: List<HyphenationException>) {
        if (exceptions.isEmpty()) return

        runtimeCache.compute(language.code) { _, current ->
            val map = if (current == null) HashMap() else HashMap(current)
            for (exc in exceptions) {
                // Normalize in case the caller built the exception by hand
                val normalized = if (exc.word == hyphenationKey(exc.word)) exc
                else HyphenationException(hyphenationKey(exc.word), exc.locations)
                map[normalized.word] = normalized
            }
            Collections.unmodifiableMap(map)
        }

        autoSave()
    }

    /**
     * Parses and adds or replaces raw hyphen-delimited words (e.g. `["al-le-gro", "to-to"]`).
     * A word without hyphens forbids any break in that word. Invalid entries are logged and skipped.
     */
    fun addExceptions(language: HyphenationLanguage, exceptions: Collection<String>) {
        addExceptions(language, exceptions.mapNotNull(::parseOrNull))
    }

    /**
     * Adds or replaces a single exception from a raw hyphen-delimited word (e.g. `"uni-ver-si-ty"`).
     *
     * @return `true` if the stored exceptions changed; `false` if an identical exception already existed
     * or the input is invalid.
     */
    fun addException(language: HyphenationLanguage, rawWordWithHyphens: String): Boolean {
        val exception = parseOrNull(rawWordWithHyphens) ?: return false
        var changed = false

        runtimeCache.compute(language.code) { _, current ->
            if (current?.get(exception.word) == exception) {
                current
            } else {
                changed = true
                val map = if (current == null) HashMap() else HashMap(current)
                map[exception.word] = exception
                Collections.unmodifiableMap(map)
            }
        }

        if (changed) autoSave()
        return changed
    }

    /**
     * Removes the exception for [cleanWord] (case-insensitive).
     *
     * @return `true` if an exception was found and removed.
     */
    fun removeException(language: HyphenationLanguage, cleanWord: String): Boolean {
        val key = hyphenationKey(cleanWord.replace("-", ""))
        var removed = false

        runtimeCache.computeIfPresent(language.code) { _, current ->
            if (key !in current) {
                current
            } else {
                removed = true
                val map = HashMap(current)
                map.remove(key)
                if (map.isEmpty()) null else Collections.unmodifiableMap(map)
            }
        }

        if (removed) autoSave()
        return removed
    }

    /**
     * Explicitly saves all in-memory exceptions to disk.
     */
    fun save() {
        saveSettings()
    }

    private fun autoSave() {
        if (config?.autoSave == true) saveSettings()
    }

    private fun parseOrNull(raw: String): HyphenationException? {
        return try {
            HyphenationException.parse(raw)
        } catch (e: IllegalArgumentException) {
            Logger.warn { "Invalid user exception ignored: ${e.message}" } // NON-NLS
            null
        }
    }

    /**
     * Loads exceptions from the storage file. The in-memory state is replaced only if the file is read successfully.
     */
    @Synchronized
    private fun loadSettings() {
        val file = targetFile ?: return
        if (!file.exists()) return

        try {
            val props = Properties()
            Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8).use { props.load(it) }

            val loaded = HashMap<String, HashMap<String, HyphenationException>>()

            for (key in props.stringPropertyNames()) {
                // Key format "<code>.<index>": split on the LAST dot so codes may contain dots
                val dotIdx = key.lastIndexOf('.')
                if (dotIdx <= 0) continue

                val exc = parseOrNull(props.getProperty(key)) ?: continue
                loaded.getOrPut(key.substring(0, dotIdx)) { HashMap() }[exc.word] = exc
            }

            runtimeCache.clear()
            loaded.forEach { (lang, map) -> runtimeCache[lang] = Collections.unmodifiableMap(map) }
        } catch (e: IOException) {
            Logger.error(e, "Failed to load user exceptions from ${file.absolutePath}") // NON-NLS
        }
    }

    /**
     * Writes all exceptions to disk through a temporary file and an atomic move, so a crash never leaves
     * a truncated file behind.
     */
    @Synchronized
    private fun saveSettings() {
        val file = targetFile ?: return
        val directory = config?.storageDirectory ?: return

        try {
            Files.createDirectories(directory.toPath())

            val props = Properties()
            for ((lang, exceptions) in runtimeCache) {
                exceptions.values.sortedBy { it.word }.forEachIndexed { index, exception ->
                    props.setProperty("$lang.$index", exception.toRawString())
                }
            }

            val tmp = Files.createTempFile(directory.toPath(), file.name, ".tmp")
            try {
                Files.newBufferedWriter(tmp, StandardCharsets.UTF_8).use { writer ->
                    props.store(writer, "Hyphenation Library Standalone User Exceptions") // NON-NLS
                }
                try {
                    Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                    Files.move(tmp, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                Files.deleteIfExists(tmp)
            }
        } catch (e: IOException) {
            Logger.error(e, "Failed to save user exceptions to ${file.absolutePath}") // NON-NLS
        }
    }

    /**
     * Configuration options for the user exceptions storage provider.
     *
     * @property storageDirectory The directory where the properties file will be stored.
     * @property fileName The name of the properties file. Defaults to `"user-exceptions.properties"`.
     * @property autoSave If `true`, every modification is immediately written to disk.
     */
    data class ExceptionManagerConfig(
        val storageDirectory: File,
        val fileName: String = "user-exceptions.properties", // NON-NLS
        val autoSave: Boolean = true
    )
}
