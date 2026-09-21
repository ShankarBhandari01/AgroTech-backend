package com.farmerxential.agri.core.enums

enum class PermissionEnum(val value: String) {
    ALL("*:*"),
    USERS_MANAGE("users:manage"),
    USERS_READ("users:read"),
    ROLES_MANAGE("roles:manage"),
    ROLES_READ("roles:read"),
    FARMERS_REVIEW("farmers:review"),
    FARMERS_MANAGE("farmers:manage"),
    FARMERS_CREATE("farmers:create"),
    FARMERS_READ("farmers:read"),
    FARMERS_UPDATE("farmers:update"),
    FARMERS_DELETE("farmers:delete"),
    SETTINGS_MANAGE("settings:manage"),
    SETTINGS_READ("settings:read")
}
