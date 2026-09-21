// Foundation: security, persistence config, filters, notifications, outbound integrations.
//
// Depends on `contracts` and NOT on `app`. This is the rule the architecture ledger asserted by
// hand for the length of the migration; the compiler enforces it from here. Anything in here that
// needs a feature's data reads it through a contract — NotificationDispatcher takes UserDirectory
// and TenantDirectory, the websocket handler takes UserPresence.
plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":contracts"))

    // SDK rather than hand-rolled HTTP: token refresh, retry and resumable upload are the parts
    // that quietly lose a file. Instantiated only when app.storage.provider=gcs.
    implementation(libs.google.cloud.storage)
}
