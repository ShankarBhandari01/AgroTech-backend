plugins { `kotlin-dsl` }

repositories { mavenCentral() }

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.kotlin.allopen)
    implementation(libs.kotlin.serialization.plugin)
    implementation(libs.spring.boot.gradle.plugin)
    implementation(libs.dependency.management.plugin)
    // Puts the generated catalog accessors on the convention scripts' compile classpath.
    implementation(files(libs.javaClass.superclass.protectionDomain.codeSource.location))
}
