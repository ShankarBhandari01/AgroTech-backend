package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.UserRoleEntity
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface UserRoleR2dbcRepository : CoroutineCrudRepository<UserRoleEntity, UUID>
