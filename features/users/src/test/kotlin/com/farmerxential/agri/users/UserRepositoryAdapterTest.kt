package com.farmerxential.agri.users

import com.farmerxential.agri.modules.users.data.entity.UserEntity
import com.farmerxential.agri.modules.users.data.repository.UserRepositoryAdapter
import com.farmerxential.agri.modules.users.data.repository.UserR2dbcRepository
import com.farmerxential.agri.modules.users.domain.model.User
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.relational.core.query.Query
import org.springframework.data.relational.core.query.Update
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * The point of [UserRepositoryAdapter.saveChanged] is the UPDATE statement it builds, so that is
 * what these assert: which columns it names, and that it names none at all when nothing changed.
 */
class UserRepositoryAdapterTest {

    private val repository: UserR2dbcRepository = mockk()
    private val template: R2dbcEntityTemplate = mockk()
    private val adapter = UserRepositoryAdapter(repository, template)

    private val user = User(
        id = UUID.randomUUID(),
        tenantId = UUID.randomUUID(),
        firstName = "Musa",
        lastName = "Adam",
        email = "musa@adamawa.ng",
        phone = "+2348012345678",
        address = "Yola",
        passwordHash = "hashed"
    )

    /** Column names as handed to the mapper, minus the always-present updatedAt stamp. */
    private fun Update.changedColumns(): Set<String> =
        assignments.keys.map { it.reference }.toSet() - "updatedAt"

    @Test
    fun `writes only the columns that changed`() = runTest {
        val update = slot<Update>()
        every { template.update(any<Query>(), capture(update), UserEntity::class.java) } returns Mono.just(1L)

        adapter.saveChanged(user, user.copy(firstName = "Mustapha"))

        // The other nine mutable columns must not appear: naming them is exactly how a concurrent
        // edit to one of them gets overwritten with this caller's stale copy.
        assertEquals(setOf("firstName"), update.captured.changedColumns())
        assertTrue(
            update.captured.assignments.keys.any { it.reference == "updatedAt" },
            "a real change must still stamp updatedAt"
        )
    }

    @Test
    fun `a no-op edit issues no SQL at all`() = runTest {
        val result = adapter.saveChanged(user, user.copy())

        assertSame(user, result)
        coVerify(exactly = 0) { template.update(any<Query>(), any(), UserEntity::class.java) }
    }

    @Test
    fun `updatedAt alone is not a change`() = runTest {
        // updatedAt is derived, so a copy that differs only there must not trigger a write —
        // otherwise every no-op edit would look like a change and the diff would be pointless.
        val result = adapter.saveChanged(user, user.copy(updatedAt = user.updatedAt.plusHours(1)))

        assertSame(user, result)
        coVerify(exactly = 0) { template.update(any<Query>(), any(), UserEntity::class.java) }
    }

    @Test
    fun `clearing a field to null is a change, not an omission`() = runTest {
        val update = slot<Update>()
        every { template.update(any<Query>(), capture(update), UserEntity::class.java) } returns Mono.just(1L)

        adapter.saveChanged(user, user.copy(address = null))

        assertEquals(setOf("address"), update.captured.changedColumns())
    }

    @Test
    fun `fails loudly when the row is gone rather than reporting a phantom save`() = runTest {
        every { template.update(any<Query>(), any(), UserEntity::class.java) } returns Mono.just(0L)

        assertThrows<IllegalStateException> {
            adapter.saveChanged(user, user.copy(firstName = "Mustapha"))
        }
    }
}
