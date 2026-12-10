package com.farmerxential.agri.modules.users.dto

import java.util.UUID

/** One `created_by` and how many farmers that person registered. See `countFarmersByCreator`. */
data class FarmerCountByCreatorProjection(val createdBy: UUID, val cnt: Long)
