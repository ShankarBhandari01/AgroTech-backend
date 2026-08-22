package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * Whether a farmer can keep feeding what they keep.
 *
 * Top-level rather than nested inside [FishUnit] or [LivestockAnimal] because both ask it — the
 * Fisheries & Livestock Framework treats feed as one cross-cutting signal (§3.4, §4.3), not two
 * unrelated questions that happen to share a name.
 *
 * Declared worst-last on purpose. The ML service takes the worst answer a farmer gave across all
 * their enterprises, and this ordering is what lets that be a max rather than a lookup table.
 */
enum class FeedAffordability { AFFORD, STRUGGLING, CANNOT }
