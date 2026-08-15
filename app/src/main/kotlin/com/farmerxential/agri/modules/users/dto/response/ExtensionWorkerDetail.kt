package com.farmerxential.agri.modules.users.dto.response

import java.util.UUID

data class ExtensionWorkerDetail(
    val regionId: UUID?,
    val activeCases: Int,
    val specialtyIds: List<UUID>,
)
