package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.contracts.identity.UserBrief
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * The auth module's side of [UserDirectory] — the narrow read other features get instead of
 * `UserRepositoryPort`, which exposes credentials, status and the rest of the aggregate.
 *
 * Rows with no id are dropped rather than defaulted: an id is what the caller looks them up by, so
 * a person without one cannot be the answer to the question being asked. In practice `User.id` is
 * only null before an insert, which this read never sees.
 */
@Service
class UserDirectoryService(
    private val users: UserRepositoryPort,
) : UserDirectory {

    override suspend fun findById(id: UUID): UserBrief? = users.findById(id)?.toBrief()

    override suspend fun findAllById(ids: Collection<UUID>): List<UserBrief> =
        users.findAllById(ids).toList().mapNotNull { it.toBrief() }

    override suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief> =
        users.findAllByTenantAndRoles(tenantId, roles).toList().mapNotNull { it.toBrief() }

    override suspend fun countInTenant(tenantId: UUID): Long = users.countByTenantId(tenantId)

    private fun com.farmerxential.agri.modules.users.domain.model.User.toBrief(): UserBrief? =
        id?.let {
            UserBrief(
                id = it,
                firstName = firstName,
                lastName = lastName,
                email = email,
                phone = phone,
                createdBy = createdBy,
            )
        }
}
