package com.farmerxential.agri.modules.gis.controller

import com.farmerxential.agri.core.security.Authz
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam

@Tag(name = "GIS & Satellite Telemetry", description = "XYZ tile rendering for Sentinel-2 satellite imagery")
@RequestMapping("/gis/sentinel")
interface SentinelTileApi {

    @Operation(summary = "Render 256x256 PNG XYZ Sentinel-2 satellite imagery tile")
    @PreAuthorize(Authz.MAP_READ)
    @GetMapping("/tiles/{z}/{x}/{y}.png", produces = [MediaType.IMAGE_PNG_VALUE])
    suspend fun tile(
        @PathVariable z: Int,
        @PathVariable x: Int,
        @PathVariable y: Int,
        @RequestParam(defaultValue = "truecolor") layer: String,
        @RequestParam(required = false) date: String?,
        @AuthenticationPrincipal jwt: Jwt?
    ): ResponseEntity<ByteArray>
}
