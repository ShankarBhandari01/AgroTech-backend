plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    implementation(project(":contracts"))

    testImplementation(testFixtures(project(":platform:core")))
}
