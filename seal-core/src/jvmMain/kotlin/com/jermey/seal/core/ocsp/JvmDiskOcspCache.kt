package com.jermey.seal.core.ocsp

import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.datetime.Instant

/**
 * Disk-based OCSP response cache for JVM Desktop.
 */
internal class JvmDiskOcspCache(
    cacheDir: File = File(System.getProperty("user.home"), ".seal/cache"),
    private val ttl: Duration,
    private val clock: Clock = Clock.System,
) : OcspCache {
    private val cacheDirectory = File(cacheDir, "ct-ocsp-cache")

    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? {
        return try {
            val derFile = File(cacheDirectory, "${key.certHash}.der")
            val metaFile = File(cacheDirectory, "${key.certHash}.meta")
            if (!derFile.exists() || !metaFile.exists()) return null

            val metaContent = metaFile.readText()
            val fetchedAt = Instant.parse(metaContent.trim())
            val age = clock.now() - fetchedAt
            if (age > ttl) {
                derFile.delete()
                metaFile.delete()
                return null
            }

            CachedOcspResponse(
                responseBytes = derFile.readBytes(),
                fetchedAt = fetchedAt,
            )
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) {
        try {
            cacheDirectory.mkdirs()
            File(cacheDirectory, "${key.certHash}.der").writeBytes(response.responseBytes)
            File(cacheDirectory, "${key.certHash}.meta").writeText(response.fetchedAt.toString())
        } catch (_: Exception) {
            // Silently ignore write errors — cache is best-effort.
        }
    }

    override suspend fun clear() {
        try {
            cacheDirectory.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
            // Silently ignore.
        }
    }
}
