plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":features:audit"))
    api(project(":features:roles"))

    testImplementation(project(":features:tenant"))
    testImplementation(testFixtures(project(":platform:core")))
}
