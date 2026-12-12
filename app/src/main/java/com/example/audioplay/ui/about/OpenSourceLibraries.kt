package com.example.audioplay.ui.about

import android.content.res.Resources
import androidx.compose.runtime.Immutable
import com.example.audioplay.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A library the app ships with, for About → Open source licenses. */
@Immutable
data class OpenSourceLibrary(
    val id: String,
    val name: String,
    val version: String?,
    /** Its developers, or else the organisation behind it; null when neither is known. */
    val author: String?,
    val website: String?,
    /** Where its source code is. */
    val source: String?,
    /** Where to fund it (GitHub Sponsors, Open Collective...), when it asks for funding. */
    val sponsor: String?,
    val licenses: List<OpenSourceLicense>,
)

/** A licence, with its full text when the app has it (so it shows offline). */
@Immutable
data class OpenSourceLicense(val name: String, val url: String?, val text: String?)

/**
 * Every library the app ships with, by name: res/raw/aboutlibraries.json,
 * which the AboutLibraries build plugin writes from the app's dependencies
 * at build time (see aboutLibraries in app/build.gradle.kts), libraries that
 * aren't dependencies (FFmpeg) included. Read off the main thread.
 */
suspend fun loadOpenSourceLibraries(resources: Resources): List<OpenSourceLibrary> = withContext(Dispatchers.IO) {
    val text = resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() }
    val file = json.decodeFromString<LibrariesFile>(text)
    file.libraries
        .map { entry ->
            OpenSourceLibrary(
                id = entry.uniqueId,
                name = entry.name,
                version = entry.artifactVersion?.takeIf { it.isNotBlank() },
                author = entry.developers.mapNotNull { it.name?.takeIf(String::isNotBlank) }
                    .takeIf { it.isNotEmpty() }?.joinToString(", ")
                    ?: entry.organization?.name?.takeIf { it.isNotBlank() },
                website = entry.website?.takeIf { it.isNotBlank() },
                source = entry.scm?.url?.takeIf { it.isNotBlank() },
                sponsor = entry.funding.firstNotNullOfOrNull { it.url?.takeIf(String::isNotBlank) },
                licenses = entry.licenses.mapNotNull { id ->
                    file.licenses[id]?.let { OpenSourceLicense(it.name, it.url?.takeIf(String::isNotBlank), it.content?.takeIf(String::isNotBlank)) }
                },
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

private val json = Json { ignoreUnknownKeys = true }

// The plugin's file, as far as the screen reads it.

@Serializable
private class LibrariesFile(val libraries: List<LibraryEntry>, val licenses: Map<String, LicenseEntry>)

@Serializable
private class LibraryEntry(
    val uniqueId: String,
    val name: String,
    val artifactVersion: String? = null,
    val website: String? = null,
    val developers: List<DeveloperEntry> = emptyList(),
    val organization: OrganizationEntry? = null,
    val scm: ScmEntry? = null,
    val licenses: List<String> = emptyList(),
    val funding: List<FundingEntry> = emptyList(),
)

@Serializable
private class DeveloperEntry(val name: String? = null)

@Serializable
private class OrganizationEntry(val name: String? = null)

@Serializable
private class ScmEntry(val url: String? = null)

@Serializable
private class FundingEntry(val url: String? = null)

@Serializable
private class LicenseEntry(val name: String, val url: String? = null, val content: String? = null)
