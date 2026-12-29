import java.util.jar.JarFile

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

        val apiVersion = ff.fabric.api.get().versionConstraint.requiredVersion
        val apiJar = configurations.runtimeClasspath.get().single { it.name == "forgified-fabric-api-$apiVersion.jar" }
        JarFile(apiJar).use { jar ->
            check(jar.manifest.mainAttributes.getValue("Implementation-Version") == apiVersion)
            check(jar.getJarEntry("assets/fabric/icon.png") != null)
            check(jar.getJarEntry("fabric.mod.json") == null)
            val metadataEntry = checkNotNull(jar.getJarEntry("META-INF/neoforge.mods.toml"))
            val metadata = jar.getInputStream(metadataEntry).bufferedReader().use { it.readText() }
            check("[26.3.0.119,)" in metadata && "[26.3]" in metadata) {
                "The NeoForge metadata does not declare the supported platform."
            }
            check(jar.getJarEntry("META-INF/jarjar/metadata.json") != null)
            check(jar.entries().asSequence().any { it.name.startsWith("META-INF/jarjar/forgified-fabric-loader-") }) {
                "The gameplay jar does not bundle Forgified Fabric Loader."
            }
        }
    }
}
