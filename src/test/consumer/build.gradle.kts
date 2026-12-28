plugins {
    java
}

val legacy by configurations.creating
val versionless by configurations.creating

dependencies {
    implementation(ff.fabric.api)
    legacy(ff.deprecated.fabric.api)
    versionless(platform(ff.bom))
    versionless("org.sinytra.forgified-fabric-api:fabric-api-base")
}

tasks.check {
    dependsOn(tasks.compileJava)
    doLast {
        val resolved = legacy.resolve()
        check(resolved.any { it.name.startsWith("forgified-fabric-api-") })
        check(resolved.any { it.name.startsWith("fabric-loot-api-v2-") })
        check(versionless.singleFile.name.startsWith("fabric-api-base-"))
    }
}
