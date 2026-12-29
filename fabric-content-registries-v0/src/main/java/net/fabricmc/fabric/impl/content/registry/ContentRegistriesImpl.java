// Modified for NeoForge 26.3 by BlueFunny and OpenAI Codex on 2026-12-29.
package net.fabricmc.fabric.impl.content.registry;

import java.util.function.Predicate;

import net.neoforged.neoforge.fluids.FluidType;

import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

public final class ContentRegistriesImpl {
	private ContentRegistriesImpl() {
	}

	public static void applyCurrentTo(EntityFluidInteraction interaction, TagKey<Fluid> fluid, Entity entity, double scale) {
		((TaggedFluidCurrent) interaction).fabric_api$applyTaggedCurrent(fluid, entity, scale);
	}

	// Mark entity tick updates for Fabric's holder-based push test without changing direct updates.
	public record FabricPushPredicate(Predicate<FluidType> delegate) implements Predicate<FluidType> {
		@Override
		public boolean test(FluidType type) {
			return this.delegate.test(type);
		}
	}

	public interface TaggedFluidCurrent {
		void fabric_api$applyTaggedCurrent(TagKey<Fluid> tag, Entity entity, double scale);
	}

	public static class Current {
		private double x;
		private double y;
		private double z;
		private int count;

		public void add(Vec3 flow, int count) {
			this.x += flow.x;
			this.y += flow.y;
			this.z += flow.z;
			this.count += count;
		}

		public void add(Current current, double weight) {
			this.x += current.x * weight;
			this.y += current.y * weight;
			this.z += current.z * weight;
			this.count += current.count;
		}

		public void applyTo(Entity entity, double scale) {
			if (this.count == 0) {
				return;
			}

			Vec3 current = new Vec3(this.x, this.y, this.z);
			// From EntityFluidInteraction.CurrentAccumulator#applyTo
			if (!(current.lengthSqr() < 1.0E-5F)) {
				Vec3 impulse = entity instanceof Player ? current.scale(1.0 / this.count) : current.normalize();
				Vec3 oldMovement = entity.getDeltaMovement();
				impulse = impulse.scale(scale);

				if (Math.abs(oldMovement.x) < 0.003 && Math.abs(oldMovement.z) < 0.003 && impulse.length() < 0.0045000000000000005) {
					impulse = impulse.normalize().scale(0.0045000000000000005);
				}

				entity.addDeltaMovement(impulse);
			}
		}
	}

	public static final class CurrentRun extends Current {
		public final Holder<Fluid> holder;
		public final double height;

		public CurrentRun(Holder<Fluid> holder, double height) {
			this.holder = holder;
			this.height = height;
		}
	}
}
