import net.fabricmc.loom.build.nesting.NestableJarGenerationTask
import net.fabricmc.loom.build.nesting.JarNester
import net.fabricmc.loom.util.Constants
import org.apache.commons.codec.digest.DigestUtils
import org.eclipse.jgit.api.Git

plugins {
    java
    `maven-publish`
    id("dev.architectury.loom") // Version declared in buildSrc
}

val implementationVersion: String by project
val versionMc: String by project
val versionForge: String by project
val versionForgifiedFabricLoader: String by project

val forkRevision: String by project

val META_PROJECTS: List<String> = listOf(
    "deprecated",
    "fabric-api-bom",
    "fabric-api-catalog"
)
val DEV_ONLY_MODULES: List<String> = listOf(
    "fabric-gametest-api-v1"
)

ext["getSubprojectVersion"] = object : groovy.lang.Closure<Unit>(this) {
    fun doCall(project: Project): String {
        return getSubprojectVersion(project)
    }
}
ext["moduleDependencies"] = object : groovy.lang.Closure<Unit>(this) {
    fun doCall(project: Project, depNames: List<String>) {
        moduleDependencies(project, depNames)
    }
}
ext["testDependencies"] = object : groovy.lang.Closure<Unit>(this) {
    fun doCall(project: Project, depNames: List<String>) {
        testDependencies(project, depNames)
    }
}

val upstreamVersion = version

ext["upstreamVersion"] = upstreamVersion

version = "$upstreamVersion+$implementationVersion-$forkRevision+$versionMc"
println("Version: $version")

allprojects {
    apply(plugin = "maven-publish")

    group = "org.sinytra.forgified-fabric-api"

    if (project.name in META_PROJECTS) {
        return@allprojects
    }

    apply(plugin = "java-library")
    apply(plugin = "dev.architectury.loom")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(21))
        withSourcesJar()
    }

    repositories {
        mavenCentral()
        maven {
            name = "FabricMC"
            url = uri("https://maven.fabricmc.net")
        }
        maven {
            name = "Mojank"
            url = uri("https://libraries.minecraft.net/")
        }
        maven {
            name = "NeoForged"
            url = uri("https://maven.neoforged.net/releases")
        }
        maven {
            name = "Sinytra"
            url = uri("https://maven.su5ed.dev/releases")
        }
    }

    dependencies {
        minecraft(group = "com.mojang", name = "minecraft", version = versionMc)
        neoForge(group = "net.neoforged", name = "neoforge", version = versionForge)
        mappings(loom.layered {
            officialMojangMappings {
                nameSyntheticMembers = true
            }
        })
    }

    // Run this task after updating minecraft to regenerate any required resources
    tasks.register("generateResources") {

    }
}

dependencies {
    // Include Forgified Fabric Loader
    include("org.sinytra:forgified-fabric-loader:$versionForgifiedFabricLoader:full")
    compileOnly("org.sinytra:forgified-fabric-loader:$versionForgifiedFabricLoader")
    runtimeOnly("org.sinytra:forgified-fabric-loader:$versionForgifiedFabricLoader:full")
}

val processIncludedJars by tasks.registering(NestableJarGenerationTask::class) {
    from(configurations.getByName(Constants.Configurations.INCLUDE_INTERNAL))
    outputDirectory.set(layout.buildDirectory.dir(name))
}

tasks {
    named<Jar>("jar") {
        val nestedJars = files(fileTree(processIncludedJars.flatMap { it.outputDirectory }))
        nestedJars.builtBy(processIncludedJars)
        inputs.files(nestedJars)

        doLast {
            JarNester.nestJars(
                nestedJars.files,
                archiveFile.get().asFile,
                loom.platform.get(),
                project.logger
            )
        }
    }

    withType<JavaCompile> {
        options.release = 21
    }
}

// Subprojects

allprojects {
    if (project.name in META_PROJECTS) {
        return@allprojects
    }

    tasks.register("generate") {
        group = "sinytra"
    }

    // Setup must come before generators
    apply(plugin = "ffapi.neo-setup")
    apply(plugin = "ffapi.neo-conversion")
    apply(plugin = "ffapi.neo-entrypoint")
    apply(plugin = "ffapi.package-info")

    allprojects.forEach { p ->
        if (!META_PROJECTS.contains(p.name)) {
            loom.mods.register(p.name) {
                sourceSet(p.sourceSets.main.get())
            }
    
            if (p.file("src/testmod").exists() || p.file("src/testmodClient").exists()) {
                loom.mods.register(p.name + "-testmod") {
                    sourceSet(p.sourceSets.getByName("testmod"))
                }
            }
        }
    }

    tasks.named<Jar>("sourcesJar") {
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }

    publishing {
        publications {
            register<MavenPublication>("mavenJava") {
                from(components["java"])
            }
        }
    }

    if (project != rootProject) {
        configurations {
            apiElements {
                setExtendsFrom(emptySet())
            }
            runtimeElements {
                setExtendsFrom(emptySet())
            }
        }
    }
}

loom.runs {
    listOf("client", "server").forEach { run ->
        named(run) {
            mods.addAll(loom.mods.filterNot { it.name.contains("test") })
        }   
    }
}

dependencies {
	afterEvaluate {
		subprojects.forEach { proj ->
			if (proj.name in META_PROJECTS) {
				return@forEach
			}

			include(api(project(proj.path, "namedElements"))!!)
			"testmodImplementation"(proj.sourceSets.getByName("testmod").output)
		}
	}
}

val git: Git? = runCatching { Git.open(rootDir) }.getOrNull()

fun getSubprojectVersion(project: Project): String {
    // Get the version from the gradle.properties file
    val version = properties["${project.name}-version"] as? String
        ?: throw NullPointerException("Could not find version for " + project.name)

    // Generated metadata differs from upstream even when the module source has not changed.
    val path = project.projectDir.relativeTo(rootDir).invariantSeparatorsPath
    val commit = git?.log()?.addPath(path)?.setMaxCount(1)?.call()?.firstOrNull()
    val revision = commit?.name?.take(8) ?: "local"
    return "$version+$revision${DigestUtils.sha256Hex(versionMc).take(2)}-$forkRevision"
}

fun moduleDependencies(project: Project, depNames: List<String>) {
    val deps = depNames.map { project.dependencies.project(":$it", "namedElements") }

    project.dependencies {
        deps.forEach {
            api(it)
            implementation(it)
        }
    }
}

fun testDependencies(project: Project, depNames: List<String>) {
    val deps = depNames.map { project.dependencies.project(":$it", "namedElements") }

    project.dependencies {
        deps.forEach {
            "testmodImplementation"(it)
        }
    }
}
