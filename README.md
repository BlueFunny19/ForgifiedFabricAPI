# Forgified Fabric API

English | [中文](README.zh.md)

> [!WARNING]
> OpenAI Codex wrote almost all code added or changed in this fork. The maintainer provides ideas, designs requirements and manages the AI-assisted engineering process, but cannot review all of the code. If you are uncomfortable with this, do not use this fork.

Forgified Fabric API (FFAPI) brings Fabric API hooks to **NeoForge for Minecraft 1.21.1**. It does not load Fabric mods on its own. For that, install [Connector](https://github.com/BlueFunny19/Connector/tree/neoforge/1.21.1) too.

## Installation

Use Java 21 and NeoForge 21.1.262 or later for Minecraft 1.21.1. Download **Forgified Fabric API** from a [successful build of this branch](https://github.com/BlueFunny19/ForgifiedFabricAPI/actions/workflows/build.yml?query=branch%3Aneoforge%2F1.21.1). Extract the `forgified-fabric-api-0.116.15+2.3.6-bf.1+1.21.1.jar` file into `mods`.

The complete jar contains the modules and a compatible loader. Do not add Fabric API, Fabric Loader, a second FFAPI distribution or loose copies of the bundled modules.

## Troubleshooting

Check `logs/latest.log` for missing dependencies or duplicate modules. This fork has no issue tracker. Keep a redacted log and the exact versions; confirm that a problem also occurs on the upstream distribution before reporting it upstream.

## Development

Build this repository separately with JDK 21. On Windows, replace `./gradlew` with `gradlew.bat`.

```sh
./gradlew clean build publishToMavenLocal
```

Use the main jar in `build/libs` for gameplay. For development, add the following to your NeoForge project's `build.gradle.kts`. Alternatively, extract the **Maven Local** artifact from CI and set `-Dmaven.repo.local=...` to its root directory.

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
    maven("https://maven.sinytra.org")
    maven("https://maven.neoforged.net/releases")
}

dependencies {
    implementation("org.sinytra.forgified-fabric-api:forgified-fabric-api:0.116.15+2.3.6-bf.1+1.21.1")
}
```

Depend on public Fabric API interfaces rather than implementation classes. Loader-specific code may still be needed. For bridge details see the [transfer API](fabric-transfer-api-v1/README.md) and [lookup API](fabric-api-lookup-api-v1/README.md).

## Credits and license

Based on [Sinytra/ForgifiedFabricAPI](https://github.com/Sinytra/ForgifiedFabricAPI) and [FabricMC/fabric](https://github.com/FabricMC/fabric). [Apache License 2.0](LICENSE).
