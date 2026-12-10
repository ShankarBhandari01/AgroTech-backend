package com.farmerxential.agri.modules.users.farms.dto.request

import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockHolding
import java.util.UUID

/**
 * One production unit in the nested `farms` array of a create/update farmer payload. Mirrors the
 * farm-specific fields that used to live flat on UpdateFarmerProfileRequest. [details] and
 * [farmCoordinates] arrive as structured values and are serialized to JSON text before persisting
 * — [details] only after being validated against its type. [id] is optional: present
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
    val farmCoordinates: List<Map<String, Double>>? = null,
    /** `CROP` (the default when absent), `FISH` or `LIVESTOCK`. */
    val productionType: String? = null,
    /**
     * Crop **ids**, from `GET /admin-dashboard/crops` — not names.
     *
     * Names were what the old `crops` array held, and a name cannot be joined to `crop_health`,
     * which keys on `crops.id`. Ids also stop a typo becoming a permanent new crop: an unknown id is
     * a 400, whereas free text would have to either invent a reference row or be silently dropped.
     */
    val cropIds: List<UUID>? = null,
    /** Fish capture set (§3.2). Required when [productionType] is FISH, refused otherwise. */
    val fish: FishUnit? = null,
    /** Livestock capture set (§4.1). Required when [productionType] is LIVESTOCK, refused otherwise. */
    val livestock: LivestockHolding? = null
)
