package com.farmerxential.agri.crops

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.crops.data.repository.CropR2dbcRepository
import com.farmerxential.agri.modules.crops.data.repository.CropRepositoryAdapter
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.repository.support.R2dbcRepositoryFactory

/**
 * Paging and search for the crop catalogue, against a real PostgreSQL.
 *
 * The point of these endpoints is that the admin screen stops fetching the whole table, so what has
 * to be true is that a page is genuinely a page — `LIMIT`/`OFFSET` in the database, not a slice taken
 * after everything has already been loaded. A mocked test cannot tell those apart.
 *
 * The seeded thirteen crops from V48 are enough to page over.
 */
class CropPagingDatabaseTest {

    private val crops: CropRepositoryAdapter by lazy {
        CropRepositoryAdapter(
            R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
                .getRepository(CropR2dbcRepository::class.java)
        )
    }

    @Test
    fun `a page is bounded and ordered, and the pages do not overlap`() = runBlocking<Unit> {
        val first = crops.findPage(null, 5, 0)
        val second = crops.findPage(null, 5, 5)

        assertThat(first).hasSize(5)
        assertThat(second).hasSize(5)
        // Ordered by name, so paging is stable — an unordered LIMIT/OFFSET can return the same row on
        // two different pages and drop another entirely.
        assertThat(first.map { it.name.lowercase() }).isSorted()
        assertThat(first.map { it.id }).doesNotContainAnyElementsOf(second.map { it.id })
    }

    @Test
    fun `the count matches what is being paged over`() = runBlocking<Unit> {
        val total = crops.countMatching(null)
        val everything = crops.findPage(null, 500, 0)

        // If these disagree the pager lies about how many pages there are.
        assertThat(total).isEqualTo(everything.size.toLong())
        assertThat(total).isGreaterThanOrEqualTo(13)
    }

    @Test
    fun `search filters in the database, case-insensitively`() = runBlocking<Unit> {
        val matches = crops.findPage("aiz", 50, 0)
        val counted = crops.countMatching("aiz")

        // "Maize" — a substring match, so the admin can find a crop without knowing how it starts.
        assertThat(matches.map { it.name }).contains("Maize")
        assertThat(counted).isEqualTo(matches.size.toLong())
        // And the filter is applied server-side: the page is smaller than the catalogue.
        assertThat(counted).isLessThan(crops.countMatching(null))
    }

    @Test
    fun `a search that matches nothing pages to an empty result rather than everything`() = runBlocking<Unit> {
        // The failure mode worth pinning: a null-ish search term falling through the WHERE clause and
        // quietly returning the entire table.
        assertThat(crops.findPage("no-such-crop-zzz", 50, 0)).isEmpty()
        assertThat(crops.countMatching("no-such-crop-zzz")).isZero()
    }
}
