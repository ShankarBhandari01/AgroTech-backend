// Composition root: AgriApplication, the migrations and the configuration. No feature code.
plugins {
    id("agri.spring-boot-app-conventions")
}

dependencies {
    // The schema travels with the jar; Flyway finds db/migration on the classpath.
    implementation(project(":migrations"))

    implementation(project(":features:alerts"))
    implementation(project(":features:audit"))
    implementation(project(":features:auth"))
    implementation(project(":features:crops"))
    implementation(project(":features:dashboard"))
    implementation(project(":features:field"))
    implementation(project(":features:gis"))
    implementation(project(":features:interventions"))
    implementation(project(":features:livestock"))
    implementation(project(":features:machinelearning"))
    implementation(project(":features:media"))
    implementation(project(":features:notifications"))
    implementation(project(":features:regions"))
    implementation(project(":features:roles"))
    implementation(project(":features:specialties"))
    implementation(project(":features:systemhealth"))
    implementation(project(":features:tenant"))
    implementation(project(":features:users"))
    implementation(project(":features:weather"))

    // `developmentOnly` is created by the Spring Boot plugin, which only this module applies.
    developmentOnly(libs.spring.boot.devtools)
}
