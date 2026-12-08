plugins {
    alias(libs.plugins.conventions.standard)
}

dependencies {
    implementation(project(":api"))
    compileOnly(libs.bundles.adventure)
    compileOnly(libs.bundles.library)

    testImplementation(libs.bundles.library)
    testImplementation(libs.bundles.adventure)
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    compileOnly("me.lucko:jar-relocator:1.7")
}
