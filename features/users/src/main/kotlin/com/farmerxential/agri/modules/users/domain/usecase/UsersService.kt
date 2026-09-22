package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.response.UserDetailResponse
import com.farmerxential.agri.modules.users.dto.response.UserStatsResponse
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface UsersService {
    suspend fun getUsersForTenant(tenantIdStr: String): Flow<User>
    suspend fun getAllUsersPaginated(
        tenantIdStr: String,
        status: String?,
        role: String?,
        page: Int = 1,
        limit: Int = 10,
        search: String?,
        sortBy: String? = null,
        minRisk: Double? = null,
        createdBy: UUID? = null,
        verificationStatus: String? = null
    ): PagedResponse<AdminUserResponse>

    suspend fun getUserStats(tenantIdStr: String): UserStatsResponse
    suspend fun getUserById(tenantIdStr: String, userId: UUID): User

    /** Full edit-ready view: identity + residential + every role profile the user has (farms included). */
    suspend fun getUserDetail(tenantIdStr: String, userId: UUID): UserDetailResponse
    /**
     * [draftId] spends the draft this came from; [idempotencyKey] makes a retry return the farmer the
     * first attempt created. Both are optional, and both need [ownerId] — they are scoped to the
     * person who submitted, not to the tenant at large.
     */
    suspend fun createUser(
        tenantIdHeader: String,
        request: RegisterUserRequest<*>,
        draftId: UUID? = null,
        ownerId: UUID? = null,
        idempotencyKey: String? = null
    ): User
    suspend fun updateUser(
        tenantIdStr: String,
        userId: UUID,
        request: UpdateUserRequest,
        actor: com.farmerxential.agri.core.security.CurrentUser? = null
    ): User

    suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User

    /** Re-issues an activation invite. Any earlier link stops working. */
    suspend fun resendInvite(tenantIdStr: String, userId: UUID)

    /** Admin password reset. Rehashes and revokes every session the target user holds. */
    suspend fun resetUserPassword(tenantIdStr: String, userId: UUID, request: ResetUserPasswordRequest)

    /**
     * [actor] is the caller. Passing it enables the self-delete and platform-admin guards; it is
     * nullable only so internal/system callers (which have no CurrentUser) still compile.
     */
    suspend fun deleteUser(
        tenantIdStr: String,
        userId: UUID,
        actor: com.farmerxential.agri.core.security.CurrentUser? = null
    )

}
