plugins {
    alias(libs.plugins.conventions.standard)
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

val minecraft = property("minecraft_version")!!.toString()

dependencies {
    fun searchAll(target: Project) {
        val sub = target.subprojects
        if (sub.isNotEmpty()) sub.forEach {
            searchAll(it)
        } else dokka(target)
    }
    searchAll(rootProject)
}

val javadocJar = tasks.register<Jar>("javadocJar") {
    dependsOn(tasks.dokkaGenerate)
    archiveClassifier = "javadoc"
    from(layout.buildDirectory.dir("dokka/html").orNull?.asFile)
}

runPaper {
    disablePluginJarDetection()
}

val bukkit = project("bootstrap:bukkit")
val fabric = project("bootstrap:fabric")
val velocity = project("bootstrap:velocity")

tasks.register("pluginJar") {
    dependsOn(bukkit.tasks.build)
}
tasks.register("fabricJar") {
    dependsOn(fabric.tasks.build)
}
tasks.register("velocityJar") {
    dependsOn(velocity.tasks.build)
}

tasks {
    runServer {
        version(minecraft)
        pluginJars(bukkit.tasks.named<Jar>("shadowJar").flatMap {
            it.archiveFile
        })
        pluginJars(fileTree("plugins"))
        downloadPlugins {
            hangar("ViaVersion", "5.12.0")
            hangar("ViaBackwards", "5.12.0")
            hangar("PlaceholderAPI", "2.12.3")
            hangar("Skript", "2.16.2")
        }
    }
    build {
        dependsOn(
            bukkit.tasks.build,
            fabric.tasks.build,
            velocity.tasks.build
        )
        finalizedBy(
            javadocJar
        )
    }
}
