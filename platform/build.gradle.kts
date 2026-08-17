// Foundation: security, persistence config, filters, notifications, outbound integrations.
//
// Depends on `contracts` and NOT on `app`. This is the rule the architecture ledger asserted by
// hand for the length of the migration; the compiler enforces it from here. Anything in here that
// needs a feature's data reads it through a contract — NotificationDispatcher takes UserDirectory
// and TenantDirectory, the websocket handler takes UserPresence.
dependencies {
    api(project(":contracts"))
}
