package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * A fish farm's capture set — Fisheries & Livestock Framework §3.2. One of these per `farms` row of
 * type FISH, stored in `fish_units` (plus `fish_unit_species` for the multi-select).
 *
 * The site's own GPS, size and photo live on the farm row, not here: a pond is located the same way
 * a maize plot is, and duplicating that would give the same fact two homes.
 *
 * [feedAffordability] is not nullable, and the column is `NOT NULL` to match. §3.4 makes feed the
 * strongest early distress signal there is, so a pond recorded without one is a registration nobody
 * can score.
 *
 * The enums nest here rather than sitting in their own files: ArchitectureRulesTest rule 6 counts
 * top-level declarations only, so this is one compliant file instead of six near-empty ones, and the
 * vocabulary stays where the thing it describes is.
 */
data class FishUnit(
    val cultureSystem: CultureSystem? = null,
    val unitCount: Int? = null,
    val unitSize: String? = null,
    val species: List<Species> = emptyList(),
    val speciesOther: String? = null,
    val stockingQuantity: Int? = null,
    val productionStage: ProductionStage? = null,
    val waterSource: WaterSource? = null,
    val feedType: FishFeedType? = null,
    val feedAffordability: FeedAffordability
) {
    enum class CultureSystem { EARTHEN_POND, CONCRETE_TANK, TARPAULIN_TANK, CAGE_OR_PEN }
    enum class Species { CATFISH, TILAPIA, HETEROCLARIAS, OTHER }
    enum class ProductionStage { FINGERLING, JUVENILE, GROW_OUT, READY_FOR_HARVEST }
    enum class WaterSource { BOREHOLE, WELL, RIVER_CREEK, RAIN_FED, OTHER }
    enum class FishFeedType { COMMERCIAL_FLOATING, COMMERCIAL_SINKING, LOCALLY_FORMULATED, FARM_MADE }
}
