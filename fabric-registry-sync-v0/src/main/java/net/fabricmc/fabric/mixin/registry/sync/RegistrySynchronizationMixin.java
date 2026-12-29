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

package net.fabricmc.fabric.mixin.registry.sync;

import java.util.Optional;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.neoforged.neoforge.registries.DataPackRegistriesHooks;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.resources.ResourceKey;

import net.fabricmc.fabric.impl.registry.sync.DynamicRegistriesImpl;

@Mixin(RegistrySynchronization.class)
abstract class RegistrySynchronizationMixin {
	@ModifyExpressionValue(method = "packRegistry", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/RegistryAccess;lookup(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;"))
	private static Optional<Registry<?>> skipEmptyRegistryData(Optional<Registry<?>> registry) {
		return registry.isPresent() && DynamicRegistriesImpl.shouldSkipSync(registry.get()) ? Optional.empty() : registry;
	}

	@Dynamic("Networkable registry predicate used for tag synchronization")
	@ModifyReturnValue(method = "lambda$ownedNetworkableRegistries$0", at = @At("RETURN"))
	private static boolean skipEmptyRegistryTags(boolean networkable, RegistryAccess.RegistryEntry<?> entry) {
		return networkable && !DynamicRegistriesImpl.shouldSkipSync(entry.value());
	}

	@ModifyReturnValue(method = "isNetworkable", at = @At("RETURN"))
	private static boolean includeLateRegistries(boolean networkable, ResourceKey<? extends Registry<?>> key) {
		// Vanilla's key snapshot may predate a late datapack registry registration.
		return networkable || DataPackRegistriesHooks.isSyncedRegistry(key);
	}
}
