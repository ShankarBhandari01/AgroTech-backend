package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.ViewLogDeduper
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.redisson.api.RBucketReactive
import org.redisson.api.RedissonClient
import org.redisson.api.RedissonReactiveClient
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import java.time.Duration

/**
 * Suppression of repeat views, and — more importantly — what must NOT be suppressed.
 *
 * The window collapses a burst of clicks into one row. The risk is a key built from too little:
 * drop a component and views start disappearing that nobody asked to disappear, which surfaces as
 * "the audit trail sometimes misses things" and is close to unfalsifiable in production. Each of
 * the last three tests fails if one component is missing from the key.
 */
class ViewLogDeduperTest {

    private val buckets = mutableMapOf<String, Boolean>()
    private val reactive = mockk<RedissonReactiveClient>()
    private val client = mockk<RedissonClient>()

    private val deduper: ViewLogDeduper

    init {
        every { client.reactive() } returns reactive
        // A stand-in for Redis: setIfAbsent returns true the first time a key is seen and false
        // afterwards, which is the only property of the real thing this class depends on.
        every { reactive.getBucket<String>(any<String>()) } answers {
            val key = firstArg<String>()
            mockk<RBucketReactive<String>> {
                every { setIfAbsent(any<String>(), any<Duration>()) } answers {
                    Mono.just(buckets.putIfAbsent(key, true) == null)
                }
            }
        }
        deduper = ViewLogDeduper(client)
    }

    private val tenantA = "tenant-a"
    private val userA = "11111111-1111-1111-1111-111111111111"
    private val record = "farmers/7830aa3f-257e-44bf-a195-9b349366ea4d"

    @Test
    fun `the first view in the window is recorded`() = runTest {
        assertThat(deduper.shouldRecord(tenantA, userA, record)).isTrue()
    }

    @Test
    fun `a repeat view of the same record by the same person is suppressed`() = runTest {
        deduper.shouldRecord(tenantA, userA, record)

        assertThat(deduper.shouldRecord(tenantA, userA, record)).isFalse()
    }

    @Test
    fun `the same person viewing a different record is still recorded`() = runTest {
        deduper.shouldRecord(tenantA, userA, record)

        val other = "farmers/99999999-9999-9999-9999-999999999999"
        assertThat(deduper.shouldRecord(tenantA, userA, other)).isTrue()
    }

    @Test
    fun `a different person viewing the same record is still recorded`() = runTest {
        deduper.shouldRecord(tenantA, userA, record)

        val userB = "22222222-2222-2222-2222-222222222222"
        assertThat(deduper.shouldRecord(tenantA, userB, record)).isTrue()
    }

    /**
     * Ids are UUIDs today, so this cannot collide in practice — but that is a property of the id
     * format, not one anything enforces, and every other piece of per-tenant Redis state in this
     * codebase is namespaced by tenant on principle. If an entity key ever became a slug or a
     * per-tenant sequence, an unprefixed key would silently suppress one tenant's views because
     * another tenant looked at a record with the same identifier.
     */
    @Test
    fun `the same identifiers under a different tenant are still recorded`() = runTest {
        deduper.shouldRecord(tenantA, userA, record)

        assertThat(deduper.shouldRecord("tenant-b", userA, record)).isTrue()
    }

    /**
     * Fails open. A duplicate row is a smaller loss than a missing one: the audit trail should
     * degrade toward keeping too much rather than silently keeping nothing when Redis is away.
     */
    @Test
    fun `a Redis failure records the view rather than dropping it`() = runTest {
        every { reactive.getBucket<String>(any<String>()) } throws IllegalStateException("redis down")

        assertThat(deduper.shouldRecord(tenantA, userA, record)).isTrue()
    }
}
