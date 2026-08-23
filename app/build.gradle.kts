// The features, and the only module that produces a runnable jar.
plugins {
    id("org.springframework.boot")
}

dependencies {
    api(project(":platform"))
    api(project(":contracts"))

    // `developmentOnly` is created by the Spring Boot plugin, which only this module applies. It
    // does not extend `implementation`, so the root build's Boot BOM does not reach it and the
    // version-less coordinate below would not resolve — hence the platform repeated here.
    developmentOnly(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    developmentOnly("org.springframework.boot:spring-boot-devtools")
}

// Generates META-INF/build-info.properties, which Spring Boot serves on /actuator/info (already
// exposed). Without it that endpoint returns {} and the only way to tell which build is live is
// `docker ps` on the VM — useless for verifying a deploy or a rollback landed.
//
// `commit` comes from -Pgit.sha, passed by the Dockerfile as a build-arg: the image build has no
// .git directory, so the SHA cannot be read at build time and must be handed in.
springBoot {
    buildInfo {
        properties {
            additional.set(
                mapOf("commit" to (project.findProperty("git.sha")?.toString() ?: "unknown"))
            )
        }
    }
}
