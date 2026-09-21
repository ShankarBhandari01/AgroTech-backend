package com.farmerxential.agri.infra

import com.farmerxential.agri.infra.ml.dto.PythonCropHealthResponse
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Deserialization against payloads captured verbatim from the running ML service.
 *
 * `@JsonIgnoreProperties(ignoreUnknown = true)` means a field declared at the wrong nesting level
 * fails silently as a null rather than as an error — which is exactly how the previous DTO read
 * `disease_type` and `ndvi` from the top level of a response that nests them, on every real call,
 * unnoticed. A parsing test is the only thing that catches that class of bug.
 */
class PythonMlResponseParsingTest {

    private val mapper = ObjectMapper().registerKotlinModule()

    private val realPredictionJson = """
    {
      "field_id": "coldstart-10.8500-7.6600",
      "prediction_id": 10482,
      "model_version": "n4215@2022-09-10..2026-06-22",
      "feature_source": "precomputed",
      "features_computed_at": "2026-08-11T02:14:03Z",
      "crop_type": "Maize",
      "phenology_stage": "Grain Fill",
      "prediction": 1,
      "priority_label": "Medium Priority",
      "risk_score_percent": 48.9,
      "probabilities": { "low": 0.672, "medium": 0.192, "high": 0.137 },
      "probabilities_of": "vegetation hazard (peer-relative canopy stress, 30-day horizon)",
      "top_risk_factors": ["Crop Health Index 36/100 — Stressed", "No irrigation available"],
      "inference": {
        "risk_level": "ELEVATED",
        "dominant_hazard": "disease",
        "probability": 0.574,
        "primary_drivers": ["Crop Health Index 36/100 — Stressed"],
        "model_contributed": true
      },
      "risk_assessment": {
        "risk_score": 48.9,
        "expected_loss_usd": 217.55,
        "value_at_risk_usd": 737.5,
        "hazard": { "drought": 0.0, "disease": 0.444, "heat": 0.0, "vegetation": 0.233,
                    "combined": 0.574, "dominant": "disease" },
        "vulnerability": { "score": 0.713, "coping_capacity": 0.287,
                           "gaps": ["has_irrigation", "has_extension_access", "received_credit"] }
      },
      "crop_health": { "score": 36.2, "vigour": 0.335, "moisture": 0.206,
                       "anomaly": 0.556, "status": "Stressed" },
      "spatiotemporal_indices": { "ndvi": 0.31, "ndwi": -0.077, "evi": 0.219, "vci": 33.5,
                                  "canopy_stress_status": "Stressed",
                                  "source": "sentinel-2", "sensing_date": "2026-08-06" },
      "microclimate_metrics": { "water_satisfaction_30d": 1.0, "water_deficit_30d_mm": 0.0,
                                "longest_dry_spell_days": 1, "rainfall_anomaly_30d_mm": 67.4,
                                "heat_stress_days": 0, "cumulative_dsv": 8,
                                "spray_threshold_reached": false, "gdd_since_onset": 1088.8 },
      "recommended_action": "Blight severity is accumulating on Maize at Grain Fill.",
      "created_at": "2026-08-11T09:16:52.059235"
    }
    """.trimIndent()

    @Test
    fun `parses a real prediction response including every nested block`() {
        val r = mapper.readValue(realPredictionJson, PythonMlResponse::class.java)

        assertEquals(48.9, r.risk_score_percent)
        assertEquals(10482L, r.prediction_id)
        assertEquals("n4215@2022-09-10..2026-06-22", r.model_version)
        assertEquals("precomputed", r.feature_source)
        assertEquals("Grain Fill", r.phenology_stage)

        assertEquals("ELEVATED", r.inference?.risk_level)
        assertEquals("disease", r.inference?.dominant_hazard)
        assertTrue(r.inference?.model_contributed == true)

        assertEquals(0.444, r.risk_assessment?.hazard?.disease)
        assertEquals(0.233, r.risk_assessment?.hazard?.vegetation)
        assertEquals(217.55, r.risk_assessment?.expected_loss_usd)
        assertEquals(3, r.risk_assessment?.vulnerability?.gaps?.size)

        assertEquals(36.2, r.crop_health?.score)
        assertEquals(0.31, r.spatiotemporal_indices?.ndvi)
        assertEquals("sentinel-2", r.spatiotemporal_indices?.source)
        assertEquals(8, r.microclimate_metrics?.cumulative_dsv)
        assertFalse(r.microclimate_metrics?.spray_threshold_reached ?: true)
        assertEquals(0.672, r.probabilities?.get("low"))
    }

