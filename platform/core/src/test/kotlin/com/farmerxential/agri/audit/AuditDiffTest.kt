package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.auditDiff
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The diff that becomes an audit row's `changes` column, and the redaction that sits inside it.
 *
 * The redaction tests matter more than the diff ones. A diff that quietly includes an unchanged
 * field is noise; a diff that quietly includes a password hash is a credential written into a table
 * built to be read by auditors and kept for ninety days. Redaction lives INSIDE this function
 * precisely so a caller cannot cause that by forgetting something — these tests are what hold that
 * property in place.
 */
class AuditDiffTest {

    private data class Subject(
        val status: String,
        val title: String? = null,
        val passwordHash: String? = null,
        val nin: String? = null,
        val phone: String? = null,
    )

    private val mapper = jacksonObjectMapper()

    private fun diff(before: Subject, after: Subject, fields: Map<String, (Subject) -> Any?>) =
        mapper.readValue<Map<String, Map<String, Any?>>>(auditDiff(before, after, fields))

    @Test
    fun `reports only the fields that changed`() {
        val result = diff(
            Subject(status = "PENDING", title = "Field visit"),
            Subject(status = "APPROVED", title = "Field visit"),
            mapOf("status" to { s: Subject -> s.status }, "title" to { s: Subject -> s.title }),
        )

        assertThat(result).containsOnlyKeys("status")
        assertThat(result["status"]).isEqualTo(mapOf("from" to "PENDING", "to" to "APPROVED"))
    }

    @Test
    fun `an unchanged record produces an empty diff`() {
        val same = Subject(status = "PENDING", title = "Field visit")

        val result = diff(same, same, mapOf("status" to { s: Subject -> s.status }))

        assertThat(result).isEmpty()
    }

    @Test
    fun `records a transition to and from null`() {
        val result = diff(
            Subject(status = "X", title = null),
            Subject(status = "X", title = "Now set"),
            mapOf("title" to { s: Subject -> s.title }),
        )

        assertThat(result["title"]).isEqualTo(mapOf("from" to null, "to" to "Now set"))
    }

    /**
     * The test that exists so a specific mistake cannot be made twice. An earlier draft of the plan
     * told an implementer to reuse `UserRepositoryAdapter.MUTABLE_COLUMNS` as the field source for
     * this diff — and that map contains `passwordHash`. Following it would have written password
     * hashes into the audit trail while looking like careful reuse of existing code.
     */
    @Test
    fun `a sensitive field never reaches the output, even when the caller asks for it`() {
        val result = diff(
            Subject(status = "X", passwordHash = "old-hash"),
            Subject(status = "X", passwordHash = "new-hash"),
            mapOf("passwordHash" to { s: Subject -> s.passwordHash }),
        )

        assertThat(result).describedAs("passwordHash must be dropped, not masked").isEmpty()
        assertThat(auditDiff(
            Subject(status = "X", passwordHash = "old-hash"),
            Subject(status = "X", passwordHash = "new-hash"),
            mapOf("passwordHash" to { s: Subject -> s.passwordHash }),
        )).doesNotContain("old-hash", "new-hash")
    }

    @Test
    fun `sensitive names are matched however they are cased or embedded`() {
        val fields = mapOf<String, (Subject) -> Any?>(
            "PasswordHash" to { s -> s.passwordHash },
            "accessToken" to { s -> s.title },
            "clientSecret" to { s -> s.title },
            "AUTHORIZATION" to { s -> s.title },
        )

        val result = diff(
            Subject(status = "X", passwordHash = "a", title = "b"),
            Subject(status = "X", passwordHash = "c", title = "d"),
            fields,
        )

        assertThat(result).isEmpty()
    }

    @Test
    fun `identifying values are masked rather than dropped, so a change is still visible`() {
        val result = diff(
            Subject(status = "X", nin = "12345678901", phone = "08031234567"),
            Subject(status = "X", nin = "99999999999", phone = "08039999999"),
            mapOf("nin" to { s: Subject -> s.nin }, "phone" to { s: Subject -> s.phone }),
        )

        // The fact that it changed is the evidence; the value itself is not republished.
        assertThat(result["nin"]).isEqualTo(mapOf("from" to "***8901", "to" to "***9999"))
        assertThat(result["phone"]).isEqualTo(mapOf("from" to "***4567", "to" to "***9999"))
    }
}
