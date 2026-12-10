package com.farmerxential.agri.modules.users.farms.domain.model

import java.util.UUID

/**
 * One animal type within a livestock holding — Fisheries & Livestock Framework §4.3.
 *
 * This is the one genuinely 1:N thing in the framework, and it is why livestock needs two tables
 * rather than one: §4.3 wants a count and a feed answer PER type, because a farmer forced off
 * commercial poultry feed while their goats still graze fine is exactly the mixed picture the score
 * has to see. Flattening it to one feed answer per farm would erase that.
 *
 * [animalTypeId] references the `animal_types` catalogue rather than naming an enum constant. The
 * type is not just a label: each row there carries the tropical-livestock-unit factor the score
 * converts a mixed herd with, so a type that exists is a type the model can weigh. A hardcoded enum
 * meant a farmer keeping ducks could not be recorded at all.
 *
 * [feedType] stays free text: the framework lists examples per animal ("layer mash", "kitchen
 * waste") rather than a closed set, and the phrasing varies by area.
 */
data class LivestockAnimal(
    val animalTypeId: UUID,
    val count: Int = 0,
    val purpose: Purpose? = null,
    val feedType: String? = null,
    val feedAffordability: FeedAffordability
) {
    /**
     * What the animals are kept FOR — a closed classification the model reasons over, unlike the
     * animal type itself. An admin-added sixth purpose would be a value nothing knows how to weigh.
     */
    enum class Purpose { MEAT, EGGS, BREEDING, DAIRY, MIXED }
}
