package com.farmerxential.agri.modules.interventions.dto.request

import java.util.UUID

/**
 * The id is the extension worker's USER id, matching the `extension_worker_id -> users.id` foreign
 * key on the table — not the id of their row in `extension_worker_profiles`, which is what the
 * worker report calls `id`. Getting those two the wrong way round fails on the foreign key rather
 * than silently, which is the one mercy here.
 *
 * A null (or absent) id unassigns.
 */
data class AssignInterventionRequest(
    val extensionWorkerId: UUID? = null
)
