package com.farmerxential.agri.contracts.specialties

import java.util.UUID

/** A specialty's display name, for features that only label a worker with it. */
interface SpecialtyDirectory {
    suspend fun nameOf(id: UUID): String?
}
