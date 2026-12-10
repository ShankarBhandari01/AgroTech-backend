package com.farmerxential.agri.contracts.regions

import kotlinx.coroutines.flow.Flow
import java.util.UUID

/** Read-only region lookups for features that are not `regions`. No save, no delete. */
interface RegionDirectory {
    fun findAll(): Flow<RegionBrief>
    fun findAllById(ids: Collection<UUID>): Flow<RegionBrief>
    suspend fun findById(id: UUID): RegionBrief?

    /** Case-insensitive, for deriving a farm's region from the state it names. */
    suspend fun findByName(name: String): RegionBrief?
}
