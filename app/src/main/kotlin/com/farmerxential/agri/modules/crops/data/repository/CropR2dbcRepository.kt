package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropEntity
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface CropR2dbcRepository : CoroutineCrudRepository<CropEntity, UUID>
