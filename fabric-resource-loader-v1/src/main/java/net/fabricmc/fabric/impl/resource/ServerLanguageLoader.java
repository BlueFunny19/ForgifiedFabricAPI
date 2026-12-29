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
package net.fabricmc.fabric.impl.resource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;

import com.google.gson.JsonParseException;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforgespi.language.IModFileInfo;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.FormattedCharSequence;

import net.fabricmc.fabric.impl.resource.pack.ModPackResourcesUtil;

public final class ServerLanguageLoader {
    // An identity marker avoids confusing a deferred projection with an ordinary empty translation.
    public static final String DEFERRED_PACK_COMPONENT_TEXT = new String();

    private static final Logger LOGGER = LoggerFactory.getLogger(ServerLanguageLoader.class);
    private static final String ASSETS = PackType.CLIENT_RESOURCES.getDirectory() + "/";
    private static final String DEFAULT_LANGUAGE_FILE = "/lang/" + Language.DEFAULT + ".json";
    private static final ScopedValue<Language> RESOLVING_LANGUAGE = ScopedValue.newInstance();

    private ServerLanguageLoader() {
    }

    public static void loadModTranslations(List<? extends IModFileInfo> modFiles, Map<String, String> strings,
                                           Map<String, Component> components) {
        List<IModFileInfo> bundled = new ArrayList<>(modFiles.size());
        for (IModFileInfo info : modFiles) {
            if (info.getMods().stream().anyMatch(mod -> mod.getModId().equals("minecraft"))) {
                continue;
            }

            if (info.showAsDataPack()) {
                loadModTranslations(info, strings, components);
            } else {
                bundled.add(info);
            }
        }

        // Match NeoForge's mod_data child order even though no world pack repository exists yet.
        List<IModFileInfo> sorted = ModPackResourcesUtil.sortNeoForgeModPacks(
                bundled, info -> ResourcePackLoader.getPackName(info.getFile()), modFiles);
        for (IModFileInfo info : sorted) {
            loadModTranslations(info, strings, components);
        }
    }

    private static void loadModTranslations(IModFileInfo info, Map<String, String> strings,
                                            Map<String, Component> components) {
        var file = info.getFile();
        file.getContents().visitContent(ASSETS, (path, resource) -> {
            int namespaceEnd = path.indexOf('/', ASSETS.length());
            if (namespaceEnd <= ASSETS.length() || path.length() - namespaceEnd != DEFAULT_LANGUAGE_FILE.length()
                    || !path.endsWith(DEFAULT_LANGUAGE_FILE)) {
                return;
            }

            try (var stream = resource.open()) {
                Language.loadFromJson(stream, (key, value) -> {
                    strings.put(key, value);
                    components.remove(key);
                }, components::put);
            } catch (IOException | JsonParseException | NullPointerException e) {
                // Minecraft's language parser dereferences the null result for an empty or JSON null file.
                LOGGER.warn("Couldn't read translations from {} in {}", path, file.getFileName(), e);
            }
        });
    }

    public static void resolvePackComponents(Map<String, String> strings, Map<String, Component> components) {
        if (components.isEmpty()) {
            return;
        }

        // Use the complete selection for nested references without publishing it during parsing.
        Language selected = new ServerLanguage(Language.getInstance()) {
            @Override
            public String getOrDefault(String key, String fallback) {
                String value = strings.get(key);
                return value != null ? value : super.getOrDefault(key, fallback);
            }

            @Override
            public boolean has(String key) {
                return strings.containsKey(key) || super.has(key);
            }

            @Override
            public @Nullable Component getComponent(String key) {
                return strings.containsKey(key) ? components.get(key) : super.getComponent(key);
            }
        };
        ScopedValue.where(RESOLVING_LANGUAGE, selected).run(() -> components.forEach((key, component) -> {
            if (strings.get(key) == DEFERRED_PACK_COMPONENT_TEXT) {
                strings.put(key, component.getString());
            }
        }));
    }

    public static Language getResolvingLanguage(Language current) {
        return RESOLVING_LANGUAGE.isBound() ? RESOLVING_LANGUAGE.get() : current;
    }

    public static void invalidateComponentDecomposition() {
        Language current = Language.getInstance();
        // NeoForge owns and updates the default tables. Keep them, but change the cache identity.
        Language.inject(new ServerLanguage(current instanceof ServerLanguage serverLanguage ? serverLanguage.delegate : current));
    }

    public record DeferredTranslationStrings(BiConsumer<String, String> acceptString, Map<String, Component> components)
            implements BiConsumer<String, String> {
        @Override
        public void accept(String key, String value) {
            acceptString.accept(key, value);
            components.remove(key);
        }
    }

    private static class ServerLanguage extends Language {
        private final Language delegate;

        ServerLanguage(Language delegate) {
            this.delegate = delegate;
        }

        @Override
        public String getOrDefault(String key, String fallback) {
            return delegate.getOrDefault(key, fallback);
        }

        @Override
        public boolean has(String key) {
            return delegate.has(key);
        }

        @Override
        public @Nullable Component getComponent(String key) {
            return delegate.getComponent(key);
        }

        @Override
        public Map<String, String> getLanguageData() {
            return delegate.getLanguageData();
        }

        @Override
        public boolean isDefaultRightToLeft() {
            return delegate.isDefaultRightToLeft();
        }

        @Override
        public FormattedCharSequence getVisualOrder(FormattedText text) {
            return delegate.getVisualOrder(text);
        }
    }

    public static final class TranslationOverlay<T> {
        private final Map<String, Change<T>> changes = new HashMap<>();

        public void restore(Map<String, T> table) {
            suspend(table);
            changes.clear();
        }

        public void suspend(Map<String, T> table) {
            changes.entrySet().removeIf(entry -> {
                String key = entry.getKey();
                Change<T> change = entry.getValue();
                // A mod may have replaced this entry since the last language load.
                if (table.get(key) != change.applied()) {
                    return true;
                }
                set(table, key, change.previous());
                return false;
            });
        }

        public void finishReplacement(Map<String, T> table, boolean loaded) {
            if (loaded) {
                changes.clear();
            } else {
                changes.forEach((key, change) -> {
                    if (table.get(key) == change.previous()) {
                        set(table, key, change.applied());
                    }
                });
            }
        }

        public void put(Map<String, T> table, String key, @Nullable T value) {
            if (recordChange(table, key, value)) {
                set(table, key, value);
            }
        }

        public boolean recordChange(Map<String, T> table, String key, @Nullable T value) {
            T previous = table.get(key);
            if (Objects.equals(previous, value)) {
                return false;
            }

            changes.put(key, new Change<>(previous, value));
            return true;
        }

        private static <T> void set(Map<String, T> table, String key, @Nullable T value) {
            if (value == null) {
                table.remove(key);
            } else {
                table.put(key, value);
            }
        }

        private record Change<T>(@Nullable T previous, @Nullable T applied) {
        }
    }
}
