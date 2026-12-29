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
package net.fabricmc.fabric.impl.object.builder;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.mixin.object.builder.EntityAttributeModificationEventAccessor;

public final class FabricDefaultAttributeRegistryImpl {
	public static void invokeModify(EntityAttributeModificationEvent event) {
		var context = new ModifyContextImpl(event);
		FabricDefaultAttributeRegistry.MODIFY.invoker().modify(context);
		context.pending.putAll(context.modified);
	}

	private static final class ModifyContextImpl implements FabricDefaultAttributeRegistry.ModifyContext {
		private final EntityAttributeModificationEvent event;
		private final Map<EntityType<? extends LivingEntity>, Builder> pending;
		private final Map<EntityType<? extends LivingEntity>, Builder> modified = new HashMap<>();

		private ModifyContextImpl(EntityAttributeModificationEvent event) {
			this.event = event;
			this.pending = ((EntityAttributeModificationEventAccessor) event).fabric_getEntityAttributes();
		}

		@Override
		public void modify(Predicate<EntityType<? extends LivingEntity>> entityTypePredicate, FabricDefaultAttributeRegistry.ModifyConsumer consumer) {
			for (var type : event.getTypes()) {
				if (entityTypePredicate.test(type)) {
					consumer.accept(type, modified.computeIfAbsent(type, this::seedBuilder));
				}
			}
		}

		private Builder seedBuilder(EntityType<? extends LivingEntity> type) {
			Builder builder = new Builder(DefaultAttributes.getSupplier(type));
			// Include native edits already made during this event as well as the effective defaults.
			Builder pendingBuilder = pending.get(type);
			if (pendingBuilder != null) {
				builder.combine(pendingBuilder);
			}

			return builder;
		}
	}

	private FabricDefaultAttributeRegistryImpl() {
	}
}
