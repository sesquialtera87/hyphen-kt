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
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages user-defined dynamic hyphenation exceptions at runtime.
 * * This manager provides thread-safe in-memory caching and persistent storage
 * using standard Java [Properties] backed by UTF-8 encoded files. It isolates
 * user-customized rules from static pre-compiled dictionaries.
 *
 * All exceptions within a language group are automatically maintained in
 * alphabetical order to facilitate efficient binary search lookups.
 * * @author Mattia Marelli
 */
object UserExceptionManager {

    /**
     * Internal thread-safe cache mapping language codes to their respective exception lists.
     */
    private val runtimeCache = ConcurrentHashMap<String, CopyOnWriteArrayList<HyphenationException>>()

    private var config: ExceptionManagerConfig? = null
    private var targetFile: File? = null

    /**
     * Configures the manager with the provided settings and immediately
     * attempts to load existing exceptions from disk.
     *
     * @param configuration The configuration properties to apply.
     */
    @Synchronized
    fun configure(configuration: ExceptionManagerConfig) {
        this.config = configuration
        this.targetFile = File(configuration.storageDirectory, configuration.fileName)
        loadSettings()
    }

    /**
     * Clears all in-memory hyphenation exceptions across all languages.
     */
    fun clearInMemory() {
        runtimeCache.clear()
    }

    /**
     * Clears all in-memory hyphenation exceptions registered for a specific language.
     *
     * @param language The targeted hyphenation language whose runtime exceptions should be removed.
     */
    fun clearFor(language: HyphenationLanguage) {
        runtimeCache.remove(language.code)
    }

    /**
     * Retrieves the unmodifiable list of exceptions registered for a given language.
     *
     * @param language The targeted hyphenation language.
     * @return A list of [HyphenationException] objects, or an empty list if none exist.
     */
    fun getExceptionsFor(language: HyphenationLanguage): List<HyphenationException> {
        return runtimeCache[language.code]?.toList() ?: emptyList()
    }

    /**
     * Adds a list of pre-structured exceptions to the specified language,
     * ensuring thread-safety and alphabetical sorting.
     *
     * @param language The targeted hyphenation language.
     * @param exceptions The list of exceptions to add.
     */
    fun addExceptions(language: HyphenationLanguage, exceptions: List<HyphenationException>) {
        if (exceptions.isEmpty()) return

        runtimeCache.compute(language.code) { _, currentList ->
            val uniqueExceptions = LinkedHashMap<String, HyphenationException>()

            currentList?.forEach { uniqueExceptions[it.word] = it }
            exceptions.forEach { uniqueExceptions[it.word] = it }

            val sortedList = uniqueExceptions.values.sortedBy { it.word }
            CopyOnWriteArrayList(sortedList)
        }

        if (config?.autoSave == true) {
            saveSettings()
        }
    }

    /**
     * Parses and adds a collection of raw hyphen-delimited strings (e.g., `["al-le-gro", "to-to"]`).
     * Non-delimited strings are automatically filtered out.
     *
     * @param language The targeted hyphenation language.
     * @param exceptions A collection of raw strings containing hyphens.
     */
    fun addExceptions(language: HyphenationLanguage, exceptions: Collection<String>) {
        val cleanExceptions = exceptions
            .filter { it.contains('-') }
            .map { createException(it) }

        addExceptions(language, cleanExceptions)
    }

    /**
     * Adds a single exception from a raw hyphen-delimited string if it does not already exist.
     *
     * @param language The targeted hyphenation language.
     * @param rawWordWithHyphens The raw string containing hyphens (e.g., `"uni-ver-sity"`).
     * @return `true` if the exception was successfully added; `false` if it was a duplicate or invalid.
     */
    fun addException(language: HyphenationLanguage, rawWordWithHyphens: String): Boolean {
        if (!rawWordWithHyphens.contains('-')) return false

        val exception = createException(rawWordWithHyphens)
        var added = false

        runtimeCache.compute(language.code) { _, currentList ->
            val list = currentList ?: CopyOnWriteArrayList()
            if (list.any { it.word == exception.word }) {
                list
            } else {
                val newList = list.toMutableList()
                newList.add(exception)
                newList.sortBy { it.word }
                added = true
                CopyOnWriteArrayList(newList)
            }
        }

        if (added && config?.autoSave == true) {
            saveSettings()
        }
        return added
    }

