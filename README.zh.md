# Forgified Fabric API

[English](README.md) | 中文

> [!WARNING]
> 本 Fork 新增和修改的代码几乎全部由 OpenAI Codex 编写。维护者只提供思路、设计需求并以工程化方式使用 AI，无法完整审查所有代码。介意者请勿使用。

Forgified Fabric API（FFAPI）将 Fabric API 的功能移植到 **Minecraft 1.21.1 的 NeoForge**。要加载 Fabric 模组，还需安装 [Connector](https://github.com/BlueFunny19/Connector/tree/neoforge/1.21.1)。

## 安装

使用 Java 21 和 Minecraft 1.21.1 对应的 NeoForge 21.1.262 或更新版本。从[本分支成功的构建](https://github.com/BlueFunny19/ForgifiedFabricAPI/actions/workflows/build.yml?query=branch%3Aneoforge%2F1.21.1)下载 **Forgified Fabric API**，把压缩包中的 `forgified-fabric-api-0.116.15+2.3.6-bf.1+1.21.1.jar` 放入 `mods`。

完整包已内置各模块和兼容的 Loader。不要另装 Fabric API、Fabric Loader、第二份 FFAPI 或已内置的单独模块。

## 排查问题

查看 `logs/latest.log` 是否提示缺少依赖或模块重复。本 Fork 未开放 Issues。请保留脱敏日志和确切版本，在上游版本上复现后再向上游反馈。

## 开发

使用 JDK 21 单独构建本仓库。Windows 下将 `./gradlew` 换成 `gradlew.bat`。

```sh
./gradlew clean build publishToMavenLocal
```

游戏使用 `build/libs` 下的主包。开发时将以下配置加入 NeoForge 项目的 `build.gradle.kts`。也可以解压 CI 的 **Maven Local** 产物，用 `-Dmaven.repo.local=...` 指向仓库根目录。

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

请依赖 Fabric API 的公开接口，避免引用内部实现。部分功能仍需针对加载器编写代码。接口桥接细节见[传输 API](fabric-transfer-api-v1/README.md) 和[查询 API](fabric-api-lookup-api-v1/README.md)。

## 归属与许可

基于 [Sinytra/ForgifiedFabricAPI](https://github.com/Sinytra/ForgifiedFabricAPI) 和 [FabricMC/fabric](https://github.com/FabricMC/fabric)。采用 [Apache 2.0 许可](LICENSE)。
