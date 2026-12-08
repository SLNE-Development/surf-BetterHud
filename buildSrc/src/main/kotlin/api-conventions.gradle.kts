plugins {
    id("standard-conventions")
}

dependencies {
    compileOnly(libs.bundles.adventure)

    compileOnly("org.projectlombok:lombok:1.18.48")
    annotationProcessor("org.projectlombok:lombok:1.18.48")

    testCompileOnly("org.projectlombok:lombok:1.18.48")
    testAnnotationProcessor("org.projectlombok:lombok:1.18.48")
}

val archiveName = "betterhud-${project.name}"

tasks.jar {
    archiveBaseName = archiveName
}
