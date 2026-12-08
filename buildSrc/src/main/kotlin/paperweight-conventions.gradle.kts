plugins {
    id("standard-conventions")
    id("io.papermc.paperweight.userdev")
}

dependencies {
    compileOnly(project(":api"))
    compileOnly(project(":api:bukkit-api"))
}

paperweight {
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(
            if (project.name.startsWith("v1_21_")) 21 else 25
        )
    }
}