package com.farmerxential.agri.modules.users.drafts.dto.request

import com.fasterxml.jackson.databind.JsonNode

/**
 * A form snapshot on its way in.
 *
 * [payload] is a `JsonNode` rather than a typed DTO on purpose: a draft is incomplete by definition,
 * so any typed shape would have to make every field nullable and validate none of them — which is
 * a DTO that has stopped meaning anything. Validation happens once, at submit, where it already does.
 *
 * [version] is the version the client believes it holds. It is what makes two tabs detectable rather
 * than merely unlucky; a save carrying a stale one is refused, never applied.
 */
data class SaveRegistrationDraftRequest(
    val payload: JsonNode,
    val currentStep: Int = 0,
    val version: Int = 1
)
