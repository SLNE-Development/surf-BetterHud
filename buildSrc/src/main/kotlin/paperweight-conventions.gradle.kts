plugins {
    id("standard-conventions")
    id("io.papermc.paperweight.userdev")
}

dependencies {
    compileOnly(project(":api"))
    compileOnly(project(":api:bukkit-api"))
    // The clock observer is an internal implementation bridge, not a BetterHud API.
    // dist is already packaged by bootstrap; do not shade it into individual NMS adapters.
    compileOnly(project(":dist"))
}

paperweight {
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(
            if (project.name.startsWith("v1_21_")) 21 else 25
        )
    }
}