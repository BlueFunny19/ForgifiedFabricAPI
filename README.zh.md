# Forgified Fabric API

[English](README.md) | 中文

> [!WARNING]
> 本 Fork 新增和修改的代码几乎全部由 OpenAI Codex 编写。维护者只提供思路、设计需求并以工程化方式使用 AI，无法完整审查所有代码。介意者请勿使用。

Forgified Fabric API（FFAPI）将 Fabric API 的功能移植到 **Minecraft 26.3 的 NeoForge**。要加载 Fabric 模组，还需安装 [Connector](https://github.com/XiaoNetwork-Astral/Connector/tree/neoforge/26.3)。

## 安装

使用 Java 25 和 Minecraft 26.3 对应的 NeoForge 26.3.0.119。从[本分支成功的构建](https://github.com/XiaoNetwork-Astral/ForgifiedFabricAPI/actions/workflows/build.yml?query=branch%3Aneoforge%2F26.3)下载 **Forgified Fabric API**，把压缩包中的 `forgified-fabric-api-0.163.0+26.3+5.0.0-bf.2.jar` 放入 `mods`。

完整包已内置 API 模块和 Forgified Fabric Loader `2.5.91-bf.1+0.20.1+26.3`，后者是 Fabric Loader 0.20.1 的移植版本。不要另装 Fabric API、Fabric Loader、第二份 FFAPI 或已内置的单独模块。

## 排查问题

查看 `logs/latest.log` 是否提示缺少依赖或模块重复。本 Fork 未开放 Issues。请保留脱敏日志和确切版本，在上游版本上复现后再向上游反馈。

## 开发

使用 JDK 25，将 Git 加入 `PATH`，并完整检出本分支及其提交历史。支持 Git 工作树。在 FFAPI 旁边检出 [Forgified Fabric Loader 的 `neoforge/26.3` 分支](https://github.com/XiaoNetwork-Astral/ForgifiedFabricLoader/tree/neoforge/26.3)。构建 FFAPI 之前，先将 Loader 发布到新的隔离 Maven 仓库。所有命令均使用同一个仓库绝对路径。Windows 下将 `./gradlew` 换成 `gradlew.bat`。

在 Loader 检出目录运行：

```sh
./gradlew build publishToMavenLocal --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
```

然后在 FFAPI 检出目录运行：

```sh
./gradlew build publishToMavenLocal --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
./gradlew -p src/test/consumer check --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
./gradlew :runGametestServer --stacktrace -Dmaven.repo.local=/absolute/path/to/ffapi-maven
```

游戏使用 `build/libs` 下的主包。若需在另一个 NeoForge Gradle 项目中使用此 API，请使用上述隔离 Maven 仓库，或解压 CI 的 **Maven Local** 产物。在使用方的构建命令中传入 `-Dmaven.repo.local=/absolute/path/to/ffapi-maven`，指向该仓库的根目录。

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

请依赖 Fabric API 的公开接口，避免引用内部实现。部分功能仍需针对加载器编写代码。接口桥接细节见[传输 API](fabric-transfer-api-v1/README.md)和[查询 API](fabric-api-lookup-api-v1/README.md)。

请在 `META-INF/neoforge.mods.toml` 中为对应的模组 ID 声明 FFAPI 的数据生成和游戏测试入口：

```toml
[modproperties.examplemod."fabric:entrypoints"]
fabric-datagen = ["com.example.examplemod.data.DataGenEntrypoint"]
fabric-gametest = ["com.example.examplemod.test.ExampleGameTest"]
fabric-client-gametest = ["com.example.examplemod.client.test.ExampleClientTest"]
```

## 归属与许可

基于 [Sinytra/ForgifiedFabricAPI](https://github.com/Sinytra/ForgifiedFabricAPI) 和 [FabricMC/fabric](https://github.com/FabricMC/fabric)。本分支沿用 [zoom-packers 为 Zoom Pack 所做的移植](https://github.com/zoom-packers/ForgifiedFabricAPI/tree/26.3.x)，见 [Sinytra 讨论 #2329](https://github.com/Sinytra/Connector/discussions/2329)。[历史移植记录](https://github.com/zoom-packers/ForgifiedFabricAPI/blob/5e124c6e0555cd5898565395910071c5ca083ff4/PORTING-26.3.md)描述的是原移植，不代表本 Fork 的验证结果。

由 [BlueFunny](https://github.com/BlueFunny19) 与 OpenAI Codex 维护。采用 [Apache 2.0 许可](LICENSE)。
