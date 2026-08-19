package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.DefaultObservationPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.http.HttpMethod
import java.util.stream.Stream

/**
 * Task 2 of the activity-audit-capture plan: ActionClassifier is a pure (method, resourcePath) ->
 * (actionType, entityType) function. One case per real route family in this codebase, plus the
 * review route (route-specific verb wins over the method) and an unknown route (degrades to the
 * method name rather than losing the row).
 */
class ObservationPolicyClassifyTest {

    @ParameterizedTest(name = "{0} {1} -> {2}/{3}")
    @MethodSource("routeFamilies")
    fun `classifies known route families`(
        method: HttpMethod,
        resourcePath: String,
        expectedAction: String,
        expectedEntity: String
    ) {
        val (actionType, entityType) = DefaultObservationPolicy().classify(method, resourcePath)
        assertEquals(expectedAction, actionType)
        assertEquals(expectedEntity, entityType)
    }

    @Test
    fun `review route classifies as REVIEW, not UPDATE, because the outcome is in the body`() {
        val (actionType, entityType) = DefaultObservationPolicy().classify(
            HttpMethod.PATCH,
            "admin-dashboard/farmers/${java.util.UUID.randomUUID()}/review"
        )
        assertEquals("REVIEW", actionType)
        assertEquals("farmer", entityType)
    }

    @Test
    fun `unknown route falls back to the method name instead of losing the row`() {
        val (actionType, entityType) = DefaultObservationPolicy().classify(HttpMethod.POST, "gis/sentinel/tiles")
        assertEquals("CREATE", actionType)
        assertEquals("gis", entityType)
    }

    companion object {
        @JvmStatic
        fun routeFamilies(): Stream<Arguments> {
            val id = java.util.UUID.randomUUID().toString()
            return Stream.of(
                Arguments.of(HttpMethod.POST, "farmers", "CREATE", "farmer"),
                Arguments.of(HttpMethod.PATCH, "farmers/$id/status", "UPDATE", "farmer"),
                Arguments.of(HttpMethod.POST, "admin-dashboard/users", "CREATE", "user"),
                Arguments.of(HttpMethod.PATCH, "admin-dashboard/users/$id", "UPDATE", "user"),
                Arguments.of(HttpMethod.DELETE, "admin-dashboard/users/$id", "DELETE", "user"),
                Arguments.of(HttpMethod.POST, "interventions", "CREATE", "intervention"),
                Arguments.of(HttpMethod.PATCH, "interventions/$id", "UPDATE", "intervention"),
                Arguments.of(HttpMethod.POST, "admin-dashboard/roles", "CREATE", "role"),
                Arguments.of(HttpMethod.DELETE, "admin-dashboard/roles/$id/permissions/$id", "DELETE", "role"),
                Arguments.of(HttpMethod.POST, "admin-dashboard/regions", "CREATE", "region"),
                Arguments.of(HttpMethod.DELETE, "admin-dashboard/regions/$id", "DELETE", "region"),
                Arguments.of(HttpMethod.POST, "admin-dashboard/specialties", "CREATE", "specialty"),
                Arguments.of(HttpMethod.PATCH, "admin-dashboard/specialties/$id", "UPDATE", "specialty"),
                Arguments.of(HttpMethod.POST, "admin-dashboard/tenants-manage", "CREATE", "tenant"),
                Arguments.of(HttpMethod.PATCH, "admin-dashboard/tenants-manage/$id", "UPDATE", "tenant"),
                Arguments.of(HttpMethod.DELETE, "admin-dashboard/tenants-manage/$id", "DELETE", "tenant"),
                Arguments.of(HttpMethod.POST, "files", "CREATE", "file")
            )
        }
    }
}
