rootProject.name = "ffapi-consumer"

val apiVersion: String by settings

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { mavenLocal() }
            filter { includeGroup("org.sinytra.forgified-fabric-api") }
        }
        mavenCentral()
        maven("https://maven.sinytra.org")
        maven("https://maven.neoforged.net/releases")
    }
    versionCatalogs {
        create("ff") {
            from("org.sinytra.forgified-fabric-api:fabric-api-catalog:$apiVersion")
        }
    }
}
