plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))

    testImplementation(testFixtures(project(":platform:core")))
}
