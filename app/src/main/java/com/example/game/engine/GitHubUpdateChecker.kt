package com.example.game.engine

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "prerelease") val prerelease: Boolean = false,
    @Json(name = "published_at") val publishedAt: String? = null
)

data class GitHubReleaseInfo(
    val tagName: String,
    val displayVersion: String,
    val releaseTitle: String,
    val htmlUrl: String,
    val notesSummary: String,
    val isPrerelease: Boolean
)

sealed interface UpdateCheckResult {
    data class UpdateAvailable(
        val currentVersion: String,
        val release: GitHubReleaseInfo
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersion: String,
        val latestVersion: String?
    ) : UpdateCheckResult

    data object Unavailable : UpdateCheckResult
}

/**
 * Checks GitHub Releases for `NovaCraftKotlin/NovaCraft` against the installed version.
 * Uses pure-Kotlin semantic version parsing & Moshi JSON adapters so all version
 * comparison and payload parsing logic is deterministic and unit-testable on JVM.
 */
object GitHubUpdateChecker {
    const val GITHUB_OWNER = "NovaCraftKotlin"
    const val GITHUB_REPO = "NovaCraft"
    const val REPO_SLUG = "$GITHUB_OWNER/$GITHUB_REPO"
    const val RELEASES_FALLBACK_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_LIST_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=5"

    private const val CACHE_TTL_MS = 5 * 60 * 1000L
    private val VERSION_REGEX = Regex("""(\d+(?:\.\d+)+)""")
    private val SINGLE_NUMBER_REGEX = Regex("""(?:^|[vVrR.\-_\s])(\d+)(?:$|[.\-_\s])""")
    private val PART_REGEX = Regex("""(?i)(?:part|p)[-_\s.]*(\d+)""")

    private val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    private val releaseAdapter by lazy {
        moshi.adapter(GitHubReleaseDto::class.java)
    }

