package com.farmerxential.agri.crops

import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import com.farmerxential.agri.modules.crops.domain.usecase.CropServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Crops are shared reference data that `farm_crops` and `crop_health` point at by id, and the list is
 * global — every tenant picks from the same one. So the two things worth asserting are that a
 * duplicate never gets created and that a crop in use never gets deleted.
 */
class CropServiceTest {

    private val repository = mockk<CropRepositoryPort>()
    private val service = CropServiceImpl(repository)

    @Test
    fun `a crop that already exists under different casing is not created twice`() = runBlocking<Unit> {
        val existing = Crop(id = UUID.randomUUID(), name = "Maize")
        coEvery { repository.findByNameIgnoreCase("maize") } returns existing

        // Returns the existing row rather than throwing: the admin's intent — "there should be a
        // maize" — is already satisfied, and a duplicate would split every count that groups by crop
        // and put two identical chips in the registration picker.
        assertThat(service.create("  maize ")).isEqualTo(existing)
        coVerify(exactly = 0) { repository.save(any()) }
    }

    @Test
    fun `a crop is stored trimmed`() = runBlocking<Unit> {
        coEvery { repository.findByNameIgnoreCase(any()) } returns null
        coEvery { repository.save(any()) } answers { firstArg() }

        assertThat(service.create("  Sorghum  ").name).isEqualTo("Sorghum")
    }

    @Test
    fun `a blank name is refused`() {
        assertThatThrownBy { runBlocking { service.create("   ") } }
            .isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `renaming onto another crop's name is refused`() {
        val id = UUID.randomUUID()
        // The crop being renamed has to exist first — a missing one is a 404, checked before the
        // clash, so that a bad id never reports the wrong problem.
        coEvery { repository.findById(id) } returns Crop(id = id, name = "Sorghum")
        coEvery { repository.findByNameIgnoreCase("Maize") } returns
            Crop(id = UUID.randomUUID(), name = "Maize")

        // Two rows called Maize is the state `create` refuses; rename must not be the back door to it.
        assertThatThrownBy { runBlocking { service.rename(id, "Maize") } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("Maize")
    }

    @Test
    fun `renaming a crop to a new spelling of its own name is allowed`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        val self = Crop(id = id, name = "maize")
        coEvery { repository.findByNameIgnoreCase("Maize") } returns self
        coEvery { repository.findById(id) } returns self
        coEvery { repository.save(any()) } answers { firstArg() }

        // Fixing the casing of a crop's own name is the most likely reason to rename one at all.
        assertThat(service.rename(id, "Maize").name).isEqualTo("Maize")
    }

    @Test
    fun `a crop in use cannot be deleted, and the error says how many`() {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 7

        assertThatThrownBy { runBlocking { service.delete(id) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("7")

        coVerify(exactly = 0) { repository.deleteById(id) }
    }

    @Test
    fun `an unused crop is deleted`() = runBlocking<Unit> {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 0
        coEvery { repository.deleteById(id) } returns Unit

        service.delete(id)

        coVerify(exactly = 1) { repository.deleteById(id) }
    }
}
