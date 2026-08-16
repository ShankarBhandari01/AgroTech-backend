rootProject.name = "agri-saas-kotlin-backend"

// Three modules, in dependency order. The point of the split is that `platform` CANNOT see
// `app`: the architecture ledger asserted that rule for the length of the migration, and from
// here the compiler enforces it. `contracts` is what features are allowed to meet on, so it
// depends on nothing at all.
include(":contracts", ":platform", ":app")
