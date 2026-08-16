package com.farmerxential.agri.core.enums

enum class RoleEnum {
    SUPER_ADMIN,
    ADMIN,
    FARMER,
    EXTENSION_WORKER,
    OFFICE_USER,
    GUEST,
    OWNER
}

/** Spring Security's hasRole()/hasAnyRole() convention: authorities carry a "ROLE_" prefix. */
val RoleEnum.springAuthority: String get() = "ROLE_$name"
