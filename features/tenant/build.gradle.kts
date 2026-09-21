plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":features:audit"))
    api(project(":features:auth"))
    api(project(":features:roles"))
}
