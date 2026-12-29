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
package net.fabricmc.fabric.test.registry.sync;

import static net.fabricmc.fabric.api.event.registry.DynamicRegistries.SyncOption.SKIP_WHEN_EMPTY;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.IntList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;
import org.slf4j.Logger;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.network.config.SynchronizeRegistriesTask;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.util.Util;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.api.event.registry.DynamicRegistrySetupCallback;
import net.fabricmc.fabric.api.event.registry.DynamicRegistryView;

public final class CustomDynamicRegistryTest implements ModInitializer {
	private static final Logger LOGGER = LogUtils.getLogger();

	public static final ResourceKey<Registry<TestDynamicObject>> TEST_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic"));
	public static final ResourceKey<Registry<TestNestedDynamicObject>> TEST_NESTED_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_nested"));
	public static final ResourceKey<Registry<TestDynamicObject>> TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_synced_1"));
	public static final ResourceKey<Registry<TestDynamicObject>> TEST_SYNCED_2_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_synced_2"));
	public static final ResourceKey<Registry<TestDynamicObject>> TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_synced_empty"));
	public static final ResourceKey<Registry<TestDynamicObject>> TEST_RELOADABLE =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_reloadable"));

	private static final ResourceKey<Registry<TestDynamicObject>> TEST_PENDING_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_synced_pending_empty"));
	private static final ResourceKey<Registry<HolderSet<TestDynamicObject>>> TEST_EMPTY_TAG_REFERENCES_REGISTRY_KEY =
			ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath("fabric", "test_dynamic_empty_tag_references"));
	private static final Identifier SYNCED_ID = Identifier.fromNamespaceAndPath("fabric-registry-sync-v0-testmod", "synced");
	private static final Identifier TAG_ID = Identifier.fromNamespaceAndPath("fabric-registry-sync-v0-testmod", "test");
	private static final Identifier EMPTY_TAG_ID = Identifier.fromNamespaceAndPath("fabric-registry-sync-v0-testmod", "empty");

	private static final ResourceKey<TestDynamicObject> SYNCED_ENTRY_KEY =
			ResourceKey.create(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY, SYNCED_ID);
	private static final TagKey<TestDynamicObject> TEST_DYNAMIC_OBJECT_TAG =
			TagKey.create(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY, TAG_ID);

	@Override
	public void onInitialize() {
		DynamicRegistries.register(TEST_DYNAMIC_REGISTRY_KEY, TestDynamicObject.CODEC);
		DynamicRegistries.registerSynced(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY, TestDynamicObject.CODEC, SKIP_WHEN_EMPTY);
		DynamicRegistries.registerSynced(TEST_NESTED_DYNAMIC_REGISTRY_KEY, TestNestedDynamicObject.CODEC);
		DynamicRegistries.registerSynced(TEST_PENDING_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY, TestDynamicObject.CODEC, SKIP_WHEN_EMPTY);
		DynamicRegistries.registerSynced(TEST_EMPTY_TAG_REFERENCES_REGISTRY_KEY,
				RegistryCodecs.holderSet(TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY).fieldOf("tag").codec());
		DynamicRegistries.registerReloadable(TEST_RELOADABLE, TestDynamicObject.CODEC);

		ModLoadingContext.get().getActiveContainer().getEventBus().addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
			if (!DataPackRegistriesHooks.isSyncedRegistry(TEST_PENDING_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY)) {
				throw new AssertionError("The pending registry must be processed before exercising late registration");
			}

			// Initialize vanilla's networkable key snapshot before adding the late registries.
			if (!RegistrySynchronization.isNetworkable(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY)) {
				throw new AssertionError("The pending populated registry must be networkable");
			}

			DynamicRegistries.registerSynced(TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY, TestDynamicObject.CODEC, SKIP_WHEN_EMPTY);
			DynamicRegistries.registerSynced(TEST_SYNCED_2_DYNAMIC_REGISTRY_KEY, TestDynamicObject.CODEC, TestDynamicObject.NETWORK_CODEC, SKIP_WHEN_EMPTY);
		}));

		ServerLifecycleEvents.SERVER_STARTED.register(CustomDynamicRegistryTest::verifyRegistrySync);

		DynamicRegistrySetupCallback.EVENT.register(registryView -> {
			addListenerForDynamic(registryView, TEST_DYNAMIC_REGISTRY_KEY);
			addListenerForDynamic(registryView, TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY);
			addListenerForDynamic(registryView, TEST_SYNCED_2_DYNAMIC_REGISTRY_KEY);
			addListenerForDynamic(registryView, TEST_NESTED_DYNAMIC_REGISTRY_KEY);
			addListenerForDynamic(registryView, TEST_RELOADABLE);
		});

		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
			// Check that the tag has applied
			Holder.Reference<TestDynamicObject> holder = registries.lookupOrThrow(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY)
					.getOrThrow(SYNCED_ENTRY_KEY);

			if (!holder.is(TEST_DYNAMIC_OBJECT_TAG)) {
				LOGGER.error("Required dynamic holder is not in the expected tag! client: " + client);
			}

			LOGGER.info("Found {} in tag {} (client: {})", holder, TEST_DYNAMIC_OBJECT_TAG, client);
		});
	}

	private static void verifyRegistrySync(MinecraftServer server) {
		RegistryAccess access = server.registryAccess();
		var pendingEmpty = access.lookupOrThrow(TEST_PENDING_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY);
		var lateEmpty = access.lookupOrThrow(TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY);
		var pendingPopulated = access.lookupOrThrow(TEST_SYNCED_1_DYNAMIC_REGISTRY_KEY);
		var latePopulated = access.lookupOrThrow(TEST_SYNCED_2_DYNAMIC_REGISTRY_KEY);
		var unfilteredEmpty = access.lookupOrThrow(TEST_NESTED_DYNAMIC_REGISTRY_KEY);

		for (var registry : List.of(pendingEmpty, lateEmpty)) {
			if (registry.size() != 0 || registry.get(TagKey.create(registry.key(), EMPTY_TAG_ID)).isEmpty()) {
				throw new AssertionError("Expected an empty registry with a loaded empty tag: " + registry.key());
			}
		}

		var references = access.lookupOrThrow(TEST_EMPTY_TAG_REFERENCES_REGISTRY_KEY);
		var fixtures = new RegistryAccess.ImmutableRegistryAccess(List.of(pendingEmpty, lateEmpty, pendingPopulated, latePopulated, unfilteredEmpty, references));
		var layers = new LayeredRegistryAccess<>(List.of(RegistryLayer.STATIC, RegistryLayer.WORLD))
				.replaceFrom(RegistryLayer.WORLD, fixtures.freeze());
		var task = new SynchronizeRegistriesTask(List.of(), layers);

		for (int sync = 0; sync < 2; sync++) {
			Map<ResourceKey<? extends Registry<?>>, ClientboundRegistryDataPacket> dataPackets = new HashMap<>();
			List<ClientboundUpdateTagsPacket> tagPackets = new ArrayList<>();
			task.handleResponse(List.of(), packet -> {
				if (packet instanceof ClientboundRegistryDataPacket data && dataPackets.putIfAbsent(data.registry(), data) != null) {
					throw new AssertionError("Sent duplicate registry data for " + data.registry());
				} else if (packet instanceof ClientboundUpdateTagsPacket tags) {
					tagPackets.add(tags);
				}
			});

			if (tagPackets.size() != 1) {
				throw new AssertionError("Expected one tag packet, got " + tagPackets.size());
			}

			var tags = tagPackets.getFirst().tags();
			for (var registry : List.of(pendingEmpty, lateEmpty)) {
				if (dataPackets.containsKey(registry.key()) || tags.containsKey(registry.key())) {
					throw new AssertionError("Sent registry or tag data for empty opted-in registry " + registry.key());
				}
			}

			var unfilteredData = dataPackets.get(unfilteredEmpty.key());
			var unfilteredTags = tags.get(unfilteredEmpty.key());
			if (unfilteredData == null || !unfilteredData.entries().isEmpty()
					|| unfilteredTags == null || !IntList.of().equals(unfilteredTags.tags().get(EMPTY_TAG_ID))) {
				throw new AssertionError("An empty registry and its tag must sync without SKIP_WHEN_EMPTY");
			}

			for (var registry : List.of(pendingPopulated, latePopulated)) {
				var data = dataPackets.get(registry.key());
				var tagPayload = tags.get(registry.key());
				int entryId = registry.getId(registry.get(SYNCED_ID).orElseThrow().value());
				if (data == null || data.entries().size() != 1 || !data.entries().getFirst().id().equals(SYNCED_ID)
						|| data.entries().getFirst().data().isEmpty()) {
					throw new AssertionError("Missing populated registry data for " + registry.key());
				}
				if (tagPayload == null || !IntList.of(entryId).equals(tagPayload.tags().get(TAG_ID))) {
					throw new AssertionError("Missing populated registry tag data for " + registry.key());
				}
			}

			verifyOmittedTagDecodes(fixtures, dataPackets, tags);
		}
	}

	private static void verifyOmittedTagDecodes(
			RegistryAccess fixtures,
			Map<ResourceKey<? extends Registry<?>>, ClientboundRegistryDataPacket> dataPackets,
			Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags) {
		Map<ResourceKey<? extends Registry<?>>, RegistryDataLoader.NetworkedRegistryData> received = new HashMap<>();
		dataPackets.forEach((key, packet) -> received.put(key, new RegistryDataLoader.NetworkedRegistryData(
				packet.entries(), tags.getOrDefault(key, TagNetworkSerialization.NetworkPayload.EMPTY))));

		// Like the client, load all locally known registries, including the ones with no packet.
		var definitions = RegistryDataLoader.SYNCHRONIZED_REGISTRIES.stream()
				.filter(data -> fixtures.lookup(data.key()).isPresent())
				.toList();
		var decoded = RegistryDataLoader.load(received, ResourceProvider.EMPTY, List.of(), definitions, Util.backgroundExecutor()).join();
		var referenced = decoded.lookupOrThrow(TEST_EMPTY_TAG_REFERENCES_REGISTRY_KEY).get(SYNCED_ID).orElseThrow().value();
		var emptyTag = TagKey.create(TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY, EMPTY_TAG_ID);
		var bound = decoded.lookupOrThrow(TEST_EMPTY_SYNCED_DYNAMIC_REGISTRY_KEY).getOrThrow(emptyTag);
		if (referenced != bound || referenced.size() != 0) {
			throw new AssertionError("Expected the decoded holder set to be bound to " + emptyTag + " with no members");
		}
	}

	private static void addListenerForDynamic(DynamicRegistryView registryView, ResourceKey<? extends Registry<?>> key) {
		registryView.registerEntryAdded(key, (rawId, id, object) -> {
			LOGGER.info("Loaded entry of {}: {} = {}", key, id, object);
		});
	}
}
