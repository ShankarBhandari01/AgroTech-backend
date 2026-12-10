package com.farmerxential.agri.infra.ml.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class PythonSpectralIndices(
    val ndvi: Double? = null,
    /** The B08/B11 formula, i.e. NDMI. Kept under this name for wire compatibility. */
    val ndwi: Double? = null,
    val evi: Double? = null,
    val vci: Double? = null,
    val canopy_stress_status: String? = null,
    /** "sentinel-2" or "unavailable". Nothing is synthesised to fill a gap. */
    val source: String? = null,
    val sensing_date: String? = null
)
