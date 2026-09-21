plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":features:audit"))
    testImplementation(testFixtures(project(":migrations")))
}
