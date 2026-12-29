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
package net.fabricmc.fabric.impl.registry.sync;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.serialization.Codec;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;
import net.neoforged.neoforge.registries.NewDatapackRegistryEvent;
import org.jetbrains.annotations.Unmodifiable;
import org.jspecify.annotations.Nullable;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.fabricmc.fabric.mixin.registry.sync.NewDatapackRegistryEventAccessor;

public final class DynamicRegistriesImpl {
    private static final List<PendingRegistry<?>> PENDING_REGISTRIES = new ArrayList<>();
    private static final Set<ResourceKey<? extends Registry<?>>> SKIP_EMPTY_SYNC_REGISTRIES =
            ConcurrentHashMap.newKeySet();
    public static final Set<ResourceKey<? extends Registry<?>>> FABRIC_DYNAMIC_REGISTRY_KEYS =
            ConcurrentHashMap.newKeySet();

    private static boolean initialized;

    static {
        // NeoForge 26.3 reads WORLD_REGISTRIES while initializing DataPackRegistriesHooks.
        // Initialize the hooks first so RegistryDataLoader can safely call back into them.
        DataPackRegistriesHooks.isWorldRegistry(Registries.BIOME);
    }

    private DynamicRegistriesImpl() {
    }

    public static synchronized @Unmodifiable List<RegistryDataLoader.RegistryData<?>> getAllDynamicRegistries() {
        List<RegistryDataLoader.RegistryData<?>> all = new ArrayList<>(RegistryDataLoader.WORLD_REGISTRIES);
        all.addAll(RegistryDataLoader.DIMENSION_REGISTRIES);
        all.addAll(RegistryDataLoader.RELOADABLE_REGISTRIES);
        return List.copyOf(all);
    }

    public static synchronized @Unmodifiable List<RegistryDataLoader.RegistryData<?>> getWorldRegistries() {
        return List.copyOf(RegistryDataLoader.WORLD_REGISTRIES);
    }

    public static synchronized @Unmodifiable List<RegistryDataLoader.RegistryData<?>> getReloadableRegistries() {
        return List.copyOf(RegistryDataLoader.RELOADABLE_REGISTRIES);
    }

    public static <T> void register(ResourceKey<? extends Registry<T>> key, Codec<T> serverCodec) {
        register(key, serverCodec, null, false, false);
    }

    public static <T> void registerSynced(ResourceKey<? extends Registry<T>> key, Codec<T> serverCodec,
                                          Codec<T> networkCodec, DynamicRegistries.SyncOption... options) {
        Objects.requireNonNull(networkCodec, "Network codec cannot be null");
        Objects.requireNonNull(options, "Options cannot be null");

        boolean skipWhenEmpty = false;
        for (DynamicRegistries.SyncOption option : options) {
            if (option == DynamicRegistries.SyncOption.SKIP_WHEN_EMPTY) {
                skipWhenEmpty = true;
                break;
            }
        }

        register(key, serverCodec, networkCodec, false, skipWhenEmpty);
    }

    public static <T> void registerReloadable(ResourceKey<? extends Registry<T>> key, Codec<T> serverCodec) {
        register(key, serverCodec, null, true, false);
    }

    public static boolean shouldSkipSync(Registry<?> registry) {
        return registry.size() == 0 && SKIP_EMPTY_SYNC_REGISTRIES.contains(registry.key());
    }

    @SuppressWarnings("unchecked")
    private static synchronized <T> void register(ResourceKey<? extends Registry<T>> key, Codec<T> serverCodec,
                                                   @Nullable Codec<T> networkCodec, boolean reloadable, boolean skipWhenEmpty) {
        Objects.requireNonNull(key, "Registry key cannot be null");
        Objects.requireNonNull(serverCodec, "Server codec cannot be null");

        if (FABRIC_DYNAMIC_REGISTRY_KEYS.contains(key) || DataPackRegistriesHooks.isWorldRegistry(key)
                || DataPackRegistriesHooks.isReloadableRegistry(key)
                || RegistryDataLoader.DIMENSION_REGISTRIES.stream().anyMatch(data -> data.key().equals(key))) {
            throw new IllegalArgumentException("Dynamic registry " + key + " has already been registered!");
        }

        var registry = new PendingRegistry<>((ResourceKey<Registry<T>>) key, serverCodec, networkCodec, reloadable);
        if (initialized) {
            // Launchpad invokes Fabric mod entrypoints after NeoForge posts the registry event.
            NewDatapackRegistryEvent event = NewDatapackRegistryEventAccessor.create();
            registry.register(event);
            ((NewDatapackRegistryEventAccessor) (Object) event).invokeProcess();
        } else {
            PENDING_REGISTRIES.add(registry);
        }
        if (skipWhenEmpty) {
            SKIP_EMPTY_SYNC_REGISTRIES.add(key);
        }
        FABRIC_DYNAMIC_REGISTRY_KEYS.add(key);
    }

    static synchronized void onNewDatapackRegistries(NewDatapackRegistryEvent event) {
        for (PendingRegistry<?> registry : PENDING_REGISTRIES) {
            registry.register(event);
        }
        PENDING_REGISTRIES.clear();
        initialized = true;
    }

    private record PendingRegistry<T>(ResourceKey<Registry<T>> key, Codec<T> serverCodec,
                                      @Nullable Codec<T> networkCodec, boolean reloadable) {
        void register(NewDatapackRegistryEvent event) {
            if (this.reloadable) {
                event.reloadableRegistry(this.key, this.serverCodec);
            } else {
                event.worldRegistry(this.key, this.serverCodec, this.networkCodec);
            }
        }
    }
}
