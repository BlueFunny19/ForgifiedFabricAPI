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

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import net.fabricmc.api.DedicatedServerModInitializer;

public class LanguageTestMod implements DedicatedServerModInitializer {
    static final String ORDERED_KEY = "text.fabric-resource-loader-v1-testmod.server.lang.ordered";
    static final String EXPECTED_ORDERED_TRANSLATION = "Translation from pack C";
    static final String FILTERED_KEY = "text.fabric-resource-loader-v1-testmod.server.lang.filtered";
    static final String FILTERED_COMPONENT = "text.fabric-resource-loader-v1-testmod.server.lang.filtered_component";

	@Override
    public void onInitializeServer() {
        testTranslationLoaded();
        NeoForge.EVENT_BUS.addListener(ServerStartingEvent.class,
                event -> testTranslationLoaded(ORDERED_KEY, EXPECTED_ORDERED_TRANSLATION));
    }

	private static void testTranslationLoaded() {
		testTranslationLoaded("item.minecraft.potato", "Potato"); // Test that vanilla translation loads
		testTranslationLoaded("text.fabric-resource-loader-v1-testmod.server.lang.override", "Vanilla override test");
		testTranslationLoaded("pack.source.fabricmod", "Fabric mod");
		testTranslationLoaded("text.fabric-resource-loader-v1-testmod.server.lang.test0", "Test from fabric-resource-loader-v1-testmod");
		testTranslationLoaded("text.fabric-resource-loader-v1-testmod.server.lang.test1", "Test from fabric-resource-loader-v1-testmod-test1");
        testTranslationLoaded(ORDERED_KEY, EXPECTED_ORDERED_TRANSLATION);
        testTranslationLoaded(FILTERED_KEY, "From bootstrap");
        testTranslationLoaded(FILTERED_COMPONENT, "Bootstrap component");
        testRenderedAndPlainTranslationLoaded("fml.button.open.log", "Open Log File");
        testRenderedAndPlainTranslationLoaded(
                "text.fabric-resource-loader-v1-testmod.server.lang.bootstrap_fml_reference", "Open Log File");
	}

    private static void testRenderedAndPlainTranslationLoaded(String key, String expected) {
        testTranslationLoaded(key, expected);
        String plain = Language.getInstance().getOrDefault(key);
        if (!expected.equals(plain)) {
            throw new AssertionError("Expected plain translation for " + key + ": " + expected + ", got: " + plain);
        }
    }

	private static void testTranslationLoaded(String key, String expected) {
		String actual = Component.translatable(key).getString();

		if (!expected.equals(actual)) {
			throw new AssertionError("Expected " + key + " to translate to " + expected + ", but translated to " + actual);
		}
	}
}
