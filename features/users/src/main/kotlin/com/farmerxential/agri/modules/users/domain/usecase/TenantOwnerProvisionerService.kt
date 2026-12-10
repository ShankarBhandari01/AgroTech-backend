package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.contracts.roles.RoleDirectory
import com.farmerxential.agri.contracts.tenant.NewTenantOwner
import com.farmerxential.agri.contracts.tenant.TenantOwnerProvisioner
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class TenantOwnerProvisionerService(
    private val userRepository: UserRepositoryPort,
    private val roleDirectory: RoleDirectory,
) : TenantOwnerProvisioner {

    override suspend fun provisionOwner(tenantId: UUID, owner: NewTenantOwner): UUID {
        val email = owner.email.trim().lowercase()
        if (userRepository.findByTenantIdAndEmail(tenantId, email) != null) {
            throw IllegalArgumentException("This email address is already registered")
        }

        val saved = userRepository.save(
            User(
                tenantId = tenantId,
                firstName = owner.firstName.trim(),
                lastName = owner.lastName.trim(),
                email = email,
                phone = owner.phone.trim(),
                // Hashed on the way in like every other credential; the plaintext stops here.
                passwordHash = PasswordUtils.hashPassword(owner.password),
                // Not "disabled": the tenant's PENDING state is what blocks login. Two switches
                // meaning the same thing is how one of them is forgotten on approval.
                status = "active",
            )
        )

        // The role set was seeded when the tenant was created, so OWNER resolves within THIS tenant.
        val ownerRole = roleDirectory.findRoleIdByName(tenantId, RoleEnum.OWNER.name)
            ?: throw IllegalStateException("OWNER role missing for newly created tenant $tenantId")
        roleDirectory.assignUserRole(saved.id!!, ownerRole)

        return saved.id
    }
}
