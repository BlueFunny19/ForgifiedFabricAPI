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
package net.fabricmc.fabric.mixin.content.registry.fluid;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.impl.content.registry.ContentRegistriesImpl.Current;
import net.fabricmc.fabric.impl.content.registry.ContentRegistriesImpl.CurrentRun;
import net.fabricmc.fabric.impl.content.registry.ContentRegistriesImpl.FabricPushPredicate;
import net.fabricmc.fabric.impl.content.registry.ContentRegistriesImpl.TaggedFluidCurrent;
import net.fabricmc.fabric.impl.content.registry.fluid.EntityFluidInteractionRegistryImpl;

@Mixin(EntityFluidInteraction.class)
public class EntityFluidInteractionMixin implements TaggedFluidCurrent {
	@Unique
	private Holder<Fluid> fabric_api$firstHolder;
	@Unique
	private Holder<Fluid> fabric_api$currentHolder;
	@Unique
	private CurrentAccumulatorMixin fabric_api$firstCurrent;
	@Unique
	private Vec3 fabric_api$firstFlow;
	@Unique
	private double fabric_api$firstHeight;
	@Unique
	private int fabric_api$firstCount;
	@Unique
	private List<CurrentRun> fabric_api$mixedRuns;

	@Inject(method = "update(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Z", at = @At("HEAD"))
	private void clearTaggedCurrent(CallbackInfoReturnable<Boolean> cir) {
		this.fabric_api$firstHolder = null;
		this.fabric_api$currentHolder = null;
		this.fabric_api$firstCurrent = null;
		this.fabric_api$firstFlow = null;

		if (this.fabric_api$mixedRuns != null) {
			this.fabric_api$mixedRuns.clear();
		}
	}

	@WrapOperation(method = "update(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Z",
			at = @At(value = "INVOKE", target = "Ljava/util/function/Predicate;test(Ljava/lang/Object;)Z"))
	private boolean shouldCollectTaggedCurrent(Predicate<FluidType> predicate, Object type, Operation<Boolean> original,
			@Local(argsOnly = true) Entity entity, @Local(ordinal = 1) Holder<Fluid> holder) {
		if (original.call(predicate, type)) {
			return true;
		}

		if (predicate instanceof FabricPushPredicate && entity.isPushedByFluid()) {
			for (TagKey<Fluid> tag : EntityFluidInteractionRegistryImpl.getTrackedFluids()) {
				if (holder.is(tag)) {
					return true;
				}
			}
		}

		return false;
	}

	@Inject(method = "getCurrentAccumulatorFor(Lnet/minecraft/core/Holder;)Lnet/minecraft/world/entity/EntityFluidInteraction$CurrentAccumulator;",
			at = @At("RETURN"))
	private void selectCurrentHolder(Holder<Fluid> holder, CallbackInfoReturnable<CurrentAccumulatorMixin> cir) {
		if (holder == this.fabric_api$currentHolder) {
			return;
		}

		if (this.fabric_api$firstHolder == null) {
			this.fabric_api$firstHolder = holder;
			this.fabric_api$firstCurrent = cir.getReturnValue();
		} else if (this.fabric_api$firstFlow == null) {
			// The first accumulator still contains only the first holder, even if the next holder shares its type.
			this.fabric_api$firstFlow = this.fabric_api$firstCurrent.getAccumulatedCurrent();
			this.fabric_api$firstHeight = this.fabric_api$firstCurrent.getHeight();
			this.fabric_api$firstCount = this.fabric_api$firstCurrent.getCurrentCount();

			if (this.fabric_api$mixedRuns == null) {
				this.fabric_api$mixedRuns = new ArrayList<>();
			}
		}

		this.fabric_api$currentHolder = holder;
	}

	@ModifyExpressionValue(method = "update(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/material/FluidState;getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 collectTaggedCurrent(Vec3 flow, @Local(ordinal = 0) double entityY, @Local(ordinal = 3) double fluidTop) {
		if (this.fabric_api$firstFlow != null) {
			// Preserve scan order across native types; group adjacent samples only when their weights cannot differ.
			double height = Math.min(fluidTop - entityY, 0.4);
			CurrentRun run = this.fabric_api$mixedRuns.isEmpty() ? null : this.fabric_api$mixedRuns.getLast();

			if (run == null || run.holder != this.fabric_api$currentHolder || height > run.height) {
				run = new CurrentRun(this.fabric_api$currentHolder, height);
				this.fabric_api$mixedRuns.add(run);
			}

			run.add(flow, 1);
		}

		return flow;
	}

	@Override
	public void fabric_api$applyTaggedCurrent(TagKey<Fluid> tag, Entity entity, double scale) {
		if (this.fabric_api$firstHolder == null) {
			return;
		}

		boolean firstMatches = this.fabric_api$firstHolder.is(tag);

		if (this.fabric_api$firstFlow == null) {
			if (firstMatches) {
				this.fabric_api$firstCurrent.callApplyTo(entity, scale);
			}

			return;
		}

		Current total = new Current();
		double height = 0;

		if (firstMatches) {
			total.add(this.fabric_api$firstFlow, this.fabric_api$firstCount);
			height = this.fabric_api$firstHeight;
		}

		for (CurrentRun run : this.fabric_api$mixedRuns) {
			if (run.holder.is(tag)) {
				height = Math.max(height, run.height);
				total.add(run, height < 0.4 ? height : 1.0);
			}
		}

		total.applyTo(entity, scale);
	}

	@Inject(method = "applyCurrentTo(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/entity/Entity;D)V",
			at = @At("HEAD"), cancellable = true)
	private void applyCustomFluidCurrent(TagKey<Fluid> fluid, Entity entity, double scale, CallbackInfo ci) {
		if (fluid != FluidTags.WATER && fluid != FluidTags.LAVA) {
			EntityFluidInteraction interaction = (EntityFluidInteraction) (Object) this;

			if (interaction.isInFluid(fluid)) {
				this.fabric_api$applyTaggedCurrent(fluid, entity, scale);
			}

			ci.cancel();
		}
	}
}
