plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))

    testImplementation(project(":features:tenant"))
    testImplementation(testFixtures(project(":platform:core")))
}
