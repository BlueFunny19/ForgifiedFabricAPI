<!-- Modified for NeoForge 26.3 by BlueFunny and OpenAI Codex on 2026-12-29. -->
# Forgified Fabric API

English | [中文](README.zh.md)

> [!WARNING]
> OpenAI Codex wrote almost all code added or changed in this fork. The maintainer provides ideas, designs requirements and manages the AI-assisted engineering process, but cannot review all of the code. If you are uncomfortable with this, do not use this fork.

Forgified Fabric API (FFAPI) brings Fabric API hooks to **NeoForge for Minecraft 26.3**. It does not load Fabric mods on its own. For that, install [Connector](https://github.com/XiaoNetwork-Astral/Connector/tree/neoforge/26.3) too.

## Installation

Use Java 25 and NeoForge 26.3.0.119 for Minecraft 26.3. Download **Forgified Fabric API** from a [successful build of this branch](https://github.com/XiaoNetwork-Astral/ForgifiedFabricAPI/actions/workflows/build.yml?query=branch%3Aneoforge%2F26.3). Extract `forgified-fabric-api-0.163.0+26.3+5.0.0-bf.2.jar` into `mods`.

The complete jar includes the API modules and Forgified Fabric Loader `2.5.91-bf.1+0.20.1+26.3`, the Fabric Loader 0.20.1 backport. Do not install Fabric API, Fabric Loader, a second FFAPI distribution or separate copies of the bundled modules.

## Troubleshooting

Check `logs/latest.log` for missing dependencies or duplicate modules. This fork has no issue tracker. Keep a redacted log and the exact versions; reproduce the problem on the upstream distribution before reporting it upstream.

## Development

Use JDK 25, Git on `PATH` and a full checkout of this branch, including its history. Git worktrees are supported. Check out the [`neoforge/26.3` branch of Forgified Fabric Loader](https://github.com/XiaoNetwork-Astral/ForgifiedFabricLoader/tree/neoforge/26.3) alongside FFAPI. Publish the Loader to a fresh isolated Maven repository before building FFAPI. Use the same absolute repository path for every command. On Windows, replace `./gradlew` with `gradlew.bat`.

Run the following from the Loader checkout:

```sh
./gradlew build publishToMavenLocal --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
```

Then run the following from the FFAPI checkout:

```sh
./gradlew build publishToMavenLocal --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
./gradlew -p src/test/consumer check --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
./gradlew :runGametestServer --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
```

For gameplay, use the main jar in `build/libs`. To use the API in another NeoForge Gradle project, use the isolated Maven repository above or extract the CI **Maven Local** artifact. Pass `-Dmaven.repo.local=/absolute/path/to/ffapi-maven` to the consuming build, with the path set to that repository's root.

```kotlin
repositories {
    exclusiveContent {
        forRepository { mavenLocal() }
        filter {
            includeGroup("org.sinytra.forgified-fabric-api")
            includeModule("org.sinytra", "forgified-fabric-loader")
        }
    }
    mavenCentral()
    maven("https://maven.su5ed.dev/releases")
    maven("https://maven.neoforged.net/releases")
}

dependencies {
    implementation("org.sinytra.forgified-fabric-api:forgified-fabric-api:0.163.0+26.3+5.0.0-bf.2")
}
```

Depend on public Fabric API interfaces rather than implementation classes. Loader-specific code may still be needed. For bridge details see the [transfer API](fabric-transfer-api-v1/README.md) and [lookup API](fabric-api-lookup-api-v1/README.md).

Declare FFAPI data generation and game test entrypoints in `META-INF/neoforge.mods.toml` under the corresponding mod ID:

```toml
[modproperties.examplemod."fabric:entrypoints"]
fabric-datagen = ["com.example.examplemod.data.DataGenEntrypoint"]
fabric-gametest = ["com.example.examplemod.test.ExampleGameTest"]
fabric-client-gametest = ["com.example.examplemod.client.test.ExampleClientTest"]
```

## Credits and license

Based on [Sinytra/ForgifiedFabricAPI](https://github.com/Sinytra/ForgifiedFabricAPI) and [FabricMC/fabric](https://github.com/FabricMC/fabric). This branch builds on the [Zoom Pack port by zoom-packers](https://github.com/zoom-packers/ForgifiedFabricAPI/tree/26.3.x), announced in [Sinytra discussion #2329](https://github.com/Sinytra/Connector/discussions/2329). The [historical port notes](https://github.com/zoom-packers/ForgifiedFabricAPI/blob/5e124c6e0555cd5898565395910071c5ca083ff4/PORTING-26.3.md) describe the original port, not this fork's verification status.

Maintained by [BlueFunny](https://github.com/BlueFunny19) with OpenAI Codex. [Apache License 2.0](LICENSE).
