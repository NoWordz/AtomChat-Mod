package com.atom.chat.mixin;
import com.atom.chat.font.NativeFontProvenance;
import com.atom.chat.font.NativeFontProvenance.Definition;
import com.atom.chat.render.NativeFontRenderer;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.JsonOps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition;
import net.minecraft.client.gui.font.providers.GlyphProviderDefinition.Conditional;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;

@Mixin(net.minecraft.client.gui.font.FontManager.class)
public abstract class NativeFontManagerMixin {
    @Shadow @Final private Map<Identifier, net.minecraft.client.gui.font.FontSet> fontSets;
    @Shadow private static Set<net.minecraft.client.gui.font.FontOption> getFontOptions(net.minecraft.client.Options options) {
        throw new AssertionError();
    }

    @Inject(method="loadResourceStack", at=@At("RETURN"))
    private static void atomchat$definitions(List<Resource> resources, Identifier font,
            CallbackInfoReturnable<List<Pair<?, ?>>> result) {
        for (Pair<?, ?> pair : result.getReturnValue()) {
            var definition = (GlyphProviderDefinition.Conditional) pair.getSecond();
            JsonObject json = GlyphProviderDefinition.Conditional.CODEC.encodeStart(JsonOps.INSTANCE, definition).result().orElseThrow().getAsJsonObject();
            NativeFontProvenance.definition(pair.getFirst(), font.toString(), json);
        }
    }
    @Inject(method="safeLoad", at=@At("RETURN"), cancellable=true)
    private void atomchat$loaded(@Coerce Object key, GlyphProviderDefinition.Loader loader,
            ResourceManager resources, Executor executor,
            CallbackInfoReturnable<CompletableFuture<Optional<com.mojang.blaze3d.font.GlyphProvider>>> result) {
        var definitionToken = NativeFontProvenance.take(key);
        var builtin = net.minecraft.client.Minecraft.getInstance().getVanillaPackResources().asResourceManager();
        result.setReturnValue(result.getReturnValue().thenApply(optional -> {
            optional.ifPresent(provider -> NativeFontProvenance.loaded(definitionToken, provider, resources,
                    id -> resources.getResource(Identifier.parse(id)).orElseThrow().open(),
                    id -> builtin.getResource(Identifier.parse(id)).map(resource -> {
                        try { return resource.open(); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
                    }).orElse(null),
                    json -> {
                        var definition = GlyphProviderDefinition.Conditional.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
                        return GlyphProviderDefinition.Conditional.CODEC.encodeStart(JsonOps.INSTANCE, definition).result().orElseThrow().getAsJsonObject();
                    }));
            return optional;
        }));
    }
    @Inject(method="prepare",at=@At("HEAD"))
    private void atomchat$beginReload(CallbackInfoReturnable<?> info){NativeFontProvenance.beginReload();}
    @Inject(method="apply",at=@At("HEAD"))
    private void atomchat$publish(@Coerce Object preparation, net.minecraft.util.profiling.ProfilerFiller profiler, CallbackInfo info) {
        NativeFontProvenance.publish(((NativeFontPreparationAccess)preparation).atomchat$providers());
    }
    @Inject(method={"apply", "updateOptions"}, at=@At("RETURN"))
    private void atomchat$invalidate(CallbackInfo info) {
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        var options = minecraft.options;
        var filters = getFontOptions(options);
        var active = new HashMap<String, Boolean>();
        for (var option : filters) active.put(option.getSerializedName(), true);
        var builtin = minecraft.getVanillaPackResources().asResourceManager();
        fontSets.forEach((id, storage) -> {
            var access = (NativeFontStorageAccess) (Object) storage;
            var providers = access.atomchat$allProviders().stream().filter(entry -> entry.filter().apply(filters))
                    .map(entry -> entry.provider()).toList();
            NativeFontProvenance.fontStorage(storage, id.toString(), providers, active,
                    path -> {
                        var resource = builtin.getResource(Identifier.parse(path));
                        return resource.isEmpty() ? null : resource.get().open();
                    },
                    json -> {
                        var definition = GlyphProviderDefinition.Conditional.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
                        return GlyphProviderDefinition.Conditional.CODEC.encodeStart(JsonOps.INSTANCE, definition).getOrThrow().getAsJsonObject();
                    });
        });
        NativeFontRenderer.invalidate();
    }
}