    private val releaseListAdapter by lazy {
        val listType = Types.newParameterizedType(List::class.java, GitHubReleaseDto::class.java)
        moshi.adapter<List<GitHubReleaseDto>>(listType)
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val checkMutex = Mutex()
    @Volatile
    private var cachedVersionKey: String? = null
    @Volatile
    private var cachedResult: UpdateCheckResult? = null
    @Volatile
    private var cachedAtMs: Long = 0L

    /**
     * Checks GitHub Releases off the main thread. Returns cached results within [CACHE_TTL_MS]
     * unless [forceRefresh] is true. Never throws on offline or rate-limited devices.
     */
    suspend fun checkForUpdate(
        currentVersion: String,
        forceRefresh: Boolean = false
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanCurrent = normalizeDisplayVersion(currentVersion)
        val now = System.currentTimeMillis()
        val cached = cachedResult
        if (!forceRefresh &&
            cached != null &&
            cachedVersionKey == cleanCurrent &&
            (now - cachedAtMs) < CACHE_TTL_MS
        ) {
            return@withContext cached
        }

        checkMutex.withLock {
            val nowLocked = System.currentTimeMillis()
            val cachedLocked = cachedResult
            if (!forceRefresh &&
                cachedLocked != null &&
                cachedVersionKey == cleanCurrent &&
                (nowLocked - cachedAtMs) < CACHE_TTL_MS
            ) {
                return@withContext cachedLocked
            }

            val fetched = fetchLatestReleaseFromNetwork(cleanCurrent)
            val evaluation = evaluateRelease(cleanCurrent, fetched)
            // Cache definitive online results (and brief failure backoff so menu doesn't spam GitHub)
            cachedVersionKey = cleanCurrent
            cachedResult = evaluation
            cachedAtMs = System.currentTimeMillis()
            evaluation
        }
    }

    internal fun evaluateRelease(
        currentVersion: String,
        release: GitHubReleaseInfo?
    ): UpdateCheckResult {
        if (release == null) return UpdateCheckResult.Unavailable
        val cleanCurrent = normalizeDisplayVersion(currentVersion)
        val candidateRaw = if (extractVersionSegments(release.tagName).isNotEmpty()) {
            release.tagName
        } else {
            release.releaseTitle
        }
        return if (isRemoteNewer(cleanCurrent, candidateRaw)) {
            UpdateCheckResult.UpdateAvailable(currentVersion = cleanCurrent, release = release)
        } else {
            UpdateCheckResult.UpToDate(
                currentVersion = cleanCurrent,
                latestVersion = release.displayVersion
            )
        }
    }

    private fun fetchLatestReleaseFromNetwork(currentVersion: String): GitHubReleaseInfo? {
        val userAgent = "NovaCraft-Android/$currentVersion"
        val latestRequest = Request.Builder()
            .url(LATEST_RELEASE_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", userAgent)
            .get()
            .build()

        val latestResponse = try {
            httpClient.newCall(latestRequest).execute()
        } catch (_: Throwable) {
            return null
        }

        latestResponse.use { resp ->
            if (resp.isSuccessful) {
                val bodyStr = resp.body?.string().orEmpty()
                val parsed = parseLatestReleaseJson(bodyStr)
                if (parsed != null) return parsed
            } else if (resp.code != 404) {
                return null
            }
        }

        // Fallback to releases list if /releases/latest returned 404 (e.g. prerelease-only repo)
        val listRequest = Request.Builder()
            .url(RELEASES_LIST_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", userAgent)
            .get()
            .build()

        return try {
            httpClient.newCall(listRequest).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                parseReleasesListJson(resp.body?.string().orEmpty())
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun parseLatestReleaseJson(json: String): GitHubReleaseInfo? {
        if (json.isBlank()) return null
        return try {
            val dto = releaseAdapter.fromJson(json) ?: return null
            if (dto.draft) return null
            dtoToReleaseInfo(dto)
        } catch (_: Throwable) {
            null
        }
    }

    fun parseReleasesListJson(json: String): GitHubReleaseInfo? {
        if (json.isBlank()) return null
        return try {
            val list = releaseListAdapter.fromJson(json).orEmpty()
            val candidate = list.firstOrNull { !it.draft && !it.prerelease }
                ?: list.firstOrNull { !it.draft }
                ?: return null
            dtoToReleaseInfo(candidate)
        } catch (_: Throwable) {
            null
        }
    }

    private fun dtoToReleaseInfo(dto: GitHubReleaseDto): GitHubReleaseInfo? {
        val rawTag = dto.tagName?.trim().orEmpty()
        val rawName = dto.name?.trim().orEmpty()
        if (rawTag.isEmpty() && rawName.isEmpty()) return null

        val primaryVersionSource = if (extractVersionSegments(rawTag).isNotEmpty()) rawTag else rawName
        val displayVer = normalizeDisplayVersion(
            if (primaryVersionSource.isNotEmpty()) primaryVersionSource else rawTag.ifEmpty { rawName }
        )
        val title = rawName.ifEmpty { rawTag }
        val safeUrl = sanitizeReleaseUrl(dto.htmlUrl)
        val notes = summarizeNotes(dto.body)

        return GitHubReleaseInfo(
            tagName = rawTag.ifEmpty { displayVer },
            displayVersion = displayVer,
            releaseTitle = title,
            htmlUrl = safeUrl,
            notesSummary = notes,
            isPrerelease = dto.prerelease
        )
    }

    fun sanitizeReleaseUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        val allowedPrefix = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
        return if (trimmed.startsWith(allowedPrefix, ignoreCase = true)) {
            trimmed
        } else {
            RELEASES_FALLBACK_URL
        }
    }

    fun normalizeDisplayVersion(raw: String): String {
        val segments = extractVersionSegments(raw)
        if (segments.isNotEmpty()) {
            val core = segments.joinToString(".")
            val part = extractPartNumber(raw)
            return if (part != null && raw.contains("part", ignoreCase = true)) {
                "$core-part$part"
            } else {
                core
            }
        }
        return raw.trim().removePrefix("v").removePrefix("V").ifEmpty { "0.0.0" }
    }

    /**
     * Extracts numeric semantic segments from strings like:
     * "v1.1.6", "1.2", "NovaCraft 1.1.6-beta", "release-1.1.5.2".
     */
    fun extractVersionSegments(raw: String): List<Int> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val multi = VERSION_REGEX.find(trimmed)
        if (multi != null) {
            return multi.groupValues[1]
                .split('.')
                .mapNotNull { it.toIntOrNull() }
        }
        val single = SINGLE_NUMBER_REGEX.find(trimmed)
        if (single != null) {
            val value = single.groupValues[1].toIntOrNull()
            if (value != null) return listOf(value)
        }
        return emptyList()
    }

    private fun extractPartNumber(raw: String): Int? {
        val match = PART_REGEX.find(raw) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    /**
     * Returns true iff [remoteVersion] represents a strictly newer version than [currentVersion].
     */
    fun isRemoteNewer(currentVersion: String, remoteVersion: String): Boolean {
        val cur = extractVersionSegments(currentVersion)
        val rem = extractVersionSegments(remoteVersion)
        if (cur.isEmpty() || rem.isEmpty()) return false

        val maxLen = maxOf(cur.size, rem.size)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val r = rem.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }

        // Core segments are identical; only treat a "part" suffix as newer if both specify a part number
        val curPart = extractPartNumber(currentVersion)
        val remPart = extractPartNumber(remoteVersion)
        if (curPart != null && remPart != null) {
            return remPart > curPart
        }
        return false
    }

    internal fun summarizeNotes(body: String?, maxChars: Int = 260): String {
        if (body.isNullOrBlank()) return ""
        val cleaned = body
            .lineSequence()
            .map { line ->
                line.trim()
                    .removePrefix("###")
                    .removePrefix("##")
                    .removePrefix("#")
                    .replace("**", "")
                    .replace("__", "")
                    .trim()
            }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        return if (cleaned.length <= maxChars) {
            cleaned
        } else {
            cleaned.take(maxChars - 3).trimEnd() + "..."
        }
    }
}
