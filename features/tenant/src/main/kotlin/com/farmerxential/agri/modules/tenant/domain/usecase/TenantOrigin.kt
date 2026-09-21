package com.farmerxential.agri.modules.tenant.domain.usecase

/**
 * Who is asking for an organisation to be created.
 *
 * The axis is deliberately "who", not "what status": the status is one of the things that follows
 * from it. An operator provisioning a customer and a stranger filling in the public form are not
 * the same request wearing a different flag, and every difference between them is downstream of
 * this one fact.
 */
enum class TenantOrigin {
    /** An operator, from the platform console. Authenticated, and trusted with the details. */
    PROVISIONED,

    /** The public sign-up form. Anonymous, and trusted with nothing. */
    SELF_REGISTERED,
}
