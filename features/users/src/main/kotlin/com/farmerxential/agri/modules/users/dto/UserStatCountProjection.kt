package com.farmerxential.agri.modules.users.dto

/**
 * One (metric, count) row from the consolidated directory-stats query. Scalar cards use metric keys
 * 'total' | 'active' | 'disabled' | 'pendingReview'; per-role counts use 'role:<ROLE_NAME>'.
 */
data class UserStatCountProjection(val metric: String, val cnt: Long)
