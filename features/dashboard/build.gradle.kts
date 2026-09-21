plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":features:alerts"))
    api(project(":features:auth"))
    api(project(":features:crops"))
    api(project(":features:interventions"))
    api(project(":features:machinelearning"))
    api(project(":features:regions"))
    api(project(":features:specialties"))
    api(project(":features:users"))

    testImplementation(testFixtures(project(":platform:core")))
}
