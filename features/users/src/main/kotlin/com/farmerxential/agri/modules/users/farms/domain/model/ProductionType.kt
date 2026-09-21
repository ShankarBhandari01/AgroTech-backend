package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * What a row in `farms` actually is. The table kept its name when it stopped being only about land;
 * this column is what tells a catfish pond from a maize plot.
 *
 * A farmer's farming type is DERIVED from the distinct values across their units — "mixed" is what
 * more than one of these means, and is deliberately not a fourth constant. A stored copy on
 * farmer_profiles would go stale the moment somebody adds a pond.
 */
enum class ProductionType { CROP, FISH, LIVESTOCK }
