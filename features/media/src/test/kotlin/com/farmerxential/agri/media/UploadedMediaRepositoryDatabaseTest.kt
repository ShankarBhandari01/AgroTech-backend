package com.farmerxential.agri.media

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.media.data.entity.UploadedMediaEntity
import com.farmerxential.agri.modules.media.data.repository.UploadedMediaR2dbcRepository
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.repository.support.R2dbcRepositoryFactory
import java.time.LocalDateTime
import java.util.UUID

/**
 * The staging sweep against a real PostgreSQL. Two things here are invisible to a mocked test and
 * both end in lost data:
 *
 *  - `IN (:keys)` has to expand a Kotlin collection into a bind list. If it does not, no photo is
 *    ever retained and a saved draft's photos are deleted 24 hours later.
 *  - `retain_until IS NULL OR retain_until < now()` has to keep sweeping ordinary staging rows.
 *    Written as the comparison alone, NULL yields NULL rather than true, nothing is ever swept
 *    again, and orphaned uploads accumulate silently for ever.
 */
class UploadedMediaRepositoryDatabaseTest {

    private val repository: UploadedMediaR2dbcRepository by lazy {
        R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
            .getRepository(UploadedMediaR2dbcRepository::class.java)
    }

    private val tenant = UUID.randomUUID()
    private val twoDaysAgo: LocalDateTime = LocalDateTime.now().minusHours(48)
    private val cutoff: LocalDateTime = LocalDateTime.now().minusHours(24)

    @AfterEach
    fun cleanUp() = runBlocking<Unit> {
        MigrationTestSupport.r2dbcClient()
            .sql("DELETE FROM uploaded_media WHERE tenant_id = :tenant")
            .bind("tenant", tenant)
            .fetch().rowsUpdated().block()
        Unit
    }

    private suspend fun stage(
        key: String,
        promoted: Boolean = false,
        retainUntil: LocalDateTime? = null
    ): String {
        repository.save(
            UploadedMediaEntity(
                storageKey = key,
                tenantId = tenant,
                kind = "FARM_PHOTO",
                contentType = "image/jpeg",
                sizeBytes = 100,
                promoted = promoted,
                createdAt = twoDaysAgo,
                retainUntil = retainUntil
            ).apply { isNewRecord = true }
        )
        return key
    }

    private suspend fun sweptKeys(): List<String> =
        repository.findStagingOlderThan(cutoff).toList()
            .map { it.storageKey }
            .filter { it.startsWith(PREFIX) }

    @Test
    fun `retaining several keys at once marks exactly those rows`() = runBlocking<Unit> {
        val held = stage("${PREFIX}held.jpg")
        val alsoHeld = stage("${PREFIX}also-held.jpg")
        val untouched = stage("${PREFIX}untouched.jpg")
        val until = LocalDateTime.now().plusDays(30)

        val updated = repository.retainUntil(listOf(held, alsoHeld), until)

        assertThat(updated).isEqualTo(2L)
        assertThat(repository.findById(held)?.retainUntil).isNotNull
        assertThat(repository.findById(alsoHeld)?.retainUntil).isNotNull
        assertThat(repository.findById(untouched)?.retainUntil).isNull()
    }

    @Test
    fun `the sweep spares a photo a live draft is holding`() = runBlocking<Unit> {
        stage("${PREFIX}abandoned.jpg")
        stage("${PREFIX}held-by-draft.jpg", retainUntil = LocalDateTime.now().plusDays(29))
        stage("${PREFIX}draft-expired.jpg", retainUntil = LocalDateTime.now().minusHours(1))
        stage("${PREFIX}already-adopted.jpg", promoted = true)

        assertThat(sweptKeys())
            .containsExactlyInAnyOrder("${PREFIX}abandoned.jpg", "${PREFIX}draft-expired.jpg")
    }

    private companion object {
        /** Namespaced so the assertions ignore rows any other test left in the shared database. */
        const val PREFIX = "media-db-test-"
    }
}
