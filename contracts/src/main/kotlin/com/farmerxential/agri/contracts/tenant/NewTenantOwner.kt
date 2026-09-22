package com.farmerxential.agri.contracts.tenant

/** The person signing an organisation up, as given on the public form. [password] is plaintext and is hashed on arrival. */
data class NewTenantOwner(
    val firstName: String,
    val lastName: String,
    val email: String,
    val phone: String,
    val password: String,
)
