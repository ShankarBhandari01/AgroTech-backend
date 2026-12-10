// Ports, security, filters, config, notification contracts — the foundation features build on.
//
// Must not see `infra`. That was a cycle until NotificationPayload and RealtimeNotificationPublisher
// moved here and the dispatcher implementation moved out; the module boundary is what keeps it cut.
plugins {
    id("agri.kotlin-conventions")
    `java-test-fixtures`
}

dependencies {
    implementation(project(":contracts"))
    api(project(":platform:shared"))

    // testFixtures does not inherit the module's own implementation deps; the fixture's signature
    // exposes Jackson's TypeReference, so it is api here.
    testFixturesApi(libs.jackson2.module.kotlin)
}
