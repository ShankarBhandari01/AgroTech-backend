package com.farmerxential.agri.audit

import com.farmerxential.agri.core.observability.DefaultObservationPolicy
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.springframework.http.HttpMethod

/**
 * Which reads become audit rows.
 *
 * The rejections matter more than the admissions here. Recording a list endpoint or a dashboard
 * widget turns a page load into a handful of rows and a polling dashboard into thousands a day —
 * on a VM with roughly 12 GB of disk free, and inside a table whose whole value is that somebody
 * can find the row they need in it.
 */
class ObservationPolicyViewLogTest {

    private val id = "7830aa3f-257e-44bf-a195-9b349366ea4d"

    @Test
    fun `reading one identified record is recorded`() {
        assertAll(
            { assertThat(DefaultObservationPolicy().shouldRecordView("farmers/$id")).isTrue() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("admin-dashboard/users/$id")).isTrue() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("interventions/$id")).isTrue() },
        )
    }

    @Test
    fun `listing records is not`() {
        assertAll(
            { assertThat(DefaultObservationPolicy().shouldRecordView("farmers")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("interventions")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("admin-dashboard/users")).isFalse() },
        )
    }

    @Test
    fun `dashboard widgets are not`() {
        // These are polled. Recorded, they would drown every row anyone actually wants.
        assertAll(
            { assertThat(DefaultObservationPolicy().shouldRecordView("admin-dashboard/stats")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("admin-dashboard/overview")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("admin-dashboard/weather-today")).isFalse() },
        )
    }

    /**
     * The health check runs every fifteen seconds and the uptime monitor every five minutes. Left
     * unrecorded by accident, that is over five thousand rows a day saying the machine is still on.
     */
    @Test
    fun `health and audit endpoints are never recorded`() {
        assertAll(
            { assertThat(DefaultObservationPolicy().shouldRecordView("actuator/health")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("actuator/info")).isFalse() },
            // Reading the audit log must not itself fill the audit log.
            { assertThat(DefaultObservationPolicy().shouldRecordView("audit-logs")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("audit-logs/$id")).isFalse() },
        )
    }

    @Test
    fun `a sub-collection under a record is a list, not a record`() {
        // `farmers/<id>/farms` returns many farms; the trailing segment is a collection name.
        assertThat(DefaultObservationPolicy().shouldRecordView("farmers/$id/farms")).isFalse()
    }

    @Test
    fun `an empty or malformed path is not recorded`() {
        assertAll(
            { assertThat(DefaultObservationPolicy().shouldRecordView("")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("/")).isFalse() },
            { assertThat(DefaultObservationPolicy().shouldRecordView("farmers/not-a-uuid")).isFalse() },
        )
    }

    /**
     * The classifier and the policy have to agree. A read that the policy admits but the classifier
     * labels with a raw HTTP verb produces a row reading "GET", which is the exact defect this
     * feature exists to remove.
     */
    @Test
    fun `an admitted read is classified as a VIEW, not as its HTTP method`() {
        val (actionType, entityType) = DefaultObservationPolicy().classify(HttpMethod.GET, "farmers/$id")

        assertThat(actionType).isEqualTo("VIEW")
        assertThat(entityType).isEqualTo("farmer")
    }
}