    @Test
    fun `a new root-level field from the ML service is ignored, not fatal`() {
        // `probabilities_of` is undeclared here on purpose. The ML service added it, and this
        // asserts the DTO's @JsonIgnoreProperties(ignoreUnknown = true) absorbs it — with a raw
        // strict ObjectMapper, which is a harder test than the Spring-configured one production
        // uses. Additive fields at the ROOT are safe; that is what makes them the safe place to add.
        val r = mapper.readValue(realPredictionJson, PythonMlResponse::class.java)
        assertEquals(48.9, r.risk_score_percent)
    }

    @Test
    fun `probabilities must stay numeric because it binds to a Map of Double`() {
        // The constraint that matters, stated as a test rather than a comment. `probabilities` is
        // `Map<String, Double>`, so a string entry inside it is NOT an unknown property that
        // ignoreUnknown skips — it is a value that cannot coerce, and FastApiMlClientImpl would
        // catch the exception and silently serve its FALLBACK on every prediction.
        val withStringInsideProbabilities = realPredictionJson.replace(
            """"probabilities": { "low": 0.672, "medium": 0.192, "high": 0.137 }""",
            """"probabilities": { "low": 0.672, "medium": 0.192, "high": 0.137, "of": "text" }""",
        )
        assertThrows(Exception::class.java) {
            mapper.readValue(withStringInsideProbabilities, PythonMlResponse::class.java)
        }
    }

    @Test
    fun `convenience accessors read through the nesting`() {
        val r = mapper.readValue(realPredictionJson, PythonMlResponse::class.java)

        // These are the exact two fields the old flat DTO declared at the top level and so always
        // read as null from a real response.
        assertEquals("disease", r.dominantHazard)
        assertEquals(0.31, r.ndvi)

        assertEquals("ELEVATED", r.riskLevel)
        assertEquals(36.2, r.cropHealthScore)
        assertEquals(217.55, r.expectedLossUsd)
        assertEquals(0.574, r.confidence)
    }

    @Test
    fun `convenience accessors stay out of the serialized payload`() {
        // The result object is persisted into farmer_predictions.result and broadcast over the
        // WebSocket verbatim, so a stray computed getter would silently change the wire format.
        val json = mapper.writeValueAsString(
            mapper.readValue(realPredictionJson, PythonMlResponse::class.java)
        )
        listOf("dominantHazard", "riskLevel", "cropHealthScore", "expectedLossUsd", "confidence")
            .forEach { assertFalse(json.contains("\"$it\""), "computed getter $it leaked into JSON") }
        assertTrue(json.contains("\"dominant_hazard\""))
    }

    @Test
    fun `parses an unavailable crop-health response without inventing an index`() {
        val json = """{"available": false, "reason": "Sentinel credentials not configured"}"""

        val r = mapper.readValue(json, PythonCropHealthResponse::class.java)

        assertFalse(r.available)
        assertNull(r.crop_health)
        assertEquals("Sentinel credentials not configured", r.reason)
    }

    @Test
    fun `parses an available crop-health response`() {
        val json = """
        {
          "available": true,
          "crop_health": {"score": 63.1, "vigour": 0.71, "moisture": 0.52,
                          "anomaly": 0.55, "status": "Marginal"},
          "observed": {"ndvi": 0.44, "ndwi": 0.11, "evi": 0.33},
          "sensing_date": "2026-08-06",
          "baseline": {"kind": "self_history_12m", "observations": 10}
        }
        """.trimIndent()

        val r = mapper.readValue(json, PythonCropHealthResponse::class.java)

        assertTrue(r.available)
        assertEquals(63.1, r.crop_health?.score)
        assertEquals("Marginal", r.crop_health?.status)
        assertEquals(0.44, r.observed?.get("ndvi"))
        assertEquals("self_history_12m", r.baseline?.get("kind"))
    }
}
