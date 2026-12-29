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
package net.fabricmc.fabric.impl.resource.pack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.apache.commons.io.IOUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackFormat;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.validation.DirectoryValidator;

import net.fabricmc.fabric.api.resource.v1.pack.ModPackResources;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;

/**
 * Internal utilities for managing resource packs.
 */
public final class ModPackResourcesUtil {
	public static final Gson GSON = new Gson();
	private static final Logger LOGGER = LoggerFactory.getLogger(ModPackResourcesUtil.class);
	private static final String LOAD_ORDER_KEY = "fabric:resource_load_order";

	private ModPackResourcesUtil() {
	}

	/**
	 * Returns a list of mod resource packs.
	 *
	 * @param type    the type of resource
	 * @param subPath the resource pack sub path directory in mods, may be {@code null}
	 */
    public static List<ModPackResources> getModResourcePacks(FabricLoader fabricLoader, PackType type,
                                                             @Nullable String subPath) {
        var sorter = new ModPackResourcesSorter<ModPackResources>();
        Map<String, CustomValue.CvObject> ordering = new LinkedHashMap<>();

        for (ModContainer container : fabricLoader.getAllMods()) {
            ModMetadata metadata = container.getMetadata();
            String id = metadata.getId();
            if (metadata.getType().equals("builtin")) {
                continue;
            }

            ModPackResources pack =
                    ModNioPackResources.create(id, container, subPath, type, PackActivationType.ALWAYS_ENABLED, true);
            if (pack == null) {
                continue;
            }

            sorter.addPack(id, pack);
            CustomValue loadOrder = metadata.getCustomValue(LOAD_ORDER_KEY);
            if (loadOrder == null) {
                continue;
            }
            if (loadOrder.getType() == CustomValue.CvType.OBJECT) {
                ordering.put(id, loadOrder.getAsObject());
            } else {
                LOGGER.error("[Fabric] Resource load order for {} should be an object", id);
            }
        }

        ordering.forEach((id, order) -> {
            addLoadOrdering(sorter, id, order.get(Order.BEFORE.jsonKey), Order.BEFORE);
            addLoadOrdering(sorter, id, order.get(Order.AFTER.jsonKey), Order.AFTER);
        });
        return sorter.getPacks(false);
    }

    private static void addLoadOrdering(ModPackResourcesSorter<ModPackResources> sorter, String id,
                                        @Nullable CustomValue targets, Order order) {
        if (targets == null) {
            return;
        }

        switch (targets.getType()) {
            case STRING -> sorter.addLoadOrdering(id, targets.getAsString(), order);
            case ARRAY -> {
                for (CustomValue target : targets.getAsArray()) {
                    if (target.getType() == CustomValue.CvType.STRING) {
                        sorter.addLoadOrdering(id, target.getAsString(), order);
                    }
                }
            }
            default -> LOGGER.error("[Fabric] {} should be a string or an array", order.jsonKey);
        }
    }

    public static <T> List<T> sortNeoForgeModPacks(List<T> packs, Function<T, String> packIdGetter,
                                                 List<? extends IModFileInfo> modFiles) {
        if (packs.size() < 2) {
            return packs;
        }

        var sorter = new ModPackResourcesSorter<T>();
        for (T pack : packs) {
            sorter.addPack(packIdGetter.apply(pack), pack);
        }

        Map<String, String> packIds = new HashMap<>();
        Map<String, String> aliasPackIds = new HashMap<>();
        Map<String, JsonObject> ordering = new LinkedHashMap<>();
        for (IModFileInfo modFileInfo : modFiles) {
            var modFile = modFileInfo.getFile();
            String packId = ResourcePackLoader.getPackName(modFile);
            if (!sorter.contains(packId)) {
                continue;
            }

            for (var mod : modFileInfo.getMods()) {
                packIds.put(mod.getModId(), packId);
                if (mod.getModProperties().get("fabric:provides") instanceof List<?> aliases) {
                    for (Object alias : aliases) {
                        if (alias instanceof String id) {
                            aliasPackIds.putIfAbsent(id, packId);
                        }
                    }
                }
            }

            var metadata = modFile.getContents().get("fabric.mod.json");
            if (metadata == null) {
                continue;
            }

            // Read declarations from the file that supplied the pack, including in development runs.
            try (var reader = metadata.bufferedReader()) {
                JsonObject manifest = GSON.fromJson(reader, JsonObject.class);
                if (manifest == null) {
                    continue;
                }
                if (manifest.get("id") instanceof JsonPrimitive id && id.isString()) {
                    packIds.putIfAbsent(id.getAsString(), packId);
                }
                if (manifest.get("provides") instanceof JsonArray aliases) {
                    for (JsonElement alias : aliases) {
                        if (alias instanceof JsonPrimitive id && id.isString()) {
                            aliasPackIds.putIfAbsent(id.getAsString(), packId);
                        }
                    }
                }

                if (manifest.get("custom") instanceof JsonObject custom) {
                    if (custom.get(LOAD_ORDER_KEY) instanceof JsonObject loadOrder) {
                        ordering.put(packId, loadOrder);
                    } else if (custom.has(LOAD_ORDER_KEY)) {
                        LOGGER.error("[Fabric] Resource load order for {} should be an object", packId);
                    }
                }
            } catch (IOException | JsonParseException e) {
                LOGGER.warn("[Fabric] Couldn't read pack ordering from {}", modFile.getFileName(), e);
            }
        }

        // Real IDs take precedence even when an alias was discovered first.
        aliasPackIds.forEach(packIds::putIfAbsent);
        ordering.forEach((packId, order) -> {
            addNeoForgeLoadOrdering(sorter, packIds, packId, order.get(Order.BEFORE.jsonKey), Order.BEFORE);
            addNeoForgeLoadOrdering(sorter, packIds, packId, order.get(Order.AFTER.jsonKey), Order.AFTER);
        });
        return sorter.hasOrdering() ? sorter.getPacks(true) : packs;
    }

