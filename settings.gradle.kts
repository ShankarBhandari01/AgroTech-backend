rootProject.name = "agri-saas-kotlin-backend"

// In dependency order. `contracts` is what features meet on and depends on nothing; platform is
// split so that core cannot see infra, which was a cycle before the dispatcher moved; nothing
// under platform can see `app`.
include(
    ":contracts", ":platform:shared", ":platform:core", ":platform:infra", ":app"
)
