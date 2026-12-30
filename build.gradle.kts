// Modified for NeoForge 26.3 by BlueFunny and OpenAI Codex on 2026-12-29.
import org.apache.commons.codec.digest.DigestUtils
import org.sinytra.ffapi.task.MergeAccessTransformersTask
import org.sinytra.ffapi.task.MergeInterfaceInjectionTask
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    java
    `maven-publish`
    id("net.neoforged.moddev") // Version declared in buildSrc
}

val implementationVersion: String by project
val forkRevision: String by project
val versionMc: String by project
val versionNeoForge: String by project
val versionForgifiedFabricLoader: String by project

val META_PROJECTS: List<String> = listOf(
    "deprecated",
    "internal",
    "fabric-api-bom",
    "fabric-api-catalog"
)

ext["getSubprojectVersion"] = object : groovy.lang.Closure<String>(this) {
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

version = "$version+$versionMc+$implementationVersion-$forkRevision"

// Root runs get the interfaces from FFAPI's mixins, like in production. Applying the module data to
// the root binary can bake generic type arguments into class names. Still merge and publish the data.
val moduleInterfaceInjectionData: Configuration = configurations.create("moduleInterfaceInjectionData") {
    isCanBeConsumed = false
    isCanBeResolved = true
}
afterEvaluate {
    val source = configurations.getByName("interfaceInjectionData").attributes
    moduleInterfaceInjectionData.attributes {
        source.keySet().forEach { key ->
            @Suppress("UNCHECKED_CAST")
            attribute(key as Attribute<Any>, source.getAttribute(key)!!)
        }
    }
}
val ENABLE_RECOMP_FOR = listOf(
    "fabric-data-attachment-api-v1",
    // runDatagen: the binary interface injector breaks generic injected interfaces (FabricTagAppender<T>)
    "fabric-data-generation-api-v1",
    "fabric-object-builder-api-v1",
    "fabric-rendering-v1"
)

allprojects {
    apply(plugin = "maven-publish")

    group = "org.sinytra.forgified-fabric-api"

    if (project.name in META_PROJECTS) {
        return@allprojects
    }

    apply(plugin = "java-library")
    apply(plugin = "net.neoforged.moddev")

    java {
        toolchain.languageVersion.set(JavaLanguageVersion.of(25))
        withSourcesJar()
    }

    tasks.withType<Jar>().configureEach {
        from(rootProject.files("LICENSE", "NOTICE")) {
            into("META-INF/licenses/ForgifiedFabricAPI")
        }
    }

    repositories {
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeModule("org.sinytra", "forgified-fabric-loader") }
        }
        mavenCentral()
        maven {
            name = "FabricMC"
            url = uri("https://maven.fabricmc.net")
        }
        maven {
            name = "Mojang"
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

    neoForge {
        enable {
            version = versionNeoForge
            isDisableRecompilation = !ENABLE_RECOMP_FOR.contains(project.name)
        }

        runs {
            create("client") {
                client()
            }
            create("data") {
                clientData()
            }
            create("server") {
                server()
            }
        }
    }

    // Run this task after updating minecraft to regenerate any required resources
    tasks.register("generateResources") {

    }
}

dependencies {
    // Pin the bundled file, but allow Launchpad's early Loader to satisfy the Jar-in-Jar minimum.
    jarJar("org.sinytra:forgified-fabric-loader:$versionForgifiedFabricLoader") {
        version {
            strictly(versionForgifiedFabricLoader)
            prefer(versionForgifiedFabricLoader)
        }
    }

    // Make FFLoader available to consumers
    api("org.sinytra:forgified-fabric-loader:$versionForgifiedFabricLoader")

    accessTransformers(project(":fabric-transitive-access-wideners-v1"))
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
            neoForge.mods.register(p.name) {
                sourceSet(p.sourceSets.main.get())
            }

            if (p.file("src/testmod").exists() || p.file("src/testmodClient").exists()) {
                neoForge.mods.register(p.name + "-testmod") {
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
        neoForge.runs {
            listOf("client", "server").forEach { run ->
                named(run) {
                    loadedMods = neoForge.mods.filterNot { it.name.contains("test") }
                }
            }
        }

        rootProject.dependencies.add(moduleInterfaceInjectionData.name, project(project.path))
        rootProject.dependencies.add("accessTransformers", project(project.path))
    }
}

val mergeInterfaces = tasks.register("mergeInterfaces", MergeInterfaceInjectionTask::class) {
    inputFiles.from(moduleInterfaceInjectionData)
    outputFile = file("build/$name/merged.json")
}

val mergeAccessTransformers = tasks.register("mergeAccessTransformers", MergeAccessTransformersTask::class) {
    inputFiles.from(configurations.accessTransformers)
    outputFile = file("build/$name/merged.accesstransformer")
}

neoForge {
    interfaceInjectionData {
        publish(mergeInterfaces)
    }
    accessTransformers {
        publish(mergeAccessTransformers)
    }
}

val gameTestReport = layout.projectDirectory.file("run/ffapi-tests.xml")
neoForge.runs.named("gametestServer") {
    programArguments.addAll("--report", gameTestReport.asFile.name)
}

tasks.named("runGametestServer") {
    doFirst { gameTestReport.asFile.delete() }
    doLast {
        // Early loader exits can return zero without discovering the Fabric test mods.
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(gameTestReport.asFile)
        val cases = xml.getElementsByTagName("testcase")
        val names = (0 until cases.length).map { cases.item(it).attributes.getNamedItem("name").nodeValue }
        val required = setOf(
            "fabric_content_registries_v0_testmod:content_registry_game_test_water_current_ignores_unresolved_fluid",
            "fabric_resource_loader_v1_testmod:packaged_language_test_language_uses_only_selected_and_unfiltered_packs",
            "fabric_resource_conditions_api_v1_testmod:default_resource_conditions_test_features_enabled"
        )
        val missing = required - names.toSet()
        check(missing.isEmpty() && listOf("failure", "error", "skipped").all { xml.getElementsByTagName(it).length == 0 }) {
            "Incomplete Fabric game tests, missing $missing. See ${gameTestReport.asFile}"
        }
    }
}

dependencies {
    afterEvaluate {
        subprojects.forEach { proj ->
            if (proj.name in META_PROJECTS) {
                return@forEach
            }

            jarJar(api(project(proj.path))!!)
            "testmodImplementation"(proj.sourceSets.getByName("testmod").output)
        }
    }
}

fun gitOutput(vararg arguments: String): String = providers.exec {
    workingDir(rootDir)
    commandLine(listOf("git", "--literal-pathspecs") + arguments)
}.standardOutput.asText.get().trim()

val minecraftVersionHash = DigestUtils.sha256Hex(versionMc).take(2)
val versioningHead: String by lazy {
    check(gitOutput("rev-parse", "--is-shallow-repository") == "false") {
        "Module versions require full Git history. Fetch the complete history and try again."
    }
    gitOutput("rev-parse", "HEAD")
}

fun getSubprojectVersion(project: Project): String {
    val moduleVersion = rootProject.property("${project.name}-version").toString()
    val path = project.projectDir.relativeTo(rootDir).invariantSeparatorsPath
    val revision = gitOutput("log", "-1", "--format=%H", versioningHead, "--", path)
    check(revision.isNotEmpty()) { "No committed history for module $path" }
    return "$moduleVersion+${revision.take(8)}$minecraftVersionHash-$forkRevision"
}

fun moduleDependencies(project: Project, depNames: List<String>) {
    val deps = depNames.map { project.dependencies.project(":$it") }

    project.dependencies {
        deps.forEach {
            api(it)
            add("accessTransformers", it)
            add("interfaceInjectionData", it)
        }
    }
}

fun testDependencies(project: Project, depNames: List<String>) {
    val deps = depNames.map { project.dependencies.project(":$it") }

    project.dependencies {
        deps.forEach {
            "testmodImplementation"(it)
        }
    }
}

neoForge.runs {
    listOf("client", "server").forEach { run ->
        named(run) {
            sourceSet = sourceSets.named("main")
            loadedMods.set(loadedMods.map { it.filterNot { it.name.contains("testmod") } }.get())
        }
    }
}