    private static void addNeoForgeLoadOrdering(ModPackResourcesSorter<?> sorter, Map<String, String> packIds,
                                                String packId, @Nullable JsonElement targets, Order order) {
        if (targets == null) {
            return;
        }

        if (targets instanceof JsonPrimitive id && id.isString()) {
            sorter.addLoadOrdering(packId, packIds.get(id.getAsString()), order);
        } else if (targets.isJsonArray()) {
            for (JsonElement target : targets.getAsJsonArray()) {
                if (target instanceof JsonPrimitive targetId && targetId.isString()) {
                    sorter.addLoadOrdering(packId, packIds.get(targetId.getAsString()), order);
                }
            }
        } else {
            LOGGER.error("[Fabric] {} should be a string or an array", order.jsonKey);
        }
    }

	public static void refreshAutoEnabledPacks(List<Pack> enabledProfiles, Map<String, Pack> allProfiles) {
		LOGGER.debug("[Fabric] Starting internal pack sorting with: {}", enabledProfiles.stream().map(Pack::getId).toList());
		enabledProfiles.removeIf(profile -> ((FabricPack) profile).fabric$isHidden());
		LOGGER.debug("[Fabric] Removed all internal packs, result: {}", enabledProfiles.stream().map(Pack::getId).toList());
		ListIterator<Pack> it = enabledProfiles.listIterator();
		Set<String> seen = new LinkedHashSet<>();

		while (it.hasNext()) {
			Pack profile = it.next();
			seen.add(profile.getId());

			for (Pack p : allProfiles.values()) {
				FabricPack fp = (FabricPack) p;

				if (fp.fabric$isHidden() && fp.fabric$parentsEnabled(seen) && seen.add(p.getId())) {
					it.add(p);
					LOGGER.debug("[Fabric] cur @ {}, auto-enabled {}, currently enabled: {}", profile.getId(), p.getId(), seen);
				}
			}
		}

		LOGGER.debug("[Fabric] Final sorting result: {}", enabledProfiles.stream().map(Pack::getId).toList());
	}

	public static boolean containsDefault(String filename, boolean modBundled) {
		return "pack.mcmeta".equals(filename) || (modBundled && "pack.png".equals(filename));
	}

	public static InputStream getDefaultIcon() throws IOException {
		Optional<Path> loaderIconPath = FabricLoader.getInstance().getModContainer("fabric-resource-loader-v1")
				.flatMap(resourceLoaderContainer -> resourceLoaderContainer.getMetadata().getIconPath(512).flatMap(resourceLoaderContainer::findPath));

		if (loaderIconPath.isPresent()) {
			return Files.newInputStream(loaderIconPath.get());
		}

		// Should never happen in practice
		return null;
	}

	public static InputStream openDefault(ModContainer container, PackType type, String filename) throws IOException {
		switch (filename) {
		case "pack.mcmeta":
			String description = Objects.requireNonNullElse(container.getMetadata().getId(), "");
			String metadata = serializeMetadata(SharedConstants.getCurrentVersion().packVersion(type), description, type);
			return IOUtils.toInputStream(metadata, StandardCharsets.UTF_8);
		case "pack.png":
			Optional<Path> path = container.getMetadata().getIconPath(512).flatMap(container::findPath);

			if (path.isPresent()) {
				return Files.newInputStream(path.get());
			} else {
				return getDefaultIcon();
			}
		default:
			return null;
		}
	}

