package com.jermey.seal.core.loglist

import com.jermey.seal.core.logging.log
import com.jermey.seal.core.model.LogId
import com.jermey.seal.core.model.LogOperator
import com.jermey.seal.core.model.LogServer
import com.jermey.seal.core.model.LogState
import com.jermey.seal.core.model.TemporalInterval
import kotlin.time.Instant
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Maps parsed log list DTOs to domain models.
 */
internal object LogListMapper {
    /**
     * Map a parsed [LogListDto] to a list of [LogOperator]s with their [LogServer]s.
     */
    @OptIn(ExperimentalEncodingApi::class)
    internal fun mapToOperators(
        dto: LogListDto,
        debugLogger: ((message: String) -> Unit)? = null,
    ): List<LogOperator> {
        return dto.operators.mapNotNull { operatorDto ->
            val servers = mutableListOf<LogServer>()

            // Map regular logs
            for (log in operatorDto.logs) {
                mapLogDto(log, operatorDto.name, debugLogger)?.let { servers.add(it) }
            }

            // Map tiled logs
            for (tiledLog in operatorDto.tiledLogs) {
                mapTiledLogDto(tiledLog, operatorDto.name, debugLogger)?.let { servers.add(it) }
            }

            debugLogger.log { "Operator '${operatorDto.name}' -> ${servers.size} log servers" }
            LogOperator(name = operatorDto.name, logs = servers)
        }
    }

    /**
     * Convenience: map to a flat list of all [LogServer]s.
     */
    internal fun mapToLogServers(
        dto: LogListDto,
        debugLogger: ((message: String) -> Unit)? = null,
    ): List<LogServer> {
        val servers = mapToOperators(dto, debugLogger).flatMap { it.logs }
        debugLogger.log { "LogListMapper mapped ${dto.operators.size} operators -> ${servers.size} log servers" }
        return servers
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun mapLogDto(
        log: LogDto,
        operatorName: String,
        debugLogger: ((message: String) -> Unit)?,
    ): LogServer? {
        return try {
            val keyBytes = Base64.decode(log.key)
            val logIdBytes = Base64.decode(log.logId)
            LogServer(
                logId = LogId(logIdBytes),
                publicKey = keyBytes,
                operator = operatorName,
                url = log.url ?: "",
                state = mapState(log.state),
                temporalInterval = mapTemporalInterval(log.temporalInterval),
            )
        } catch (e: Exception) {
            debugLogger.log { "Failed to map log '${log.description}': ${e.message}" }
            null
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun mapTiledLogDto(
        log: TiledLogDto,
        operatorName: String,
        debugLogger: ((message: String) -> Unit)?,
    ): LogServer? {
        return try {
            val keyBytes = Base64.decode(log.key)
            val logIdBytes = Base64.decode(log.logId)
            LogServer(
                logId = LogId(logIdBytes),
                publicKey = keyBytes,
                operator = operatorName,
                url = log.url ?: "",
                state = mapState(log.state),
                temporalInterval = mapTemporalInterval(log.temporalInterval),
            )
        } catch (e: Exception) {
            debugLogger.log { "Failed to map tiled log '${log.description}': ${e.message}" }
            null
        }
    }

    private fun mapState(dto: LogStateDto?): LogState {
        if (dto == null) return LogState.PENDING
        return when {
            dto.usable != null -> LogState.USABLE
            dto.qualified != null -> LogState.QUALIFIED
            dto.readOnly != null -> LogState.READ_ONLY
            dto.retired != null -> LogState.RETIRED
            dto.rejected != null -> LogState.REJECTED
            dto.pending != null -> LogState.PENDING
            else -> LogState.PENDING
        }
    }

    private fun mapTemporalInterval(dto: TemporalIntervalDto?): TemporalInterval? {
        if (dto == null) return null
        return try {
            TemporalInterval(
                startInclusive = Instant.parse(dto.startInclusive ?: return null),
                endExclusive = Instant.parse(dto.endExclusive ?: return null),
            )
        } catch (_: Exception) {
            null
        }
    }
}
