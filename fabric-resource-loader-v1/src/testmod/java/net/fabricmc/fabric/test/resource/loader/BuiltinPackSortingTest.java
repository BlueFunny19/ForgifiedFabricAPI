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
package net.fabricmc.fabric.test.resource.loader;

import java.io.IOException;
import java.util.HashMap;
import java.util.Objects;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class BuiltinPackSortingTest {
	private static ResourceKey<Recipe<?>> recipe(String path) {
		return ResourceKey.create(Registries.RECIPE, Constants.id(path));
	}

	@GameTest
	public void builtinPackSorting(GameTestHelper helper) {
		RecipeManager manager = helper.getLevel().recipeAccess();

		if (manager.byKey(recipe("disabled_by_b")).isPresent()) {
			throw helper.assertionException(Component.literal("disabled_by_b recipe should not have been loaded."));
		}

		if (manager.byKey(recipe("disabled_by_c")).isPresent()) {
			throw helper.assertionException(Component.literal("disabled_by_c recipe should not have been loaded."));
		}

		if (manager.byKey(recipe("enabled_by_c")).isEmpty()) {
			throw helper.assertionException(Component.literal("enabled_by_c recipe should have been loaded."));
		}

		long loadedRecipes = manager.getRecipes().stream().filter(r -> r.id().identifier().getNamespace().equals(Constants.NAMESPACE)).count();
		helper.assertTrue(loadedRecipes == 1, Component.literal("Unexpected loaded recipe count: " + loadedRecipes));
		helper.succeed();
	}

    @GameTest
    public void builtinLanguageSorting(GameTestHelper helper) throws IOException {
        // Check the live pack order independently of translations retained from bootstrap.
        Identifier language = Identifier.fromNamespaceAndPath("fabric-resource-order-test", "lang/en_us.json");
        var selected = helper.getLevel().getServer().getServerResources().resourceManager().listPacks()
                .map(pack -> pack.getResource(PackType.CLIENT_RESOURCES, language))
                .filter(Objects::nonNull)
                .reduce((lower, higher) -> higher)
                .orElseThrow(() -> helper.assertionException(Component.literal("No test language pack was loaded")));

        try (var stream = selected.get()) {
            var fromPack = new HashMap<String, String>();
            Language.loadFromJson(stream, fromPack::put);
            String winner = fromPack.get(LanguageTestMod.ORDERED_KEY);
            helper.assertTrue(LanguageTestMod.EXPECTED_ORDERED_TRANSLATION.equals(winner),
                    Component.literal("Unexpected winning language file: " + winner));
        }

        helper.succeed();
    }
}
