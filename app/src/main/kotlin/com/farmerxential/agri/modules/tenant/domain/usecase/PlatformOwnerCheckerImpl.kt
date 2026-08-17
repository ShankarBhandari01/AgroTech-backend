package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * Backs [com.farmerxential.agri.core.security.Authz.PLATFORM_OWNER]: is the caller an admin **of the
 * platform tenant**, as opposed to an admin of any old tenant?
 *
 * The distinction was not being drawn anywhere. The tenant-management endpoints were guarded with
 * `hasAnyRole('SUPER_ADMIN','OWNER')` and nothing else, and every tenant seeds its own OWNER — so
 * the OWNER of any customer organisation passed the check and could list, rename, suspend or delete
 * *every other organisation on the platform*. Public organisation sign-up turned that from a latent
 * bug into a live one: anyone could register an org, become its OWNER, and manage the whole estate.
 *
 * Role name alone can never be the test, because a tenant's own admin can create a role called
 * SUPER_ADMIN inside their tenant and assign it to themselves. What cannot be forged is which tenant
 * the caller belongs to, so that is what is checked — the tenant's TYPE, read from the database,
 * against the `tenantId` claim the JWT was signed with.
 */
@Component("platformOwner")
class PlatformOwnerCheckerImpl(
    private val tenantRepository: TenantRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(PlatformOwnerCheckerImpl::class.java)

    fun check(authentication: Authentication, rolesCsv: String): Mono<Boolean> {
        val allowedRoles = rolesCsv.split(",")
            .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.let { role -> "ROLE_$role" } }
            .toSet()
        // Cheap role gate first — no point querying the tenant for a caller who fails on role anyway.
        if (allowedRoles.isNotEmpty() && authentication.authorities.none { it.authority in allowedRoles }) {
            return Mono.just(false)
        }

        val claim = (authentication as? JwtAuthenticationToken)?.token?.getClaimAsString("tenantId")
            ?: return Mono.just(false)
        val tenantId = try {
            UUID.fromString(claim)
        } catch (e: IllegalArgumentException) {
            return Mono.just(false)
        }

        return mono {
            val isPlatform = tenantRepository.findById(tenantId)?.type == TenantType.PLATFORM
            if (!isPlatform) {
                // Worth a log line: this is now the only thing standing between a self-registered
                // organisation and the whole tenant estate.
                logger.warn("Refused platform-owner action for non-platform tenant $tenantId")
            }
            isPlatform
        }
    }
}
