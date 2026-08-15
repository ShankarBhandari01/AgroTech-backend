package com.farmerxential.agri.modules.specialties.data.repository

import com.farmerxential.agri.modules.specialties.data.entity.SpecialtyEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface SpecialtyR2dbcRepository : CoroutineCrudRepository<SpecialtyEntity, UUID> {
    @Query("""
        SELECT s.* FROM specialties s
        INNER JOIN extension_worker_specialties ews ON ews.specialty_id = s.id
        WHERE ews.worker_id = :workerId
    """)
    fun findSpecialtiesByWorkerId(workerId: UUID): Flow<SpecialtyEntity>
}
