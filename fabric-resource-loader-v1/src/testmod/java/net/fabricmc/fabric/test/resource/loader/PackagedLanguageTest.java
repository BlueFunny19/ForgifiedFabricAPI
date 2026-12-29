/*
 * Copyright (c) 2016, 2017, 2018, 2019 FabricMC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Modified for NeoForge 26.3 by BlueFunny and OpenAI Codex on 2026-12-29.
package net.fabricmc.fabric.test.resource.loader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import net.neoforged.fml.jarcontents.JarContents;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.moddiscovery.ModFileParser;
import net.neoforged.neoforge.resource.EmptyPackResources;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.util.InclusiveRange;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.impl.resource.ServerLanguageLoader;
import net.fabricmc.fabric.impl.resource.pack.ModPackResourcesUtil;
import net.fabricmc.fabric.mixin.resource.server.LanguageHookInvoker;
import net.fabricmc.fabric.test.resource.loader.mixin.MinecraftServerAccessor;

public class PackagedLanguageTest {
    private static final String LANG_PATH = "assets/resource_order_test/lang/en_us.json";
    private static final String MODS_TOML = "META-INF/neoforge.mods.toml";
    private static final String WINNER = "packaged winner";
    private static final String WINNER_LANG = "{\"priority\":\"" + WINNER + "\"}";
    private static final String OVERLAY_PACK = Constants.id("language_overlay").toString();
    private static final String BASE_STRING = "text.fabric-resource-loader-v1-testmod.server.lang.base_string";
    private static final String BASE_COMPONENT = "text.fabric-resource-loader-v1-testmod.server.lang.base_component";
    private static final String LIVE_REFERENCE = "text.fabric-resource-loader-v1-testmod.server.lang.live_reference";
    private static final String FML_COLLISION = "fml.modloading.failedtoloadforge";
    private static final String FML_REFERENCE = "text.fabric-resource-loader-v1-testmod.server.lang.live_fml_reference";
    private static final String FML_TEXT = "Failed to load NeoForge";

    @GameTest
    public void languageFollowsLivePackReload(GameTestHelper helper) {
        if (!FMLEnvironment.getDist().isDedicatedServer()) {
            helper.succeed();
            return;
        }

        var server = helper.getLevel().getServer();
        helper.assertTrue(server.getPackRepository().getPack(OVERLAY_PACK) != null,
                Component.literal("The language overlay pack is missing"));
        withLanguagePackSelections(server, (selected, unselected, initiallySelected) -> {
            // Reuse the same contents so that stale decomposition cannot pass with a fresh component.
            Component reused = Component.translatable(BASE_COMPONENT);
            assertTranslation(helper, reused, initiallySelected ? "Pack string" : "Base component");
            assertLiveReload(helper, server, selected, reused, true);
            assertLiveReload(helper, server, unselected, reused, false);
            assertLiveReload(helper, server, selected, reused, true);
        });
        helper.succeed();
    }

    private static void assertLiveReload(GameTestHelper helper, MinecraftServer server,
                                         MinecraftServer.ReloadableResources resources, Component reused, boolean selected) {
        Language previous = Language.getInstance();
        loadPackTranslations(server, resources);
        helper.assertTrue(previous != Language.getInstance(),
                Component.literal("Reloading pack translations must change the language cache identity"));
        assertTranslation(helper, reused, selected ? "Pack string" : "Base component");
        var color = reused.visit((style, text) -> Optional.ofNullable(style.getColor()), Style.EMPTY);
        helper.assertTrue(selected ? color.isEmpty() : color.equals(Optional.of(TextColor.fromLegacyFormat(ChatFormatting.BLUE))),
                Component.literal("The reused translation's color must follow the selected pack"));
        assertOverlayTranslations(helper, selected);
        if (selected) {
            assertRenderedAndPlainTranslation(helper, LIVE_REFERENCE, "Selected target");
        } else {
            Language language = Language.getInstance();
            helper.assertTrue(!language.has(LIVE_REFERENCE) && language.getComponent(LIVE_REFERENCE) == null,
                    Component.literal("The disabled pack's reference must be absent"));
        }
    }

    @GameTest
    public void languageUsesOnlySelectedAndUnfilteredPacks(GameTestHelper helper) {
        if (!FMLEnvironment.getDist().isDedicatedServer()) {
            helper.succeed();
            return;
        }

        var server = helper.getLevel().getServer();
        withLanguagePackSelections(server, (selected, unselected, initiallySelected) -> {
            assertOverlayTranslations(helper, initiallySelected);
            loadPackTranslations(server, unselected);
            assertOverlayTranslations(helper, false);
            loadPackTranslations(server, selected);
            assertOverlayTranslations(helper, true);
            loadPackTranslations(server, unselected);
            assertOverlayTranslations(helper, false);

            // Removing a pack's translations must not undo a subsequent write by another mod.
            Map<String, String> languageData = Language.getInstance().getLanguageData();
            String externalValue = "Changed outside the pack";
            languageData.put(LanguageTestMod.FILTERED_KEY, externalValue);
            try {
                loadPackTranslations(server, selected);
                assertTranslation(helper, LanguageTestMod.FILTERED_KEY, externalValue);
                assertRenderedAndPlainTranslation(helper, BASE_STRING, externalValue);
            } finally {
                languageData.remove(LanguageTestMod.FILTERED_KEY, externalValue);
            }
        });
        helper.succeed();
    }

    private static void withLanguagePackSelections(MinecraftServer server, LanguagePackExercise exercise) {
        var original = server.getServerResources();
        List<PackResources> originalPacks = original.resourceManager().listPacks().toList();
        List<PackResources> withoutOverlay = originalPacks.stream().filter(pack -> !pack.packId().equals(OVERLAY_PACK)).toList();
        boolean initiallySelected = withoutOverlay.size() != originalPacks.size();
        List<PackResources> opened = initiallySelected ? List.of() : Objects.requireNonNull(
                server.getPackRepository().getPack(OVERLAY_PACK), "Missing language overlay test pack").open().toList();
        try {
            // Only the language hook should see these pack selections. Reloading the entire
            // server would change data-pack state shared with unrelated GameTests.
            var unselected = initiallySelected ? scopedResources(original, withoutOverlay) : original;
            var selected = original;
            if (!initiallySelected) {
                List<PackResources> withOverlay = new ArrayList<>(withoutOverlay);
                withOverlay.addAll(opened);
                selected = scopedResources(original, withOverlay);
            }

            exercise.accept(selected, unselected, initiallySelected);
        } finally {
            try {
                loadPackTranslations(server, original);
            } finally {
                opened.forEach(PackResources::close);
            }
        }
    }

    @FunctionalInterface
    private interface LanguagePackExercise {
        void accept(MinecraftServer.ReloadableResources selected, MinecraftServer.ReloadableResources unselected,
                    boolean initiallySelected);
    }

    private static MinecraftServer.ReloadableResources scopedResources(MinecraftServer.ReloadableResources original,
                                                                       List<PackResources> packs) {
        // The scoped manager borrows the original packs; closing it would close the live packs.
        return new MinecraftServer.ReloadableResources(new MultiPackResourceManager(PackType.SERVER_DATA, packs), original.managers());
    }

    private static void loadPackTranslations(MinecraftServer server, MinecraftServer.ReloadableResources resources) {
        var original = server.getServerResources();
        var accessor = (MinecraftServerAccessor) server;
        accessor.fabric$setResources(resources);
        try {
            LanguageHookInvoker.fabric$loadModLanguages(server);
        } finally {
            accessor.fabric$setResources(original);
        }
    }

    private static void assertOverlayTranslations(GameTestHelper helper, boolean overlaySelected) {
        Language language = Language.getInstance();
        String filteredKey = LanguageTestMod.FILTERED_KEY;
        helper.assertTrue(language.has(filteredKey) != overlaySelected,
                Component.literal("The lower translation must be absent only when the filter is selected"));
        String filteredComponent = LanguageTestMod.FILTERED_COMPONENT;
        helper.assertTrue(language.has(filteredComponent) != overlaySelected
                        && (language.getComponent(filteredComponent) != null) != overlaySelected,
                Component.literal("Filtering must exclude both the lower component and its fallback string"));
        if (!overlaySelected) {
            assertTranslation(helper, filteredKey, "From bootstrap");
            assertTranslation(helper, filteredComponent, "Bootstrap component");
        }

        assertTranslation(helper, "item.minecraft.potato", "Potato");
        assertRenderedAndPlainTranslation(helper, BASE_STRING, overlaySelected ? "Pack component" : "Base string");
        helper.assertTrue((language.getComponent(BASE_STRING) != null) == overlaySelected,
                Component.literal("The lower string must regain its non-component form"));
        assertRenderedAndPlainTranslation(helper, BASE_COMPONENT, overlaySelected ? "Pack string" : "Base component");
        helper.assertTrue((language.getComponent(BASE_COMPONENT) == null) == overlaySelected,
                Component.literal("A plain string must replace the lower component only while selected"));

        // NeoForge's namespace walk visits the overlay's assets/a before assets/b.
        assertRenderedAndPlainTranslation(helper, FML_COLLISION, FML_TEXT);
        helper.assertTrue(language.getComponent(FML_COLLISION) == null,
                Component.literal("The later FML merge must discard the earlier namespace's component"));
        if (overlaySelected) {
            assertRenderedAndPlainTranslation(helper, FML_REFERENCE, FML_TEXT);
        } else {
            helper.assertTrue(!language.has(FML_REFERENCE) && language.getComponent(FML_REFERENCE) == null,
                    Component.literal("The disabled pack's FML reference must be absent"));
        }
    }

    private static void assertRenderedAndPlainTranslation(GameTestHelper helper, String key, String expected) {
        assertTranslation(helper, key, expected);
        String plain = Language.getInstance().getOrDefault(key);
        helper.assertTrue(expected.equals(plain),
                Component.literal("Expected plain translation for " + key + ": " + expected + ", got: " + plain));
    }

    private static void assertTranslation(GameTestHelper helper, String key, String expected) {
        assertTranslation(helper, Component.translatable(key), expected);
    }

    private static void assertTranslation(GameTestHelper helper, Component component, String expected) {
        String actual = component.getString();
        helper.assertTrue(expected.equals(actual),
                Component.literal("Expected translation for " + component + ": " + expected + ", got: " + actual));
    }

    @GameTest
    public void nativeAliasOverridesDiscoveryOrderBeforeAndAfterPackReload(GameTestHelper helper) throws IOException {
        exercisePackPrecedence(helper, Map.of(
                MODS_TOML, modToml("packaged_winner") + """
                        [modproperties.packaged_winner]
                        "fabric:provides" = ["packaged-winner"]
                        """,
                LANG_PATH, WINNER_LANG), "packaged-winner", "[]");
        helper.succeed();
    }

    @GameTest
    public void manifestAliasOverridesReversedDiscoveryOrder(GameTestHelper helper) throws IOException {
        exercisePackPrecedence(helper, Map.of(
                MODS_TOML, modToml("packaged_winner"),
                "fabric.mod.json", """
                        {
                          "schemaVersion": 1,
                          "id": "packaged_winner",
                          "version": "1.0.0",
                          "provides": [null, 17, true, {}, [], "packaged-winner"]
                        }
                        """,
                LANG_PATH, WINNER_LANG), "packaged-winner", "[]");
        helper.succeed();
    }

    @GameTest
    public void realIdsTakePrecedenceOverManifestAliases(GameTestHelper helper) throws IOException {
        Map<String, String> winnerFiles = Map.of(
                MODS_TOML, modToml("packaged_winner"),
                "fabric.mod.json", """
                        {
                          "schemaVersion": 1,
                          "id": "packaged_fabric",
                          "version": "1.0.0"
                        }
                        """,
                LANG_PATH, WINNER_LANG);
        String shadowingAliases = "[\"packaged_winner\", \"packaged_fabric\"]";
        exercisePackPrecedence(helper, winnerFiles, "packaged_winner", shadowingAliases);
        exercisePackPrecedence(helper, winnerFiles, "packaged_fabric", shadowingAliases);
        helper.succeed();
    }

    private static void exercisePackPrecedence(GameTestHelper helper, Map<String, String> winnerFiles,
                                               String targetId, String earlierAliases) throws IOException {
        Path directory = Files.createTempDirectory("ffapi-language-test");
        Path packaged = directory.resolve("packaged_winner.jar");
        Path earlier = directory.resolve("earlier.jar");

        try {
            writeJar(packaged, winnerFiles);
            writeJar(earlier, Map.of(
                    MODS_TOML, modToml("earlier"),
                    "fabric.mod.json", """
                            {
                              "schemaVersion": 1,
                              "id": "earlier",
                              "version": "1.0.0",
                              "provides": %s,
                              "custom": {"fabric:resource_load_order": {"before": "%s"}}
                            }
                            """.formatted(earlierAliases, targetId),
                    LANG_PATH, "{\"priority\":\"discovery order winner\",\"from_earlier_pack\":\"still visible\"}",
                    "assets/empty_lang/lang/en_us.json", "",
                    "assets/blank_lang/lang/en_us.json", " \r\n\t ",
                    "assets/null_lang/lang/en_us.json", "null",
                    "assets/malformed_lang/lang/en_us.json", "{\"broken\":"));
            assertPackPrecedence(helper, packaged, earlier);
        } finally {
            Files.deleteIfExists(earlier);
            Files.deleteIfExists(packaged);
            Files.delete(directory);
        }
    }

    private static void assertPackPrecedence(GameTestHelper helper, Path packaged, Path earlier) throws IOException {
        try (JarContents winnerJar = JarContents.ofPath(packaged); JarContents earlierJar = JarContents.ofPath(earlier)) {
            var winner = IModFile.create(winnerJar, ModFileParser::modsTomlParser).getModFileInfo();
            var loser = IModFile.create(earlierJar, ModFileParser::modsTomlParser).getModFileInfo();
            Map<String, String> expected = Map.of("priority", WINNER, "from_earlier_pack", "still visible");

            // Match the NeoForge repository layout: the sorted profiles are hidden children of mod_data.
            List<Pack> packs = new ArrayList<>(List.of(pack(winner), pack(loser)));
            Pack group = modDataGroup();
            for (List<IModFileInfo> discovery : List.of(List.of(winner, loser), List.of(loser, winner))) {
                Map<String, String> bootstrap = new HashMap<>();
                ServerLanguageLoader.loadModTranslations(discovery, bootstrap, new HashMap<>());
                helper.assertTrue(expected.equals(bootstrap),
                        Component.literal("Unexpected translations at bootstrap: " + bootstrap));

                PackRepository repository = new PackRepository(consumer -> consumer.accept(group.withChildren(
                        ModPackResourcesUtil.sortNeoForgeModPacks(packs, Pack::getId, discovery))));
                assertReloadedTranslations(helper, expected, repository);
                Collections.swap(packs, 0, 1);
                assertReloadedTranslations(helper, expected, repository);
            }
        }
    }

    private static void assertReloadedTranslations(GameTestHelper helper, Map<String, String> expected,
                                                   PackRepository repository) throws IOException {
        repository.reload();
        repository.setSelected(List.of(ResourcePackLoader.MOD_DATA_ID));
        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, repository.openAllSelected())) {
            Map<String, String> translated = new HashMap<>();
            Identifier language = Identifier.fromNamespaceAndPath("resource_order_test", "lang/en_us.json");
            for (var resource : resources.getResourceStack(language)) {
                try (var stream = resource.open()) {
                    Language.loadFromJson(stream, translated::put);
                }
            }
            helper.assertTrue(expected.equals(translated),
                    Component.literal("Unexpected translations after pack reload: " + translated));
        }
    }

    private static Pack pack(IModFileInfo info) throws IOException {
        return ResourcePackLoader.readWithOptionalMeta(location(ResourcePackLoader.getPackName(info.getFile())),
                ResourcePackLoader.createPackForMod(info), PackType.SERVER_DATA,
                new PackSelectionConfig(false, Pack.Position.TOP, false));
    }

    private static Pack modDataGroup() throws IOException {
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
        var metadata = new PackMetadataSection(Component.empty(), new InclusiveRange<>(format));
        return ResourcePackLoader.readWithOptionalMeta(location(ResourcePackLoader.MOD_DATA_ID),
                new EmptyPackResources.EmptyResourcesSupplier(metadata), PackType.SERVER_DATA,
                new PackSelectionConfig(true, Pack.Position.TOP, false));
    }

    private static PackLocationInfo location(String id) {
        return new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
    }

    private static String modToml(String modId) {
        return """
                modLoader = "lowcodefml"
                loaderVersion = "[0,)"
                license = "Apache-2.0"
                [[mods]]
                modId = "%s"
                version = "1.0.0"
                """.formatted(modId);
    }

    private static void writeJar(Path path, Map<String, String> files) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (var file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
}
