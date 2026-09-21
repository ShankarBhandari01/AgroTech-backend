package com.farmerxential.agri.livestock

import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import com.farmerxential.agri.modules.livestock.domain.port.AnimalTypeRepositoryPort
import com.farmerxential.agri.modules.livestock.domain.usecase.AnimalTypeServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.math.BigDecimal
import java.util.UUID

/**
 * The animal-type catalogue.
 *
 * Every rule here exists because of the TLU factor. An animal type is not a label: the score turns a
 * mixed herd into tropical livestock units using this number, so a type with a bad weight, a missing
 * weight, or a duplicate splitting one herd across two rows all corrupt the score quietly rather than
 * failing loudly.
 */
class AnimalTypeServiceTest {

    private val repository = mockk<AnimalTypeRepositoryPort>()
    private val service = AnimalTypeServiceImpl(repository)

    private val goats = AnimalType(id = UUID.randomUUID(), name = "Goats", tluFactor = BigDecimal("0.100"))

    @Test
    fun `a weightless animal type is refused`() {
        // Zero would erase the animal from every roll-up: a farmer with 200 of them would score as
        // having no livestock at all.
        assertThatThrownBy { runBlocking { service.create("Ducks", BigDecimal.ZERO) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("TLU factor")
    }

    @Test
    fun `an absurd weight is refused`() {
        assertThatThrownBy { runBlocking { service.create("Elephants", BigDecimal("500")) } }
            .isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `adding a type that already exists with the same weight returns it`() = runBlocking<Unit> {
        coEvery { repository.findByNameIgnoreCase("goats") } returns goats

        assertThat(service.create("  goats ", BigDecimal("0.100"))).isEqualTo(goats)
        coVerify(exactly = 0) { repository.save(any()) }
    }

    @Test
    fun `adding an existing type with a different weight is refused rather than ignored`() {
        coEvery { repository.findByNameIgnoreCase("Goats") } returns goats

        // Silently returning the old row would look like the new weight had been applied — and the
        // score would go on using the old one.
        assertThatThrownBy { runBlocking { service.create("Goats", BigDecimal("0.150")) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("0.100")
    }

    @Test
    fun `re-weighting an existing type is allowed`() = runBlocking<Unit> {
        coEvery { repository.findById(goats.id!!) } returns goats
        coEvery { repository.findByNameIgnoreCase("Goats") } returns goats
        coEvery { repository.save(any()) } answers { firstArg() }

        // The whole reason the factor is data: a season of field data says the local goat is smaller.
        val updated = service.update(goats.id!!, null, BigDecimal("0.080"))

        assertThat(updated.tluFactor).isEqualTo(BigDecimal("0.080"))
        assertThat(updated.name).isEqualTo("Goats")
    }

    @Test
    fun `renaming onto another type's name is refused`() {
        val id = UUID.randomUUID()
        coEvery { repository.findById(id) } returns
            AnimalType(id = id, name = "Sheep", tluFactor = BigDecimal("0.100"))
        coEvery { repository.findByNameIgnoreCase("Goats") } returns goats

        // Two "Goats" would split one farmer's herd across two types and halve it in the score.
        assertThatThrownBy { runBlocking { service.update(id, "Goats", null) } }
            .isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `a type with herds recorded against it cannot be deleted, and the error says how many`() {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 4

        assertThatThrownBy { runBlocking { service.delete(id) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("4")

        coVerify(exactly = 0) { repository.deleteById(id) }
    }

    @Test
    fun `an unused type is deleted`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 0
        coEvery { repository.deleteById(id) } returns Unit

        service.delete(id)

        coVerify(exactly = 1) { repository.deleteById(id) }
    }
}
