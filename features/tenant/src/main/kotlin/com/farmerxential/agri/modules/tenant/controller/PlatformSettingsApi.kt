package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.tenant.domain.model.PlatformSettings
import com.farmerxential.agri.modules.tenant.dto.request.UpdatePlatformSettingsRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping

/**
 * Platform-wide switches, editable only by an admin **of the platform tenant**.
 *
 * Authz.PLATFORM_OWNER rather than ADMINS: every tenant seeds its own OWNER, and a tenant admin can
 * mint a role called SUPER_ADMIN inside their own organisation. What cannot be forged is which
 * tenant the JWT was signed for, which is what that check reads. A customer must not be able to
 * switch off a fraud control that examines their own data.
 */
@Tag(name = "Platform Settings", description = "Switches that apply across every tenant")
@RequestMapping("/admin-dashboard/platform-settings")
interface PlatformSettingsApi {

    @Operation(summary = "Read the platform-wide settings")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @GetMapping
    suspend fun get(): ApiResponse<PlatformSettings>

    @Operation(summary = "Update the platform-wide settings")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @PatchMapping
    suspend fun update(@Valid @RequestBody request: UpdatePlatformSettingsRequest): ApiResponse<PlatformSettings>
}
