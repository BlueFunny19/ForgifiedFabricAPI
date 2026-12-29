/*
 * Copyright (c) 2026 Sinytra
 * SPDX-License-Identifier: Apache-2.0
 */

package net.fabricmc.fabric.mixin.object.builder;

import java.util.Map;

import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;

@Mixin(value = EntityAttributeModificationEvent.class, remap = false)
public interface EntityAttributeModificationEventAccessor {
	@Accessor("entityAttributes")
	Map<EntityType<? extends LivingEntity>, Builder> fabric_getEntityAttributes();
}
