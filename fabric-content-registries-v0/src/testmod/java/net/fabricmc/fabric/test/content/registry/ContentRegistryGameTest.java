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
package net.fabricmc.fabric.test.content.registry;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class ContentRegistryGameTest {
	private static final TagKey<Fluid> STILL_WATER_CURRENT = TagKey.create(Registries.FLUID,
			Identifier.fromNamespaceAndPath(ContentRegistryTest.MOD_ID, "still_water_current"));
	private static final TagKey<Fluid> OPPOSING_CURRENTS = TagKey.create(Registries.FLUID,
			Identifier.fromNamespaceAndPath(ContentRegistryTest.MOD_ID, "opposing_currents"));

	private void smelt(GameTestHelper helper, ItemStack fuelStack, BiConsumer<AbstractFurnaceBlockEntity, HopperBlockEntity> callback) {
		// Create a furnace to simulate smelting in
		// A blast furnace will smelt twice as fast, so it is used here
		var furnacePos = new BlockPos(0, 1, 0);
		BlockState furnaceState = Blocks.BLAST_FURNACE.defaultBlockState();

		helper.setBlock(furnacePos, furnaceState);
		AbstractFurnaceBlockEntity furnace = helper.getBlockEntity(furnacePos, AbstractFurnaceBlockEntity.class);

		// Create a hopper that attempts to insert fuel into the furnace
		BlockPos hopperPos = furnacePos.east();
		BlockState hopperState = Blocks.HOPPER.defaultBlockState()
				.setValue(HopperBlock.FACING, helper.getTestRotation().rotate(Direction.WEST));

		helper.setBlock(hopperPos, hopperState);
		HopperBlockEntity hopper = helper.getBlockEntity(hopperPos, HopperBlockEntity.class);

		// Insert the fuel into the hopper, which transfers it into the furnace
		hopper.setItem(0, fuelStack.copy());

		// Insert the item that should be smelted into the furnace
		// Smelting a single item takes 200 fuel time
		furnace.setItem(0, new ItemStack(Items.RAW_IRON, 1));

		helper.runAfterDelay(105, () -> callback.accept(furnace, hopper));
	}

	private void smeltCompleted(GameTestHelper helper, ItemStack fuelStack) {
		smelt(helper, fuelStack, (furnace, hopper) -> {
			helper.assertTrue(hopper.isEmpty(), Component.literal("fuel hopper should have been emptied"));

			helper.assertTrue(furnace.getItem(0).isEmpty(), Component.literal("furnace input slot should have been emptied"));
			helper.assertTrue(furnace.getItem(0).isEmpty(), Component.literal("furnace fuel slot should have been emptied"));
			helper.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(Items.IRON_INGOT, 1)), Component.literal("one iron ingot should have been smelted and placed into the furnace output slot"));

			helper.succeed();
		});
	}

	private void smeltFailed(GameTestHelper helper, ItemStack fuelStack) {
		smelt(helper, fuelStack, (furnace, hopper) -> {
			helper.assertTrue(ItemStack.matches(hopper.getItem(0), fuelStack), Component.literal("fuel hopper should not have been emptied"));

			helper.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.RAW_IRON, 1)), Component.literal("furnace input slot should not have been emptied"));
			helper.assertTrue(furnace.getItem(1).isEmpty(), Component.literal("furnace fuel slot should not have been filled"));
			helper.assertTrue(furnace.getItem(2).isEmpty(), Component.literal("furnace output slot should not have been filled"));

			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelIncludedByItem(GameTestHelper helper) {
		// Item with 50 fuel time x4 = 200 fuel time
		smeltCompleted(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_INCLUDED_BY_ITEM, 4));
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelIncludedByTag(GameTestHelper helper) {
		// Item in tag with 100 fuel time x2 = 200 fuel time
		smeltCompleted(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_INCLUDED_BY_TAG, 2));
	}

	@GameTest(maxTicks = 110)
	public void testSmeltingFuelExcludedByTag(GameTestHelper helper) {
		// Item is in both the smelting fuels tag and the excluded smithing fuels tag
		smeltFailed(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_EXCLUDED_BY_TAG));
	}

