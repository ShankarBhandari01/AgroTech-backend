plugins {
    id("agri.kotlin-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":features:auth"))
    api(project(":features:media"))
    api(project(":features:regions"))
    api(project(":features:roles"))
    api(project(":features:specialties"))
    api(project(":features:tenant"))

    testImplementation(project(":features:machinelearning"))
    testImplementation(testFixtures(project(":migrations")))
}
