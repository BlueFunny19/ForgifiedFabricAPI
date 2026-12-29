rootProject.name = "ffapi-consumer"

val apiVersion = "0.163.0+26.3+5.0.0-bf.1"

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("org.sinytra.forgified-fabric-api") }
        }
        mavenCentral()
        maven("https://maven.su5ed.dev/releases")
        maven("https://maven.neoforged.net/releases")
    }
    versionCatalogs {
        create("ff") {
            from("org.sinytra.forgified-fabric-api:fabric-api-catalog:$apiVersion")
        }
    }
}
