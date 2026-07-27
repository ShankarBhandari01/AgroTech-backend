package com.farmerxential.agri.core.utils

/** Shared 1-indexed page -> SQL OFFSET conversion, clamping both inputs to sane minimums. */
fun paginationOffset(page: Int, limit: Int): Int {
    return (page.coerceAtLeast(1) - 1) * limit.coerceAtLeast(1)
}
