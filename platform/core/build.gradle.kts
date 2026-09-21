// Ports, security, filters, config, notification contracts — the foundation features build on.
//
// Must not see `infra`. That was a cycle until NotificationPayload and RealtimeNotificationPublisher
// moved here and the dispatcher implementation moved out; the module boundary is what keeps it cut.
plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":contracts"))
    api(project(":platform:shared"))
}
