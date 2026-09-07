// Foundation: security, persistence config, filters, notifications, outbound integrations.
//
// Depends on `contracts` and NOT on `app`. This is the rule the architecture ledger asserted by
// hand for the length of the migration; the compiler enforces it from here. Anything in here that
// needs a feature's data reads it through a contract — NotificationDispatcher takes UserDirectory
// and TenantDirectory, the websocket handler takes UserPresence.
dependencies {
    api(project(":contracts"))

    // Google Cloud Storage, for the GCS FileStoragePort adapter.
    //
    // The SDK rather than hand-rolled HTTP against the JSON API: this holds farmers' identity
    // documents, and the parts that would have to be written by hand — token refresh against the
    // metadata server, retry with backoff, resumable uploads — are exactly the parts that fail
    // quietly and lose a file. Pulled in unconditionally but only INSTANTIATED when
    // app.storage.provider=gcs, so a local run neither authenticates nor reaches the network.
    "implementation"("com.google.cloud:google-cloud-storage:2.43.1")
}
