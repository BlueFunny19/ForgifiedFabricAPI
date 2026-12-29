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

package net.fabricmc.fabric.mixin.resource;

import java.util.ArrayList;

import net.neoforged.fml.ModList;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.server.packs.repository.Pack;

import net.fabricmc.fabric.impl.resource.pack.ModPackResourcesUtil;

@Mixin(value = ResourcePackLoader.class, remap = false)
class ResourcePackLoaderMixin {
    @ModifyArg(method = "packFinder", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/resource/ResourcePackLoader;makePack(" +
                    "Lnet/minecraft/server/packs/PackType;Ljava/util/ArrayList;)Lnet/minecraft/server/packs/repository/Pack;"))
    private static ArrayList<Pack> sortBundledPacks(ArrayList<Pack> packs) {
        var sorted = ModPackResourcesUtil.sortNeoForgeModPacks(packs, Pack::getId, ModList.get().getModFiles());
        if (sorted != packs) {
            packs.clear();
            packs.addAll(sorted);
        }
        return packs;
    }
}
