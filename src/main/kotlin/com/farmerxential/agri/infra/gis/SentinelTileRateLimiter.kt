package com.farmerxential.agri.infra.gis

import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-user token-bucket rate limiter for Sentinel tile requests, bounding how many processing units
 * a single caller can spend. Sized so a normal globe interaction (one viewport is dozens of tiles,
 * plus panning) sails through the burst capacity, while sustained hammering is capped at the refill
 * rate. In-memory and per-instance — good enough for cost-protection; a distributed limiter (Redis)
 * would be the move only if this runs multi-instance behind a load balancer.
 */
@Component
class SentinelTileRateLimiter {

    private class Bucket(var tokens: Double, var lastRefillNanos: Long)

    private val buckets = ConcurrentHashMap<String, Bucket>()

    /** Returns true if a tile request for [key] (the caller's user id) is allowed right now. */
    fun tryAcquire(key: String): Boolean {
        val now = System.nanoTime()
        val bucket = buckets.computeIfAbsent(key) { Bucket(CAPACITY, now) }
        synchronized(bucket) {
            val elapsedSec = (now - bucket.lastRefillNanos) / 1_000_000_000.0
            bucket.tokens = (bucket.tokens + elapsedSec * REFILL_PER_SEC).coerceAtMost(CAPACITY)
            bucket.lastRefillNanos = now
            return if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0
                true
            } else {
                false
            }
        }
    }

    companion object {
        // Burst of a couple of full viewports, refilled at a steady pan-friendly rate.
        private const val CAPACITY = 240.0
        private const val REFILL_PER_SEC = 60.0
    }
}
