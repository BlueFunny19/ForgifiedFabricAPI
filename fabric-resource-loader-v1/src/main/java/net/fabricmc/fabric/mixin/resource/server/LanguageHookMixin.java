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
package net.fabricmc.fabric.mixin.resource.server;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import com.google.gson.JsonParseException;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.server.LanguageHook;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

import net.fabricmc.fabric.impl.resource.ServerLanguageLoader;

@Mixin(value = LanguageHook.class, remap = false)
class LanguageHookMixin {
    @Shadow
    @Final
    private static Logger LOGGER;
    @Shadow
    private static Map<String, String> defaultLanguageTable;
    @Shadow
    private static Map<String, Component> defaultLanguageComponentTable;
    @Shadow
    private static Map<String, String> modTable;
    @Shadow
    private static Map<String, Component> modComponentTable;

    @Unique
    private static final ServerLanguageLoader.TranslationOverlay<String> FABRIC_STRING_OVERLAY =
            new ServerLanguageLoader.TranslationOverlay<>();
    @Unique
    private static final ServerLanguageLoader.TranslationOverlay<Component> FABRIC_COMPONENT_OVERLAY =
            new ServerLanguageLoader.TranslationOverlay<>();

    @Inject(method = "loadBuiltinLanguages", at = @At("HEAD"))
    private static void restoreBeforeBootstrap(CallbackInfo ci) {
        FABRIC_STRING_OVERLAY.restore(defaultLanguageTable);
        FABRIC_COMPONENT_OVERLAY.restore(defaultLanguageComponentTable);
    }

    @WrapOperation(method = "loadBuiltinLanguages", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/fml/i18n/I18nManager;loadTranslations(Ljava/lang/String;)Ljava/util/Map;"))
    private static Map<String, String> captureFmlTranslations(String language, Operation<Map<String, String>> original,
                                                              @Share("fmlKeys") LocalRef<Set<String>> fmlKeys) {
        Map<String, String> translations = original.call(language);
        Set<String> keys = translations.keySet();
        // FML's built-in strings replace matching components in the bootstrap baseline too.
        fabric$removeFmlComponents(modComponentTable, keys);
        fabric$removeFmlComponents(defaultLanguageComponentTable, keys);
        fmlKeys.set(keys);
        return translations;
    }

    @Inject(method = "loadBuiltinLanguages", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/fml/i18n/I18nManager;injectTranslations(Ljava/util/Map;)V"))
    private static void loadModTranslationsBeforeConstruction(CallbackInfo ci, @Share("fmlKeys") LocalRef<Set<String>> fmlKeys) {
        Map<String, String> strings = new HashMap<>();
        Map<String, Component> components = new HashMap<>();
        ServerLanguageLoader.loadModTranslations(FMLLoader.getCurrent().getLoadingModList().getModFiles(), strings, components);

        // NeoForge has installed the built-ins. Neither form of a bootstrap mod translation may shadow FML.
        Set<String> shadowed = fmlKeys.get();
        strings.keySet().removeAll(shadowed);
        fabric$removeFmlComponents(components, shadowed);

        fabric$clearReplacedComponents(strings.keySet(), components);
        components.forEach((key, value) -> FABRIC_COMPONENT_OVERLAY.put(defaultLanguageComponentTable, key, value));
        strings.forEach((key, value) -> FABRIC_STRING_OVERLAY.put(defaultLanguageTable, key, value));
        modTable.putAll(strings);
    }

    @WrapOperation(method = "loadModLanguages", at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/server/LanguageHook;loadLanguage(Ljava/lang/String;Lnet/minecraft/server/MinecraftServer;)V"))
    private static void parsePackLanguages(String language, MinecraftServer server, Operation<Void> original) {
        // Remove the previous selection before resolving references, including keys that are now filtered out.
        FABRIC_STRING_OVERLAY.suspend(defaultLanguageTable);
        FABRIC_COMPONENT_OVERLAY.suspend(defaultLanguageComponentTable);
        boolean loaded = false;
        try {
            original.call(language, server);
            ServerLanguageLoader.resolvePackComponents(modTable, modComponentTable);
            loaded = true;
        } finally {
            FABRIC_STRING_OVERLAY.finishReplacement(defaultLanguageTable, loaded);
            FABRIC_COMPONENT_OVERLAY.finishReplacement(defaultLanguageComponentTable, loaded);
        }
    }

    @Inject(method = "loadModLanguages", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;putAll(Ljava/util/Map;)V", ordinal = 0))
    private static void recordPackOverlay(CallbackInfo ci) {
        fabric$clearReplacedComponents(modTable.keySet(), modComponentTable);

        // Remember the delta before NeoForge merges the newly selected packs into the default language.
        modTable.forEach((key, value) -> FABRIC_STRING_OVERLAY.recordChange(defaultLanguageTable, key, value));
        modComponentTable.forEach((key, value) -> FABRIC_COMPONENT_OVERLAY.recordChange(defaultLanguageComponentTable, key, value));
    }

    @Inject(method = {"loadBuiltinLanguages", "loadModLanguages"}, at = @At("RETURN"))
    private static void invalidateComponentDecomposition(CallbackInfo ci) {
        ServerLanguageLoader.invalidateComponentDecomposition();
    }

    @Unique
    private static void fabric$removeFmlComponents(Map<String, Component> components, Set<String> fmlKeys) {
        if (!components.isEmpty()) {
            components.keySet().removeAll(fmlKeys);
        }
    }

    @Unique
    private static void fabric$clearReplacedComponents(Set<String> strings, Map<String, Component> components) {
        if (!defaultLanguageComponentTable.isEmpty()) {
            for (String key : strings) {
                if (!components.containsKey(key)) {
                    FABRIC_COMPONENT_OVERLAY.put(defaultLanguageComponentTable, key, null);
                }
            }
        }
    }

    @WrapOperation(method = "loadLanguage", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;putAll(Ljava/util/Map;)V"))
    private static void mergeFmlTranslations(Map<String, String> strings, Map<String, String> translations,
                                             Operation<Void> original) {
        original.call(strings, translations);
        // Match the native per-namespace string merge, without affecting the order of pack reads.
        if (!modComponentTable.isEmpty()) {
            modComponentTable.keySet().removeAll(translations.keySet());
        }
    }

    @WrapOperation(method = "loadLanguage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/locale/Language;loadFromJson("
                    + "Ljava/io/InputStream;Ljava/util/function/BiConsumer;Ljava/util/function/BiConsumer;)V"))
    private static void loadTranslationsInPack(InputStream stream, BiConsumer<String, String> strings,
                                               BiConsumer<String, Component> components, Operation<Void> original,
                                               @Local Identifier langFile) {
        try {
            original.call(stream, new ServerLanguageLoader.DeferredTranslationStrings(strings, modComponentTable), components);
        } catch (JsonParseException | NullPointerException e) {
            // A malformed file must not skip the rest of this namespace's resource stack.
            LOGGER.warn("Couldn't read translations from a pack for {}", langFile, e);
        }
    }
}
