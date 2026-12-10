plugins {
    id("agri.kotlin-conventions")
    id("org.springframework.boot")
}

// Serves /actuator/info, which is the only way to tell which build is live. `commit` comes from
// -Pgit.sha because the image build has no .git to read it from.
springBoot {
    buildInfo {
        properties {
            additional.set(mapOf("commit" to (project.findProperty("git.sha")?.toString() ?: "unknown")))
        }
    }
}
