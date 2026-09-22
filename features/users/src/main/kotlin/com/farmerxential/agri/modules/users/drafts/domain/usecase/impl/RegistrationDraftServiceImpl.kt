package com.farmerxential.agri.modules.users.drafts.domain.usecase.impl

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.contracts.media.MediaAttachments
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@Service
class RegistrationDraftServiceImpl(
    private val repository: RegistrationDraftRepositoryPort,
    private val mediaAttachments: MediaAttachments,
    private val tenantResolver: TenantResolver,
    private val objectMapper: ObjectMapper
) : RegistrationDraftService {

    override suspend fun create(
        tenantIdHeader: String,
        ownerId: UUID,
        payload: String,
        currentStep: Int
    ): RegistrationDraft {
        guardSize(payload)
        val created = repository.create(tenant(tenantIdHeader), ownerId, payload, currentStep)
        retainReferencedMedia(created)
        return created
    }

    override suspend fun save(
        tenantIdHeader: String,
        ownerId: UUID,
        id: UUID,
        payload: String,
        currentStep: Int,
        expectedVersion: Int
    ): RegistrationDraft {
        guardSize(payload)
        val tenant = tenant(tenantIdHeader)

        val saved = repository.update(id, tenant, ownerId, payload, currentStep, expectedVersion)
        if (saved != null) {
            retainReferencedMedia(saved)
            return saved
        }

        // Nothing updated. Distinguish the two reasons, because they mean opposite things to the
        // person typing: a conflict means their work is safe but someone else's copy is newer, and a
        // 404 means there is nothing to come back to.
        val current = repository.findOwned(id, tenant, ownerId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")
        throw ResponseStatusException(
            HttpStatus.CONFLICT,
            "This draft was changed elsewhere (version ${current.version}); reload before saving"
        )
    }

    override suspend fun get(tenantIdHeader: String, ownerId: UUID, id: UUID): RegistrationDraft =
        repository.findOwned(id, tenant(tenantIdHeader), ownerId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")

    override suspend fun list(tenantIdHeader: String, ownerId: UUID): List<RegistrationDraftSummary> =
        repository.listOwned(tenant(tenantIdHeader), ownerId)
            .map { draft ->
                RegistrationDraftSummary(
                    id = draft.id,
                    label = labelOf(draft.payload),
                    currentStep = draft.currentStep,
                    updatedAt = draft.updatedAt,
                    expiresAt = draft.expiresAt
                )
            }
            .toList()

    override suspend fun delete(tenantIdHeader: String, ownerId: UUID, id: UUID) {
        if (!repository.deleteOwned(id, tenant(tenantIdHeader), ownerId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")
        }
    }

    private suspend fun tenant(header: String): UUID =
        tenantResolver.resolve(header)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown tenant: $header")

    /**
     * A bound at the trust boundary. The payload is arbitrary client JSON stored verbatim, and every
     * keystroke re-sends the whole of it — so without a cap one tab can push whatever it likes into
     * the database, repeatedly. 256 KB is about a hundred times the largest plausible form: photos
     * travel as storage keys, not bytes.
     */
    private fun guardSize(payload: String) {
        val size = payload.toByteArray(Charsets.UTF_8).size
        if (size > MAX_PAYLOAD_BYTES) {
            throw ResponseStatusException(
                HttpStatus.CONTENT_TOO_LARGE,
                "Draft payload is $size bytes; the limit is $MAX_PAYLOAD_BYTES"
            )
        }
    }

    private suspend fun retainReferencedMedia(draft: RegistrationDraft) {
        val keys = mediaKeysIn(draft.payload)
        if (keys.isNotEmpty()) mediaAttachments.retain(keys, draft.expiresAt)
    }

    /**
     * The ONLY place the backend looks inside the payload. It knows two FIELD NAMES —
     * `profilePicture` and `farmPhoto` — and nothing about where they sit.
     *
     * Deliberately a walk rather than two fixed paths. A draft holds the form as the client keeps it
     * mid-edit (`person.profilePicture`, `farmer.farms[].farmPhoto`), which is not the shape the
     * submit payload has (`profilePicture`, `userProfile.farms[].farmPhoto`) — and it cannot be,
     * because the submit shape drops the half-typed fields resuming has to restore. Fixed paths
     * matched the submit shape, found nothing in a real draft, retained nothing, and the photos were
     * swept 24 hours later with no error anywhere. The two field names are the contract; the nesting
     * is the client's business and may change again.
     *
     * Unparseable JSON yields no keys rather than throwing: a draft that cannot be introspected is
     * still a draft worth saving, and the worst case is a photo swept on the normal schedule.
     */
    private fun mediaKeysIn(payload: String): Set<String> = try {
        val keys = linkedSetOf<String>()
        fun walk(node: JsonNode) {
            when {
                node.isObject -> node.properties().forEach { (name, child) ->
                    if (name in MEDIA_FIELDS && child.isTextual) {
                        child.asText().takeIf { it.isNotBlank() }?.let(keys::add)
                    } else {
                        walk(child)
                    }
                }
                node.isArray -> node.forEach { walk(it) }
            }
        }
        walk(objectMapper.readTree(payload))
        keys
    } catch (e: Exception) {
        emptySet()
    }

    /**
     * What the drafts list calls this one.
     *
     * Derived, never stored: a label column would still read "Musa" after the name was corrected to
     * "Musa Bello", and the list is the only way back into a draft.
     *
     * Searched by field name at any depth, for the same reason as [mediaKeysIn] — a draft nests
     * these under the form's own structure (`person.firstName`), not at the top level the submit
     * payload uses. Fixed paths found nothing and every row read "Untitled".
     *
     * The last resort names what is being created rather than admitting defeat: three rows reading
     * "Untitled draft" are indistinguishable, whereas "New farmer" is at least the truth.
     */
    private fun labelOf(payload: String): String = try {
        val root = objectMapper.readTree(payload)
        val name = listOf("firstName", "lastName")
            .mapNotNull { field -> firstTextual(root, field) }
            .joinToString(" ")
        name.ifBlank { firstTextual(root, "phone") ?: newOfRole(root) }
    } catch (e: Exception) {
        NEW_USER
    }

    /** First non-blank string held by a field of this name, wherever it sits. */
    private fun firstTextual(node: JsonNode, field: String): String? {
        if (node.isObject) {
            node.properties().forEach { (name, child) ->
                if (name == field && child.isTextual) {
                    child.asText().takeIf { it.isNotBlank() }?.let { return it }
                }
                firstTextual(child, field)?.let { return it }
            }
        } else if (node.isArray) {
            node.forEach { element -> firstTextual(element, field)?.let { return it } }
        }
        return null
    }

    /** "New farmer" beats "Untitled draft": it says what this unfinished thing is going to become. */
    private fun newOfRole(root: JsonNode): String {
        val roles = mutableListOf<String>()
        fun collect(node: JsonNode) {
            when {
                node.isObject -> node.properties().forEach { (name, child) ->
                    if (name == "roles" && child.isArray) {
                        child.forEach { r -> if (r.isTextual) roles.add(r.asText()) }
                    } else {
                        collect(child)
                    }
                }
                node.isArray -> node.forEach { collect(it) }
            }
        }
        collect(root)

        return when (roles.firstOrNull()?.uppercase()) {
            "FARMER" -> "New farmer"
            "EXTENSION_WORKER" -> "New extension worker"
            "OFFICE_USER" -> "New office user"
            null -> NEW_USER
            else -> NEW_USER
        }
    }

    private companion object {
        const val MAX_PAYLOAD_BYTES = 256 * 1024
        const val NEW_USER = "New user"

        /** Field names that hold a storage key. Not paths — see [mediaKeysIn]. */
        val MEDIA_FIELDS = setOf("profilePicture", "farmPhoto")
    }
}
