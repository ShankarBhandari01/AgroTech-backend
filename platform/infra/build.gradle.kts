// Adapters: database, storage, websockets, queues, outbound HTTP, notification transports.
plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:core"))
    implementation(project(":contracts"))

    // SDK rather than hand-rolled HTTP: token refresh, retry and resumable upload are the parts
    // that quietly lose a file. Instantiated only when app.storage.provider=gcs.
    implementation(libs.google.cloud.storage)
}
