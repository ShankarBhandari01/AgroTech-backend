rootProject.name = "agri-saas-kotlin-backend"

include(":contracts", ":migrations", ":platform:shared", ":platform:core", ":platform:infra")

include(
    ":features:alerts",
    ":features:audit",
    ":features:auth",
    ":features:crops",
    ":features:dashboard",
    ":features:field",
    ":features:gis",
    ":features:interventions",
    ":features:livestock",
    ":features:machinelearning",
    ":features:media",
    ":features:notifications",
    ":features:regions",
    ":features:roles",
    ":features:specialties",
    ":features:systemhealth",
    ":features:tenant",
    ":features:users",
    ":features:weather",
)

include(":app")
