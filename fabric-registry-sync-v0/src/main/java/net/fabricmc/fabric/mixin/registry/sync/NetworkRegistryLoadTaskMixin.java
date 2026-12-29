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
package net.fabricmc.fabric.mixin.registry.sync;

import java.util.Map;

import com.mojang.serialization.Lifecycle;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.NetworkRegistryLoadTask;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryLoadTask;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.impl.registry.sync.DynamicRegistriesImpl;

@Mixin(NetworkRegistryLoadTask.class)
abstract class NetworkRegistryLoadTaskMixin<T> extends RegistryLoadTask<T> {
	@Shadow
	@Final
	private Map<ResourceKey<? extends Registry<?>>, RegistryDataLoader.NetworkedRegistryData> entries;

	protected NetworkRegistryLoadTaskMixin(RegistryDataLoader.RegistryData<T> data, Lifecycle lifecycle, Map<ResourceKey<?>, Exception> loadingErrors) {
		super(data, lifecycle, loadingErrors);
	}

	@Override
	public boolean freezeRegistry(Map<ResourceKey<?>, Exception> loadingErrors) {
		if (!this.entries.containsKey(this.registryKey()) && DynamicRegistriesImpl.shouldSkipSync(this.registry)) {
			// Other registry codecs can create named tag placeholders even when this registry was omitted.
			((MappedRegistry<?>) this.registry).bindAllTagsToEmpty();
		}

		return super.freezeRegistry(loadingErrors);
	}
}
