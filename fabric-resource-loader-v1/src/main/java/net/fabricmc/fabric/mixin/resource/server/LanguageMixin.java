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

import java.util.function.BiConsumer;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.impl.resource.ServerLanguageLoader;

@Mixin(Language.class)
abstract class LanguageMixin {
    @WrapOperation(method = "loadFromJson(Ljava/io/InputStream;Ljava/util/function/BiConsumer;Ljava/util/function/BiConsumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/Component;getString()Ljava/lang/String;"))
    private static String deferPackComponent(Component component, Operation<String> original,
                                             @Local(argsOnly = true, ordinal = 0) BiConsumer<String, String> strings) {
        // The component sink still receives the decoded value; only its plain-text projection is deferred.
        return strings instanceof ServerLanguageLoader.DeferredTranslationStrings
                ? ServerLanguageLoader.DEFERRED_PACK_COMPONENT_TEXT : original.call(component);
    }

    @ModifyReturnValue(method = "getInstance", at = @At("RETURN"))
    private static Language useCompleteSelectionDuringResolution(Language current) {
        return ServerLanguageLoader.getResolvingLanguage(current);
    }
}
