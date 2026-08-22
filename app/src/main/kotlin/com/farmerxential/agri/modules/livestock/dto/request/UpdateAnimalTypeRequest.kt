package com.farmerxential.agri.modules.livestock.dto.request

import java.math.BigDecimal

/** Both optional: renaming and re-weighting are independent edits. */
data class UpdateAnimalTypeRequest(
    val name: String? = null,
    val tluFactor: BigDecimal? = null
)
