package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * A livestock keeper's capture set — Fisheries & Livestock Framework §4.1. One of these per `farms`
 * row of type LIVESTOCK, stored in `livestock_holdings`, with [animals] in `livestock_animals`.
 *
 * The holding-level answers (housing, water, vet access, recent losses) are asked once for the whole
 * holding; count and feed are asked per animal type. That split is the framework's, not ours, and it
 * is why this is two tables — see [LivestockAnimal].
 */
data class LivestockHolding(
    val animals: List<LivestockAnimal> = emptyList(),
    val housingSystem: HousingSystem? = null,
    val waterAccess: WaterAccess? = null,
    val veterinaryAccess: VeterinaryAccess? = null,
    val recentLosses: RecentLosses? = null
) {
    /** §4.1: any recent deaths or losses, and the cause if it is known. */
    data class RecentLosses(val count: Int = 0, val cause: LossCause = LossCause.UNKNOWN)

    enum class HousingSystem { FREE_RANGE, SEMI_INTENSIVE, INTENSIVE }
    enum class WaterAccess { RELIABLE, UNRELIABLE }
    enum class VeterinaryAccess { VET_AND_VACCINES, VACCINES_ONLY, NONE }
    enum class LossCause { DISEASE, FLOOD, THEFT, UNKNOWN }
}
