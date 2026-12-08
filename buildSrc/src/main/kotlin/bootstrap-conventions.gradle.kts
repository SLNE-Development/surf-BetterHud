plugins {
    id("standard-conventions")
}

val shade = configurations.create("shade")

configurations.implementation {
    extendsFrom(shade)
}

sourceSets {
    main {
        resources {
            srcDirs(rootDir.resolve("common-resources"))
        }
    }
}

dependencies {
    compileOnly(libs.bundles.library)
    compileOnly(shade("me.lucko:jar-relocator:1.7") {
        exclude("org.ow2.asm")
    })

    shade(project(":dist")) { isTransitive = false }
    shade(project(":api")) { isTransitive = false }
    shade(libs.betterCommand) { isTransitive = false }
}
