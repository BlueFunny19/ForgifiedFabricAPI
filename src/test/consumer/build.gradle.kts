import groovy.json.JsonSlurper
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.jar.JarFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    java
}

java.toolchain.languageVersion = JavaLanguageVersion.of(25)

val legacy by configurations.creating
val versionless by configurations.creating

dependencies {
    implementation(ff.fabric.api)
    legacy(ff.deprecated.fabric.api)
    versionless(platform(ff.bom))
    versionless("org.sinytra.forgified-fabric-api:fabric-api-base") {
        isTransitive = false
    }
}

fun InputStream.sha256(): ByteArray = DigestInputStream(this, MessageDigest.getInstance("SHA-256")).use {
    it.transferTo(OutputStream.nullOutputStream())
    it.messageDigest.digest()
}

tasks.check {
    dependsOn(tasks.compileJava)
    doLast {
        check(legacy.files.any { it.name.startsWith("fabric-resource-loader-v0-") }) {
            "The deprecated aggregate did not resolve its resource loader."
        }
        val baseVersion = ff.base.get().versionConstraint.requiredVersion
        check(versionless.singleFile.name == "fabric-api-base-$baseVersion.jar") {
            "The BOM and catalog disagree on the base module version."
        }

        val loaderGroup = "org.sinytra"
        val loaderModule = "forgified-fabric-loader"
        val loaderVersion = "2.5.91-bf.1+0.20.1+26.3"
        val loaderModules = setOf(loaderModule, "fabric-loader")
        val loaderClass = "net/fabricmc/loader/api/FabricLoader.class"
        val runtimeClasspath = configurations.runtimeClasspath.get()
        val resolvedLoaders = runtimeClasspath.incoming.artifacts.artifacts.filter {
            (it.id.componentIdentifier as? ModuleComponentIdentifier)?.module in loaderModules
        }
        check(resolvedLoaders.size == 1) {
            "Expected exactly one Loader on the runtime classpath, got ${resolvedLoaders.map { it.id }}."
        }
        val resolvedLoader = resolvedLoaders.single()
        val loaderId = resolvedLoader.id.componentIdentifier as ModuleComponentIdentifier
        check(loaderId.group == loaderGroup && loaderId.module == loaderModule && loaderId.version == loaderVersion &&
            resolvedLoader.file.name == "$loaderModule-$loaderVersion.jar") {
            "Expected the plain $loaderGroup:$loaderModule:$loaderVersion library, got ${resolvedLoader.id}."
        }
        JarFile(resolvedLoader.file).use { loader ->
            val manifest = loader.manifest.mainAttributes
            check(manifest.getValue("Implementation-Version") == loaderVersion &&
                manifest.getValue("Automatic-Module-Name") == "net.fabricmc.loader" &&
                manifest.getValue("FMLModType") == "LIBRARY" &&
                loader.getJarEntry(loaderClass) != null) {
                "The runtime Loader is not the expected FML library."
            }

            // FabricLoaderImpl uses this resource to advertise its upstream version to FML.
            val versionEntry = checkNotNull(loader.getJarEntry("net/fabricmc/loader/fabric_loader_version"))
            val upstreamVersion = loader.getInputStream(versionEntry).bufferedReader().use { it.readText().trim() }
            check(upstreamVersion == "0.20.1") {
                "The runtime Loader advertises Fabric Loader $upstreamVersion instead of 0.20.1."
            }
        }

        val apiVersion = ff.fabric.api.get().versionConstraint.requiredVersion
        val apiJar = runtimeClasspath.single { it.name == "forgified-fabric-api-$apiVersion.jar" }
        JarFile(apiJar).use { jar ->
            check(jar.manifest.mainAttributes.getValue("Implementation-Version") == apiVersion)
            check(jar.getJarEntry("assets/fabric/icon.png") != null)
            check(jar.getJarEntry("fabric.mod.json") == null)
            val metadataEntry = checkNotNull(jar.getJarEntry("META-INF/neoforge.mods.toml"))
            val metadata = jar.getInputStream(metadataEntry).bufferedReader().use { it.readText() }
            check("[26.3.0.119,)" in metadata && "[26.3]" in metadata) {
                "The NeoForge metadata does not declare the supported platform."
            }
            val features = metadata.substringAfter("[features.fabric_api]", "").lineSequence()
                .takeWhile { !it.trimStart().startsWith("[") }
            check(features.any { it.trim() == "fabricLoader = \"[0.20.1,)\"" }) {
                "The gameplay jar does not enforce Fabric Loader 0.20.1 when Launchpad supplies the Loader."
            }
            val jarJarEntry = checkNotNull(jar.getJarEntry("META-INF/jarjar/metadata.json"))
            val jarJarMetadata = jar.getInputStream(jarJarEntry).bufferedReader().use { JsonSlurper().parse(it) } as Map<*, *>
            val bundledLoaders = (jarJarMetadata["jars"] as List<*>).map { it as Map<*, *> }.filter {
                (it["identifier"] as Map<*, *>)["artifact"] in loaderModules
            }
            check(bundledLoaders.size == 1) {
                "Expected exactly one registered Loader in the gameplay jar, got $bundledLoaders."
            }
            val bundledLoader = bundledLoaders.single()
            val bundledId = bundledLoader["identifier"] as Map<*, *>
            val bundledVersion = bundledLoader["version"] as Map<*, *>
            check(bundledId["group"] == loaderGroup && bundledId["artifact"] == loaderModule &&
                bundledVersion["artifactVersion"] == loaderVersion && bundledVersion["range"] == "[$loaderVersion,)") {
                "The bundled Loader must set the minimum version without excluding Launchpad: $bundledLoader."
            }

            val loaderPath = bundledLoader["path"] as String
            val loaderEntries = jar.entries().asSequence().filter { entry ->
                entry.name.startsWith("META-INF/jarjar/") && entry.name.endsWith(".jar") &&
                    loaderModules.any { entry.name.substringAfterLast('/').contains("$it-") }
            }.map { it.name }.toList()
            check(loaderEntries == listOf(loaderPath) && jar.getJarEntry(loaderClass) == null) {
                "The gameplay jar does not contain just the registered nested Loader at $loaderPath."
            }
            val nestedLoader = jar.getJarEntry(loaderPath)
            check(jar.getInputStream(nestedLoader).sha256().contentEquals(resolvedLoader.file.inputStream().sha256())) {
                "The bundled Loader differs from the plain runtime artifact."
            }
        }
    }
}
