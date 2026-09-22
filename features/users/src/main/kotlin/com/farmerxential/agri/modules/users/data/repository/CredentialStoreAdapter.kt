package com.farmerxential.agri.modules.users.data.repository

import com.farmerxential.agri.contracts.identity.AuthUserProjection
import com.farmerxential.agri.contracts.identity.CredentialStore
import com.farmerxential.agri.contracts.identity.CurrentUserProjection
import com.farmerxential.agri.contracts.identity.TokenSubject
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CredentialStoreAdapter(private val users: UserRepositoryPort) : CredentialStore {

    override suspend fun authenticate(tenantId: UUID, email: String): AuthUserProjection? =
        users.authenticateUser(tenantId, email)

    override suspend fun currentUserProfile(userId: UUID): CurrentUserProjection? =
        users.getCurrentUserProfile(userId)

    override suspend fun findTokenSubject(userId: UUID): TokenSubject? =
        users.findById(userId)?.let { TokenSubject(it.id!!, it.tenantId, it.email) }

    override suspend fun setPasswordAndActivate(userId: UUID, passwordHash: String): Boolean {
        val user = users.findById(userId) ?: return false
        // Activation is also what enables the account: a pending user is created disabled, and
        // without this they would set a password and still be refused.
        users.saveChanged(user, user.copy(passwordHash = passwordHash, status = "active"))
        return true
    }
}