	public static PackMetadataSection getMetadataPack(PackFormat packFormat, Component description) {
		return new PackMetadataSection(description, new InclusiveRange<>(packFormat));
	}

	public static JsonObject getMetadataPackJson(PackFormat packFormat, Component description, PackType type) {
		return PackMetadataSection.codecForPackType(type)
				.encodeStart(JsonOps.INSTANCE, getMetadataPack(packFormat, description))
				.getOrThrow()
				.getAsJsonObject();
	}

	public static String serializeMetadata(PackFormat packFormat, String description, PackType type) {
		// This seems to be still manually deserialized
		JsonObject pack = getMetadataPackJson(packFormat, Component.literal(description), type);
		var metadata = new JsonObject();
		metadata.add("pack", pack);
		return GSON.toJson(metadata);
	}

	public static Component getName(ModMetadata info) {
		if (info.getId() != null) {
			return Component.literal(info.getId());
		} else {
			return Component.translatable("pack.name.fabricMod", info.getId());
		}
	}

	/**
	 * Creates the default data pack config that replaces
	 * {@code DataPackConfig.DEFAULT} used in vanilla.
	 * @return the default data pack config
	 */
	public static WorldDataConfiguration createDefaultDataConfiguration() {
		var modResourcePackCreator = new ModResourcePackCreator(PackType.SERVER_DATA);
		var moddedResourcePacks = new ArrayList<Pack>();
		modResourcePackCreator.loadPacks(moddedResourcePacks::add);

		var enabled = new ArrayList<String>(DataPackConfig.DEFAULT.getEnabled());
		var disabled = new ArrayList<String>(DataPackConfig.DEFAULT.getDisabled());

		// This ensures that any built-in registered data packs by mods which needs to be enabled by default are
		// as the data pack selection screen automatically put any data pack as disabled except the Default data pack.
		for (Pack profile : moddedResourcePacks) {
			if (profile.getPackSource() == ModResourcePackCreator.RESOURCE_PACK_SOURCE) {
				enabled.add(profile.getId());
				continue;
			}

			boolean enabledByDefault = false;

			try (Stream<PackResources> packs = profile.open()) {
				for (PackResources pack : packs.toList()) {
					enabledByDefault |= isEnabledByDefault(pack);
				}
			}

			if (enabledByDefault) {
				enabled.add(profile.getId());
			} else {
				disabled.add(profile.getId());
			}
		}

		return new WorldDataConfiguration(
				new DataPackConfig(enabled, disabled),
				FeatureFlags.DEFAULT_FLAGS
		);
	}

	private static boolean isEnabledByDefault(PackResources pack) {
		try (pack) {
			return pack instanceof ModNioPackResources nioPack && nioPack.getActivationType().isEnabledByDefault();
		}
	}

	/**
	 * Vanilla enables all available datapacks automatically in TestServer#create, but it does so in alphabetical order,
	 * which means the Vanilla pack has higher precedence than modded, breaking our tests.
	 * To fix this, we move all modded pack profiles to the end of the list.
	 */
	public static DataPackConfig createTestServerSettings(List<String> enabled, List<String> disabled) {
		// Collect modded profiles
		var moddedProfiles = new HashSet<String>();
		var modResourcePackCreator = new ModResourcePackCreator(PackType.SERVER_DATA);
		modResourcePackCreator.loadPacks(profile -> moddedProfiles.add(profile.getId()));

		// Remove them from the enabled list
		var moveToTheEnd = new ArrayList<String>();

		for (Iterator<String> it = enabled.iterator(); it.hasNext(); ) {
			String profile = it.next();

			if (moddedProfiles.contains(profile)) {
				moveToTheEnd.add(profile);
				it.remove();
			}
		}

		// Add back at the end
		enabled.addAll(moveToTheEnd);

		return new DataPackConfig(enabled, disabled);
	}

	/**
	 * Creates the PackRepository used by the KnownPacksManager and replaces
	 * {@code ServerPacksSource.createVanillaTrustedRepository} used by vanilla.
	 */
	public static PackRepository createModdedRepository() {
		return new PackRepository(
				new ServerPacksSource(new DirectoryValidator((path) -> true)),
				new ModResourcePackCreator(PackType.SERVER_DATA, true)
		);
	}

	public enum Order {
		BEFORE("before"),
		AFTER("after");

		private final String jsonKey;

		Order(String jsonKey) {
			this.jsonKey = jsonKey;
		}
	}
}
