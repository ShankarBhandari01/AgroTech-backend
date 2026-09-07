package com.farmerxential.agri.media

import com.farmerxential.agri.modules.media.domain.usecase.impl.MediaServiceImpl

import com.farmerxential.agri.core.config.FileStorageProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

/**
 * A staged photo is deleted 24h after upload unless something adopted it. A draft holds its photos
 * for thirty days without adopting them, so without this the photos of a saved registration are
 * gone long before the person comes back to finish it.
 */
class MediaServiceRetainTest {

    private val storage: FileStoragePort = mockk(relaxed = true)
    private val repo: UploadedMediaRepositoryPort = mockk(relaxed = true)
    private val service = MediaServiceImpl(
        storage, repo, mockk<TenantResolver>(relaxed = true), FileStorageProperties(),
        mockk(relaxed = true), com.fasterxml.jackson.databind.ObjectMapper(),
        mockk(relaxed = true)
    )

    @Test
    fun `retain forwards the distinct non-blank keys`() = runTest {
        val until = OffsetDateTime.now().plusDays(30)

        service.retain(listOf("a.jpg", "a.jpg", "", "  ", "b.jpg"), until)

        coVerify(exactly = 1) { repo.retainUntil(setOf("a.jpg", "b.jpg"), until.toLocalDateTime()) }
    }

    @Test
    fun `retain with nothing to retain never touches the database`() = runTest {
        service.retain(emptyList(), OffsetDateTime.now())

        coVerify(exactly = 0) { repo.retainUntil(any(), any()) }
    }
}
