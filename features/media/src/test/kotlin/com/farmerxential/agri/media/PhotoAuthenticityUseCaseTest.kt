package com.farmerxential.agri.media

import com.farmerxential.agri.contracts.field.WorkerTrail
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticity
import com.farmerxential.agri.modules.media.domain.model.PhotoAuthenticityReason
import com.farmerxential.agri.modules.media.domain.model.UploadedMedia
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.media.domain.usecase.PhotoAuthenticityUseCase
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import java.util.UUID

class PhotoAuthenticityUseCaseTest {

    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()
    private val uploaderId = UUID.randomUUID()
    private val digest = ByteArray(32) { it.toByte() }

    private val repo: UploadedMediaRepositoryPort = mockk(relaxed = true)
    private val trail: WorkerTrail = mockk(relaxed = true)
    private val audit: AuditRecorder = mockk(relaxed = true)
    private val useCase = PhotoAuthenticityUseCase(repo, trail, audit, ObjectMapper())

    private fun photo(
        sha256: ByteArray? = digest,
        phash: Long? = 0L,
        exif: String? = """{"Make":"Google","Model":"Pixel 7"}""",
        takenAt: LocalDateTime? = LocalDateTime.now().minusHours(1),
        lat: Double? = null,
        lng: Double? = null
    ) = UploadedMedia(
        storageKey = "photo.jpg", tenantId = tenantId, kind = "FARM_PHOTO",
        contentType = "image/jpeg", sizeBytes = 100, createdBy = uploaderId,
        sha256 = sha256, phash = phash, exif = exif, takenAt = takenAt, exifLat = lat, exifLng = lng
    )

    private suspend fun verdictOf(media: UploadedMedia): Pair<PhotoAuthenticity, List<PhotoAuthenticityReason>> {
        val verdict = slot<PhotoAuthenticity>()
        val reasons = slot<List<PhotoAuthenticityReason>>()
        coEvery { repo.recordAuthenticity(any(), capture(verdict), capture(reasons)) } returns Unit
        useCase.check(media, farmerId)
        return verdict.captured to reasons.captured
    }

    @Test
    fun `a photo already on another farmer is suspect on its own`() = runTest {
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns listOf(photo())

        val (verdict, reasons) = verdictOf(photo())

        assertThat(verdict).isEqualTo(PhotoAuthenticity.SUSPECT)
        assertThat(reasons).containsExactly(PhotoAuthenticityReason.DUPLICATE_EXACT)
    }

    @Test
    fun `a near-identical photo on another farmer is suspect`() = runTest {
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        // Two bits apart — a recompressed copy, well inside the threshold.
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns listOf(photo(phash = 0b11L))

        val (verdict, reasons) = verdictOf(photo(phash = 0L))

        assertThat(verdict).isEqualTo(PhotoAuthenticity.SUSPECT)
        assertThat(reasons).contains(PhotoAuthenticityReason.DUPLICATE_SIMILAR)
    }

    @Test
    fun `a merely different-looking photo is not a duplicate`() = runTest {
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns listOf(photo(phash = -1L))

        val (verdict, reasons) = verdictOf(photo(phash = 0L))

        assertThat(verdict).isEqualTo(PhotoAuthenticity.CLEAN)
        assertThat(reasons).isEmpty()
    }

    @Test
    fun `missing camera metadata alone is not enough to accuse anyone`() = runTest {
        // The single most important false-positive guard here: phones strip EXIF, messaging apps
        // re-encode, browsers resize. If one weak signal were enough, most honest photos would flag.
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns emptyList()

        val (verdict, reasons) = verdictOf(photo(exif = null))

        assertThat(reasons).containsExactly(PhotoAuthenticityReason.NO_CAMERA_METADATA)
        assertThat(verdict).isEqualTo(PhotoAuthenticity.CLEAN)
    }

    @Test
    fun `two weak signals together are worth a look`() = runTest {
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns emptyList()

        val (verdict, reasons) = verdictOf(
            photo(exif = null, takenAt = LocalDateTime.now().minusDays(400))
        )

        assertThat(reasons).containsExactlyInAnyOrder(
            PhotoAuthenticityReason.NO_CAMERA_METADATA,
            PhotoAuthenticityReason.STALE_CAPTURE
        )
        assertThat(verdict).isEqualTo(PhotoAuthenticity.SUSPECT)
    }

    @Test
    fun `a photo taken far from where the uploader's phone was is flagged`() = runTest {
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns emptyList()
        coEvery { trail.nearestFixDistanceMeters(any(), any(), any(), any(), any(), any()) } returns 300_000.0

        val (_, reasons) = verdictOf(photo(lat = 10.5, lng = 7.4))

        assertThat(reasons).contains(PhotoAuthenticityReason.WORKER_ELSEWHERE)
    }

    @Test
    fun `no tracking data is unknown, not evidence`() = runTest {
        // An off-shift worker, a phone with no signal, or fixes aged past retention. Reading null as
        // "nowhere near" would flag every worker whose phone was off.
        coEvery { repo.findExactMatches(tenantId, any(), farmerId) } returns emptyList()
        coEvery { repo.findPerceptualCandidates(tenantId, farmerId) } returns emptyList()
        coEvery { trail.nearestFixDistanceMeters(any(), any(), any(), any(), any(), any()) } returns null

        val (verdict, reasons) = verdictOf(photo(lat = 10.5, lng = 7.4))

        assertThat(reasons).doesNotContain(PhotoAuthenticityReason.WORKER_ELSEWHERE)
        assertThat(verdict).isEqualTo(PhotoAuthenticity.CLEAN)
    }

    @Test
    fun `a photo with no fingerprint is unknown and claims nothing`() = runTest {
        val (verdict, reasons) = verdictOf(photo(sha256 = null))

        assertThat(verdict).isEqualTo(PhotoAuthenticity.UNKNOWN)
        assertThat(reasons).isEmpty()
        // Nothing was compared, so nothing was looked up.
        coVerify(exactly = 0) { repo.findExactMatches(any(), any(), any()) }
    }
}
