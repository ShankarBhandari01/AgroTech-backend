package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.contracts.identity.AccountLifecycle
import com.farmerxential.agri.contracts.identity.IssuedInvite
import org.springframework.stereotype.Service
import java.util.UUID

/** The auth module's side of [AccountLifecycle]; each call is one of its existing services. */
@Service
class AccountLifecycleService(
    private val referenceNumberService: ReferenceNumberService,
    private val inviteTokenService: InviteTokenService,
    private val deviceSessionService: DeviceSessionService,
) : AccountLifecycle {

    override suspend fun generateReferenceNumber(tenantId: UUID, roleNames: Collection<String>): String? =
        referenceNumberService.generate(tenantId, roleNames)

    override suspend fun issueInvite(
        tenantId: UUID,
        userId: UUID,
        purpose: String,
        createdBy: UUID?,
    ): IssuedInvite = inviteTokenService.issue(tenantId, userId, purpose, createdBy)
        .let { IssuedInvite(it.rawToken, it.expiresAt) }

    override suspend fun revokeAllSessions(userId: String) = deviceSessionService.revokeAllSessionsForUser(userId)
}