    /**
     * Removes an exception based on its clean (unhyphenated) string representation.
     *
     * @param language The targeted hyphenation language.
     * @param cleanWord The clean word to be removed (case-insensitive).
     * @return `true` if the exception was found and removed; `false` otherwise.
     */
    fun removeException(language: HyphenationLanguage, cleanWord: String): Boolean {
        var removed = false

        runtimeCache.computeIfPresent(language.code) { _, currentList ->
            val newList = currentList.toMutableList()
            val hasRemoved = newList.removeIf { it.word.equals(cleanWord, ignoreCase = true) }
            if (hasRemoved) {
                removed = true
                CopyOnWriteArrayList(newList)
            } else {
                currentList
            }
        }

        if (removed && config?.autoSave == true) {
            saveSettings()
        }
        return removed
    }

    /**
     * Explicitly triggers a synchronized save of all current memory exceptions to the disk.
     */
    fun save() {
        saveSettings()
    }

    /**
     * Loads user exceptions from the storage file into the runtime cache.
     * Uses transient maps during parsing to eliminate thread contention and O(N^2) complexity overheads.
     */
    private fun loadSettings() {
        val file = targetFile ?: return
        if (!file.exists()) return

        try {
            runtimeCache.clear()
            val props = Properties()

            Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8).use { reader ->
                props.load(reader)

                val tempMap = mutableMapOf<String, MutableList<HyphenationException>>()

                props.forEach { (key, value) ->
                    val keyStr = key.toString()
                    val dotIdx = keyStr.indexOf('.')
                    if (dotIdx > 0) {
                        val lang = keyStr.substring(0, dotIdx)
                        tempMap.computeIfAbsent(lang) { mutableListOf() }
                            .add(createException(value.toString()))
                    }
                }

                tempMap.forEach { (lang, list) ->
                    list.sortBy { it.word }
                    runtimeCache[lang] = CopyOnWriteArrayList(list)
                }
            }
        } catch (e: IOException) {
            Logger.error(e, "Failed to load user exceptions from standalone unit: ${file.absolutePath}") // NON-NLS
        }
    }

    /**
     * Serializes all runtime exceptions into a structured properties layout and flushes it to disk.
     */
    @Synchronized
    private fun saveSettings() {
        val file = targetFile ?: return
        val directory = config?.storageDirectory ?: return

        try {
            if (!directory.exists()) {
                directory.mkdirs()
            }

            val props = Properties()

            for ((lang, exceptions) in runtimeCache) {
                exceptions.forEachIndexed { index, exception ->
                    props.setProperty("$lang.$index", rebuildRawWord(exception))
                }
            }

            Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8).use { writer ->
                props.store(writer, "Hyphenation Library Standalone User Exceptions") // NON-NLS
            }
        } catch (e: IOException) {
            Logger.error(e, "Failed to save user exceptions to standalone unit: ${file.absolutePath}") // NON-NLS
        }
    }

    /**
     * Reconstructs the raw hyphenated string from a [HyphenationException] model using reverse-order insertion.
     *
     * @param exc The hyphenation exception instance.
     * @return The original hyphen-delimited string (e.g., `"al-le-gro"`).
     */
    private fun rebuildRawWord(exc: HyphenationException): String {
        val sb = StringBuilder(exc.word)

        for (i in exc.locations.indices.reversed()) {
            val offset = exc.locations[i].toInt()

            if (offset <= sb.length) {
                sb.insert(offset, '-')
            }
        }
        return sb.toString()
    }

    /**
     * Converts a raw hyphenated string into a [HyphenationException] data structure containing TeX-compliant binary offsets.
     *
     * @param word The raw string containing hyphens.
     * @return A newly mapped [HyphenationException] instance.
     * @throws IllegalArgumentException If the input string is blank.
     */
    internal fun createException(word: String): HyphenationException {
        if (word.isBlank()) {
            throw IllegalArgumentException("Word cannot be empty")
        }

        val tempBuffer = ByteArray(16)
        var locIdx = 0
        var charIdx = 0

        while (charIdx < word.length) {
            if (word[charIdx] == '-') {
                tempBuffer[locIdx++] = (charIdx - locIdx + 1).toByte()
            }
            charIdx++
        }

        return HyphenationException(
            word.replace("-", ""),
            tempBuffer.copyOf(locIdx)
        )
    }

    /**
     * Configuration options for the user exceptions storage provider.
     *
     * @property storageDirectory The directory where the properties configuration file will be stored.
     * @property fileName The name of the properties file. Defaults to `"user-exceptions.properties"`.
     * @property autoSave If `true`, modifications immediately trigger an automatic write-to-disk operation.
     */
    data class ExceptionManagerConfig(
        val storageDirectory: File,
        val fileName: String = "user-exceptions.properties", // NON-NLS
        val autoSave: Boolean = true
    )
}