package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.users.drafts.data.repository.RegistrationDraftR2dbcRepository
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.repository.support.R2dbcRepositoryFactory
import java.util.UUID

/**
 * The draft repository against a real PostgreSQL, because the mocked adapter test cannot see any of
 * what actually breaks here: whether `Json` binds into a `jsonb` column through a named parameter,
 * whether `@Modifying` returns the row count the compare-and-set depends on, and whether the
 * database's own `version + 1` and `now() + interval '30 days'` do what the code assumes.
 *
 * The compare-and-set is the whole conflict story of this feature. If it silently matched zero rows
 * every time, the mocked test would still pass and every autosave would report a phantom conflict;
 * if it matched regardless of version, two tabs would overwrite each other and the feature would
 * quietly lose the work it exists to protect.
 */
class RegistrationDraftRepositoryDatabaseTest {

    private val repository: RegistrationDraftR2dbcRepository by lazy {
        R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
            .getRepository(RegistrationDraftR2dbcRepository::class.java)
    }

    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val otherOwner = UUID.randomUUID()

    /** A shared scratch database: a run must leave it as it found it. */
    @AfterEach
    fun cleanUp() = runBlocking<Unit> {
        MigrationTestSupport.r2dbcClient()
            .sql("DELETE FROM registration_drafts WHERE tenant_id = :tenant")
            .bind("tenant", tenant)
            .fetch().rowsUpdated().block()
        Unit
    }

    private suspend fun insertDraft(
        id: UUID = UUID.randomUUID(),
        createdBy: UUID = owner,
        payload: String = """{"firstName":"Musa"}""",
        step: Int = 0
    ): UUID {
        repository.insert(id, tenant, createdBy, Json.of(payload), step)
        return id
    }

    @Test
    fun `a payload survives the round trip through jsonb`() = runBlocking<Unit> {
        val id = insertDraft(payload = """{"firstName":"Musa","userProfile":{"farms":[{"farmPhoto":"a.jpg"}]}}""")

        val stored = repository.findOwned(id, tenant, owner)

        assertThat(stored).isNotNull
        assertThat(stored!!.payload.asString())
            .isEqualTo("""{"firstName": "Musa", "userProfile": {"farms": [{"farmPhoto": "a.jpg"}]}}""")
        assertThat(stored.version).isEqualTo(1)
        assertThat(stored.currentStep).isZero()
        // The database sets this, not the JVM — the purge compares against the same clock.
        assertThat(stored.expiresAt).isAfter(stored.createdAt.plusDays(29))
    }

    @Test
    fun `a save with the version the caller holds is applied and bumps the version`() = runBlocking<Unit> {
        val id = insertDraft()

        val changed = repository.updateIfVersionMatches(
            id, tenant, owner, Json.of("""{"firstName":"Aisha"}"""), currentStep = 3, expectedVersion = 1
        )

        assertThat(changed).isEqualTo(1L)
        val stored = repository.findOwned(id, tenant, owner)!!
        assertThat(stored.payload.asString()).isEqualTo("""{"firstName": "Aisha"}""")
        assertThat(stored.version).isEqualTo(2)
        assertThat(stored.currentStep).isEqualTo(3)
    }

    @Test
    fun `a save carrying a stale version changes nothing at all`() = runBlocking<Unit> {
        val id = insertDraft()
        repository.updateIfVersionMatches(
            id, tenant, owner, Json.of("""{"firstName":"Aisha"}"""), currentStep = 1, expectedVersion = 1
        )

        // The second tab still believes it holds version 1.
        val changed = repository.updateIfVersionMatches(
            id, tenant, owner, Json.of("""{"firstName":"Stale"}"""), currentStep = 9, expectedVersion = 1
        )

        assertThat(changed).isZero()
        val stored = repository.findOwned(id, tenant, owner)!!
        assertThat(stored.payload.asString()).isEqualTo("""{"firstName": "Aisha"}""")
        assertThat(stored.version).isEqualTo(2)
        assertThat(stored.currentStep).isEqualTo(1)
    }

    @Test
    fun `a colleague's draft is neither readable, writable nor deletable`() = runBlocking<Unit> {
        val theirs = insertDraft(createdBy = otherOwner, payload = """{"firstName":"Theirs"}""")

        assertThat(repository.findOwned(theirs, tenant, owner)).isNull()
        assertThat(
            repository.updateIfVersionMatches(theirs, tenant, owner, Json.of("{}"), 0, 1)
        ).isZero()
        assertThat(repository.deleteOwned(theirs, tenant, owner)).isZero()

        // Still intact for the person it belongs to.
        assertThat(repository.findOwned(theirs, tenant, otherOwner)).isNotNull
    }

    @Test
    fun `the list is the caller's own drafts, most recently updated first`() = runBlocking<Unit> {
        val first = insertDraft(payload = """{"firstName":"First"}""")
        val second = insertDraft(payload = """{"firstName":"Second"}""")
        insertDraft(createdBy = otherOwner, payload = """{"firstName":"Theirs"}""")
        // Touching `first` makes it the most recently updated, so ordering is asserted rather than
        // coincidental.
        repository.updateIfVersionMatches(first, tenant, owner, Json.of("""{"firstName":"First"}"""), 0, 1)

        val mine = repository.listOwned(tenant, owner).toList()

        assertThat(mine.map { it.id }).containsExactly(first, second)
    }

    @Test
    fun `the purge takes expired drafts and leaves live ones`() = runBlocking<Unit> {
        val live = insertDraft()
        val expired = insertDraft()
        MigrationTestSupport.r2dbcClient()
            .sql("UPDATE registration_drafts SET expires_at = now() - interval '1 day' WHERE id = :id")
            .bind("id", expired)
            .fetch().rowsUpdated().block()

        repository.purgeExpired()

        assertThat(repository.findOwned(expired, tenant, owner)).isNull()
        assertThat(repository.findOwned(live, tenant, owner)).isNotNull
    }
}
