package com.farmerxential.agri.modules.users.farms.dto.request

/**
 * One plot in the nested `farms` array of a create/update farmer payload. Mirrors the farm-specific
 * fields that used to live flat on UpdateFarmerProfileRequest. [crops] and [farmCoordinates] arrive
 * as structured values and are serialized to JSON text before persisting. [id] is optional: present
 * when editing an existing plot, null when adding a new one (lets the "Add Another Farm" flow and
 * edits share one array shape).
 */
data class FarmRequest(
    val id: String? = null,
    val regionId: String? = null,
    val farmSize: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val location: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val landTenure: String? = null,
    val farmPhoto: String? = null,
    val crops: List<String>? = null,
    val farmCoordinates: List<Map<String, Double>>? = null
)