//	@GameTest(maxTicks = 110) FIXME
//	public void testSmeltingFuelExcludedByVanillaTag(GameTestHelper helper) {
//		// Item is in both the smelting fuel tag and vanilla's excluded non-flammable wood tag
//		smeltFailed(helper, new ItemStack(ContentRegistryTest.SMELTING_FUEL_EXCLUDED_BY_VANILLA_TAG));
//	}

	@GameTest
	public void testOxidizableBlocksRegistry(GameTestHelper helper) {
		// Test de-oxidation. (the registry does not make the blocks oxidize.)
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = new BlockPos(0, 1, 0);
		helper.setBlock(pos, Blocks.DIAMOND_ORE);
		ItemStack axe = new ItemStack(Items.NETHERITE_AXE);
		player.setItemInHand(InteractionHand.MAIN_HAND, axe);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.GOLD_ORE, pos);
		helper.assertValueEqual(axe.getDamageValue(), 1, Component.literal("axe damage"));
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.IRON_ORE, pos);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.COPPER_ORE, pos);
		helper.succeed();
	}

	@GameTest
	public void testWaxableBlocksRegistry(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		BlockPos pos = new BlockPos(0, 1, 0);
		helper.setBlock(pos, Blocks.DIAMOND_ORE);
		ItemStack honeycomb = new ItemStack(Items.HONEYCOMB, 64);
		player.setItemInHand(InteractionHand.MAIN_HAND, honeycomb);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.DEEPSLATE_DIAMOND_ORE, pos);
		helper.assertValueEqual(honeycomb.getCount(), 63, Component.literal("honeycomb count"));
		ItemStack axe = new ItemStack(Items.NETHERITE_AXE);
		player.setItemInHand(InteractionHand.MAIN_HAND, axe);
		helper.useBlock(pos, player);
		helper.assertBlockPresent(Blocks.DIAMOND_ORE, pos);
		helper.assertValueEqual(axe.getDamageValue(), 1, Component.literal("axe damage"));
		helper.succeed();
	}

	@GameTest
	public void waterCurrentIgnoresUnresolvedFluid(GameTestHelper helper) {
		Entity entity = spawnInFlowingFluid(helper, (LiquidBlock) Blocks.WATER);
		assertFluidCurrent(helper, entity, FluidTags.WATER, true);
		helper.succeed();
	}

	@GameTest
	public void customFluidTagAppliesCurrent(GameTestHelper helper) {
		Entity entity = spawnInFlowingFluid(helper, ContentRegistryTest.TEST_FLUID_BLOCK);
		assertFluidCurrent(helper, entity, ContentRegistryTest.TEST_FLUID_KEY, true);

		// The tick must collect the Fabric push even though NeoForge's polyfilled type disables native push.
		entity.setDeltaMovement(Vec3.ZERO);
		entity.baseTick();
		Direction upstream = helper.getAbsoluteDirection(Direction.EAST);
		Vec3 expected = new Vec3(upstream.getStepX() * 0.02f, 0, upstream.getStepZ() * 0.02f);
		helper.assertTrue(entity.getDeltaMovement().distanceToSqr(expected) < 1e-12,
				"Unexpected Fabric push from the entity tick: " + entity.getDeltaMovement());

		var interaction = entity.getFluidInteraction();
		helper.assertTrue(interaction.update(entity, true), "The entity must still touch the flowing fluid");
		entity.setDeltaMovement(Vec3.ZERO);
		interaction.applyCurrentTo(ContentRegistryTest.TEST_FLUID_KEY, entity, 0.1);
		helper.assertValueEqual(entity.getDeltaMovement(), Vec3.ZERO, "No current after an update ignoring currents");
		helper.succeed();
	}

	@GameTest
	public void customFluidTagDoesNotApplyNonMemberCurrent(GameTestHelper helper) {
		Entity entity = spawnInFlowingFluid(helper, (LiquidBlock) Blocks.WATER);
		helper.assertTrue(Blocks.WATER.defaultBlockState().getFluidState().is(STILL_WATER_CURRENT),
				"The fixture tag must contain the water source only");
		assertFluidCurrent(helper, entity, FluidTags.WATER, true);
		assertFluidCurrent(helper, entity, STILL_WATER_CURRENT, false);
		helper.succeed();
	}

	@GameTest
	public void customFluidTagOnlyUsesMemberCurrentInMixedContact(GameTestHelper helper) {
		BlockPos source = new BlockPos(3, 1, 3);
		BlockState flowingWater = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);

		for (int dx = -1; dx <= 1; dx++) {
			helper.setBlock(source.offset(dx, 0, -1), Blocks.STONE);
			helper.setBlock(source.offset(dx, 0, 1), Blocks.STONE);
		}

		helper.setBlock(source.west(2), Blocks.STONE);
		helper.setBlock(source.east(2), Blocks.STONE);
		helper.setBlock(source, Blocks.WATER);
		helper.setBlock(source.west(), flowingWater);
		helper.setBlock(source.east(), flowingWater);

		// Center the armor stand on the west face so it touches the still source and just the west flow.
		Entity entity = helper.spawn(EntityTypes.ARMOR_STAND, Vec3.atBottomCenterOf(source).add(-0.5, 0, 0));
		var interaction = entity.getFluidInteraction();
		helper.assertTrue(interaction.update(entity, false), "The entity must touch the water");
		assertFluidCurrent(helper, entity, FluidTags.WATER, true);
		helper.assertTrue(interaction.isInFluid(STILL_WATER_CURRENT), "The entity must touch the tagged source");
		entity.setDeltaMovement(Vec3.ZERO);
		interaction.applyCurrentTo(STILL_WATER_CURRENT, entity, 0.1);
		helper.assertValueEqual(entity.getDeltaMovement(), Vec3.ZERO, "Current from the stationary source");
		helper.succeed();
	}

	@GameTest
	public void customFluidTagSharesRunningDepthAcrossTypes(GameTestHelper helper) {
		BlockPos west = new BlockPos(3, 1, 3);
		BlockPos east = west.east();
		helper.setBlock(west.west(), Blocks.WATER);
		helper.setBlock(east.east(), ContentRegistryTest.TEST_FLUID_BLOCK);
		Entity entity = helper.spawn(EntityTypes.ARMOR_STAND, Vec3.atBottomCenterOf(west).add(0.5, 0, 0));
		var interaction = entity.getFluidInteraction();
		Direction downstream = helper.getAbsoluteDirection(Direction.EAST);
		boolean waterFirst = downstream.getStepX() + downstream.getStepZ() > 0;
		double scale = 0.1;
		Vec3 waterImpulse = new Vec3(downstream.getStepX() * scale, 0, downstream.getStepZ() * scale);

		for (boolean shallowFirst : new boolean[] {false, true}) {
			boolean waterIsDeep = waterFirst != shallowFirst;
			helper.setBlock(west, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, waterIsDeep ? 2 : 6));
			helper.setBlock(east, ContentRegistryTest.TEST_FLUID_BLOCK.defaultBlockState().setValue(LiquidBlock.LEVEL, waterIsDeep ? 6 : 2));
			helper.assertTrue(interaction.update(entity, false), "The entity must touch both flowing fluids");

			assertFluidCurrent(helper, entity, ContentRegistryTest.TEST_FLUID_KEY, true);
			entity.setDeltaMovement(Vec3.ZERO);
			interaction.applyCurrentTo(FluidTags.WATER, entity, scale);
			helper.assertTrue(entity.getDeltaMovement().distanceToSqr(waterImpulse) < 1e-12,
					"Native water current must be independent of the tag: " + entity.getDeltaMovement());

			entity.setDeltaMovement(Vec3.ZERO);
			interaction.applyCurrentTo(OPPOSING_CURRENTS, entity, scale);
			// A deep first sample gives both flows full weight. A shallow first sample stays shallow.
			Vec3 expected = shallowFirst ? waterImpulse.scale(waterIsDeep ? 1 : -1) : Vec3.ZERO;
			helper.assertTrue(entity.getDeltaMovement().distanceToSqr(expected) < 1e-12,
					"Unexpected tag current with shallow flow first=" + shallowFirst + ": " + entity.getDeltaMovement());
		}

		helper.succeed();
	}

	@GameTest
	public void customFluidTagCurrentFollowsReload(GameTestHelper helper) {
		Entity entity = spawnInFlowingFluid(helper, ContentRegistryTest.TEST_FLUID_BLOCK);
		BlockPos submerged = new BlockPos(5, 1, 5);
		helper.setBlock(submerged, ContentRegistryTest.RELOAD_FLUID_BLOCK);
		helper.setBlock(submerged.above(), ContentRegistryTest.RELOAD_FLUID_BLOCK);
		Mannequin swimmer = helper.spawn(EntityTypes.MANNEQUIN, submerged);
		var server = helper.getLevel().getServer();
		var repository = server.getPackRepository();
		// Test discovery runs before the initializer can register its blocks and items.
		TagKey<Fluid> reloadedCurrent = TagKey.create(Registries.FLUID, ContentRegistryTest.FLUID_RELOAD_PACK);
		String packId = ContentRegistryTest.FLUID_RELOAD_PACK.toString();
		List<String> originalPacks = List.copyOf(repository.getSelectedIds());
		helper.assertTrue(repository.getPack(packId) != null, "The fluid reload test pack is missing");

		boolean initiallyEnabled = originalPacks.contains(packId);
		assertFluidCurrent(helper, entity, reloadedCurrent, initiallyEnabled);
		assertNativeFluidBehavior(helper, swimmer, initiallyEnabled);
		List<String> testPacks = new ArrayList<>(originalPacks);

		if (initiallyEnabled) {
			testPacks.remove(packId);
		} else {
			testPacks.add(packId);
		}

		try {
			server.reloadResources(testPacks).join();
			assertFluidCurrent(helper, entity, reloadedCurrent, !initiallyEnabled);
			assertNativeFluidBehavior(helper, swimmer, !initiallyEnabled);
		} finally {
			server.reloadResources(originalPacks).join();
		}

		assertFluidCurrent(helper, entity, reloadedCurrent, initiallyEnabled);
		assertNativeFluidBehavior(helper, swimmer, initiallyEnabled);
		helper.succeed();
	}

	private static void assertNativeFluidBehavior(GameTestHelper helper, Mannequin swimmer, boolean present) {
		swimmer.setAirSupply(100);
		swimmer.baseTick();
		helper.assertTrue(swimmer.getFluidInteraction().isEyeInFluid(ContentRegistryTest.RELOAD_FLUID.getFluidType()),
				"The swimmer must remain submerged after reload");
		helper.assertValueEqual(swimmer.getAirSupply(), present ? 99 : 100, "Air consumed by native drowning");

		swimmer.setDeltaMovement(Vec3.ZERO);
		swimmer.travel(Vec3.ZERO);
		helper.assertTrue(present ? swimmer.getDeltaMovement().y > 0 : swimmer.getDeltaMovement().equals(Vec3.ZERO),
				"Unexpected native fluid travel with the behavior present=" + present + ": " + swimmer.getDeltaMovement());
	}

	private static Entity spawnInFlowingFluid(GameTestHelper helper, LiquidBlock block) {
		BlockPos pos = new BlockPos(3, 1, 3);
		helper.setBlock(pos.east(), block);
		helper.setBlock(pos, block.defaultBlockState().setValue(LiquidBlock.LEVEL, 1));

		Entity entity = helper.spawn(EntityTypes.ARMOR_STAND, pos);
		helper.assertTrue(entity.getFluidInteraction().update(entity, false), "The entity must touch the flowing fluid");
		return entity;
	}

	private static void assertFluidCurrent(GameTestHelper helper, Entity entity, TagKey<Fluid> tag, boolean present) {
		var interaction = entity.getFluidInteraction();
		helper.assertValueEqual(interaction.isInFluid(tag), present, "fluid tag contact");
		entity.setDeltaMovement(Vec3.ZERO);
		double scale = 0.1;
		interaction.applyCurrentTo(tag, entity, scale);
		Direction downstream = helper.getAbsoluteDirection(Direction.WEST);
		Vec3 expected = present ? new Vec3(downstream.getStepX() * scale, 0, downstream.getStepZ() * scale) : Vec3.ZERO;
		helper.assertTrue(entity.getDeltaMovement().distanceToSqr(expected) < 1e-12,
				"Unexpected current for " + tag.location() + ": " + entity.getDeltaMovement());
	}

	private void setupFluidTestBoxAndEntities(GameTestHelper helper, Block block, boolean jump) {
		BlockState state = block.defaultBlockState();
		BlockState wall = Blocks.GLASS.defaultBlockState();

		int fluidHeight = jump ? 4 : 8;

		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(x, 0, z, wall);
				BlockState inner = x == 0 || x == 8 || z == 0 || z == 8 ? wall : state;

				for (int y = 1; y < fluidHeight; y++) {
					helper.setBlock(x, y, z, inner);
				}
			}
		}

		helper.spawn(EntityTypes.ACACIA_BOAT, 2, 5, 2);
		Mannequin mannequin = helper.spawn(EntityTypes.MANNEQUIN, 4, 5, 4);
		Villager villager = helper.spawn(EntityTypes.VILLAGER, 5, 5, 4);
		helper.spawn(EntityTypes.ARMOR_STAND, 7, 1, 7);

		if (jump) {
			helper.onEachTick(() -> {
				mannequin.setJumping(true);
				villager.setJumping(true);
			});
		} else {
			villager.removeFreeWill();
		}
	}

	@GameTest(maxTicks = 110)
	public void entityFloatInWater(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, Blocks.WATER, true);

		var box = new AABB(0, 4, 0, 8, 6, 8);

		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.ACACIA_BOAT, box);
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, box);
			helper.assertEntityPresent(EntityTypes.VILLAGER, box);
			helper.assertEntityNotPresent(EntityTypes.ARMOR_STAND, box);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityFloatInWaterLike(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, ContentRegistryTest.WATER_LIKE_FLUID_BLOCK, true);

		var box = new AABB(0, 4, 0, 8, 6, 8);

		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.ACACIA_BOAT, box);
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, box);
			helper.assertEntityPresent(EntityTypes.VILLAGER, box);
			helper.assertEntityNotPresent(EntityTypes.ARMOR_STAND, box);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityFloatInCustom(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, ContentRegistryTest.TEST_FLUID_BLOCK, true);
		var box = new AABB(0, 4, 0, 8, 6, 8);

		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.ACACIA_BOAT, box);
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, box);
			helper.assertEntityPresent(EntityTypes.VILLAGER, box);
			helper.assertEntityPresent(EntityTypes.ARMOR_STAND, box);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInWater(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, Blocks.WATER, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityNotPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityNotPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInWaterLike(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, ContentRegistryTest.WATER_LIKE_FLUID_BLOCK, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityNotPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityNotPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800)
	public void entityDrownsInCustom(GameTestHelper helper) {
		setupFluidTestBoxAndEntities(helper, ContentRegistryTest.TEST_FLUID_BLOCK, false);

		helper.runAtTickTime(700, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN);
			helper.assertEntityPresent(EntityTypes.VILLAGER);
			helper.succeed();
		});
	}

	private void setupPushAndMove(GameTestHelper helper, Block block) {
		BlockState state = block.defaultBlockState();
		BlockState wall = Blocks.GLASS.defaultBlockState();

		helper.setBlock(0, 1, 4, wall);
		helper.setBlock(0, 2, 4, wall);

		for (int x = 1; x < 8; x++) {
			helper.setBlock(x, 1, 4, state.setValue(LiquidBlock.LEVEL, 8 - x));
			helper.setBlock(x, 0, 4, wall);
			helper.setBlock(x, 1, 5, wall);
			helper.setBlock(x, 1, 3, wall);
			helper.setBlock(x, 2, 5, wall);
			helper.setBlock(x, 2, 3, wall);
		}

		helper.setBlock(1, 1, 4, state.setValue(LiquidBlock.LEVEL, 0));

		helper.setBlock(8, 1, 4, wall);
		helper.setBlock(8, 2, 4, wall);

		helper.spawn(EntityTypes.MANNEQUIN, 4, 1, 4);
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInWater(GameTestHelper helper) {
		setupPushAndMove(helper, Blocks.WATER);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, 7, 1, 4);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInWaterLike(GameTestHelper helper) {
		setupPushAndMove(helper, ContentRegistryTest.WATER_LIKE_FLUID_BLOCK);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, 7, 1, 4);
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 110)
	public void entityPushingAndMovementInCustom(GameTestHelper helper) {
		setupPushAndMove(helper, ContentRegistryTest.TEST_FLUID_BLOCK);
		helper.runAtTickTime(100, () -> {
			helper.assertEntityPresent(EntityTypes.MANNEQUIN, new BlockPos(1, 1, 4), 1f);
			helper.succeed();
		});
	}
}
