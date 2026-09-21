// The features, and the only module that produces a runnable jar.
plugins {
    id("agri.spring-boot-app-conventions")
}

dependencies {
    api(project(":platform:infra"))
    api(project(":contracts"))

    // `developmentOnly` is created by the Spring Boot plugin, which only this module applies.
    developmentOnly(libs.spring.boot.devtools)
}
