package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * One animal type within a livestock holding — Fisheries & Livestock Framework §4.3.
 *
 * This is the one genuinely 1:N thing in the framework, and it is why livestock needs two tables
 * rather than one: §4.3 wants a count and a feed answer PER type, because a farmer forced off
 * commercial poultry feed while their goats still graze fine is exactly the mixed picture the score
 * has to see. Flattening it to one feed answer per farm would erase that.
 *
 * [feedType] is free text: the framework lists examples per animal ("layer mash", "kitchen waste")
 * rather than a closed set, and the phrasing varies by area.
 */
data class LivestockAnimal(
    val type: AnimalType,
    val count: Int = 0,
    val purpose: Purpose? = null,
    val feedType: String? = null,
    val feedAffordability: FeedAffordability
) {
    enum class AnimalType { POULTRY, GOATS, PIGS, CATTLE, RABBITS }
    enum class Purpose { MEAT, EGGS, BREEDING, DAIRY, MIXED }
}
