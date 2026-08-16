package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.LocalDateTime

/**
 * Ends predictions that will never finish.
 *
 * A prediction row is written `queued` before its job is handed to Redis, and moved to `running`
 * while the model works. Nothing reconciles either state. If the job is lost — production Redis is
 * RDB-only, so a crash drops up to a minute of writes — or the consumer dies mid-run, the row stays
 * non-terminal for ever and the dashboard shows a spinner that never resolves. Six such rows
 * existed when this was written, the oldest 22 days old.
 *
 * The reaper marks them `failed` rather than re-queueing them, and that is the deliberate choice:
 *
 *  * A 22-day-old request is not work anybody still wants done. Completing it would surprise
 *    somebody with an answer to a question they have forgotten asking.
 *  * Re-queueing a job that is in fact still on the queue duplicates the model call, and the
 *    reaper cannot tell the two cases apart from the row alone.
 *  * A job that fails because its input is bad would be re-queued for ever. "Failed, here is why"
 *    is a state a person can act on; a silent retry loop is not.
 *
 * Marking failed is also what makes the row honest: it was abandoned, and the UI has one terminal
 * state to render instead of a spinner with no end.
 */
@Component
class StrandedPredictionReaper(
    private val predictions: FarmerPredictionRepositoryPort,
    @Value("\${ml.stranded-after-minutes:15}") private val strandedAfterMinutes: Long
) {
    private val logger = LoggerFactory.getLogger(StrandedPredictionReaper::class.java)

    /**
     * Every ten minutes. The threshold is fifteen, against an ML call whose own time limit is 30
     * seconds (`resilience4j.timelimiter.fastapi-ml.timeout-duration`) — thirty times the longest
     * a healthy prediction can take, so a live job is never reaped mid-flight. Keyed on
     * `updated_at`, so a consumer that is actively touching a row keeps pushing it out of range.
     */
    @Scheduled(fixedDelayString = "\${ml.stranded-sweep-ms:600000}")
    fun reap() {
        runBlocking {
            runCatching {
                // Across every tenant: the reaper cannot know which tenants have stranded rows
                // without reading first. V40 added the platform-scope arm to this table's policy —
                // without it this statement matches nothing and reports zero for ever.
                TenantContext.withPlatformScope {
                    val cutoff = LocalDateTime.now().minusMinutes(strandedAfterMinutes)
                    val reaped = predictions.failStranded(cutoff, REASON)
                    if (reaped > 0) {
                        logger.warn(
                            "Reaped {} prediction(s) stranded before {} — the queue lost them or a consumer died mid-run",
                            reaped, cutoff
                        )
                    }
                }
            }.onFailure { logger.error("Stranded-prediction sweep failed: ${it.message}", it) }
        }
    }

    private companion object {
        /** Lands in error_message, so the row says what happened rather than just that it stopped. */
        const val REASON = "Abandoned: no result was recorded before the stranded-prediction timeout"
    }
}
