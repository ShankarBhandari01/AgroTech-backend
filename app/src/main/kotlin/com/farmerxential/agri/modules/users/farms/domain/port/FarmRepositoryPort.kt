package com.farmerxential.agri.modules.users.farms.domain.port

import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * A production unit and everything captured about it.
 *
 * [Farm] is the aggregate: create/update write the child rows (`farm_crops`, `fish_units`,
 * `fish_unit_species`, `livestock_holdings`, `livestock_animals`) alongside the `farms` row, and the
 * reads load them back. One port rather than five, because a pond and its species are never wanted
 * separately — anything that has half a production unit is holding a bug.
 */
interface FarmRepositoryPort {
    fun findByFarmerProfileId(farmerProfileId: UUID): Flow<Farm>
    suspend fun findById(id: UUID): Farm?
    suspend fun create(farm: Farm): Farm
    suspend fun update(farm: Farm): Farm
    suspend fun deleteByFarmerProfileId(farmerProfileId: UUID)

    /**
     * Which of [ids] are real crops, so an unknown one can be refused with a 400 rather than
     * surfacing as a foreign-key violation the caller cannot read.
     */
    suspend fun existingCropIds(ids: Collection<UUID>): Set<UUID>
}
