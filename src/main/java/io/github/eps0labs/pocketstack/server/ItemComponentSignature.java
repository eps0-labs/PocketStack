package io.github.eps0labs.pocketstack.server;

import com.mojang.serialization.DataResult;
import io.github.eps0labs.pocketstack.PocketStack;
import io.github.eps0labs.pocketstack.domain.ItemKey;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

public final class ItemComponentSignature {
    private ItemComponentSignature() {
    }

    public static RegistryOps<Tag> createOps(RegistryAccess registryAccess) {
        Objects.requireNonNull(registryAccess, "registryAccess");
        return RegistryOps.create(NbtOps.INSTANCE, registryAccess);
    }

    public static ItemKey toItemKey(ItemStack stack, RegistryOps<Tag> registryOps) {
        Objects.requireNonNull(stack, "stack");
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("Cannot create ItemKey from empty ItemStack");
        }
        return new ItemKey(itemIdOf(stack.getItem()), computeSignature(stack.getComponentsPatch(), registryOps));
    }

    public static ItemKey toItemKey(ItemVariant variant, RegistryOps<Tag> registryOps) {
        Objects.requireNonNull(variant, "variant");
        if (variant.isBlank()) {
            throw new IllegalArgumentException("Cannot create ItemKey from blank ItemVariant");
        }
        return new ItemKey(itemIdOf(variant.getItem()), computeSignature(variant.getComponentsPatch(), registryOps));
    }

    public static String itemIdOf(Item item) {
        Objects.requireNonNull(item, "item");
        Identifier key = BuiltInRegistries.ITEM.getKey(item);
        return key.toString();
    }

    public static String computeSignature(DataComponentPatch patch, RegistryOps<Tag> registryOps) {
        if (patch == null || patch.isEmpty()) {
            return "";
        }

        DataResult<Tag> encoded = DataComponentPatch.CODEC.encodeStart(registryOps, patch);
        return encoded.result()
            .map(ItemComponentSignature::canonicalizeTag)
            .orElseGet(() -> {
                encoded.error().ifPresent(err ->
                    PocketStack.LOGGER.warn(
                        "Failed to encode DataComponentPatch for signature; using canonical fallback: {}",
                        err.message()
                    )
                );
                return canonicalizeSplitFallback(patch);
            });
    }

    static String canonicalizeTag(Tag tag) {
        if (tag == null) {
            return "null";
        }
        if (tag instanceof CompoundTag compound) {
            TreeSet<String> sortedKeys = new TreeSet<>(compound.keySet());
            StringBuilder sb = new StringBuilder();
            sb.append('{');
            boolean first = true;
            for (String key : sortedKeys) {
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append(key.length()).append(':').append(key).append('=');
                sb.append(canonicalizeTag(compound.get(key)));
            }
            sb.append('}');
            return sb.toString();
        }
        if (tag instanceof ListTag list) {
            StringBuilder sb = new StringBuilder();
            sb.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(canonicalizeTag(list.get(i)));
            }
            sb.append(']');
            return sb.toString();
        }
        return tag.toString();
    }

    private static String canonicalizeSplitFallback(DataComponentPatch patch) {
        DataComponentPatch.SplitResult split = patch.split();
        List<TypedDataComponent<?>> added = new ArrayList<>();
        for (TypedDataComponent<?> component : split.added()) {
            added.add(component);
        }
        added.sort(Comparator.comparing(c -> componentTypeId(c.type())));

        List<String> removed = new ArrayList<>(split.removed().size());
        for (DataComponentType<?> type : split.removed()) {
            removed.add(componentTypeId(type));
        }
        removed.sort(String::compareTo);

        StringBuilder sb = new StringBuilder("fallback{added=[");
        for (int i = 0; i < added.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            TypedDataComponent<?> entry = added.get(i);
            sb.append(componentTypeId(entry.type())).append('=').append(entry.value());
        }
        sb.append("],removed=[");
        for (int i = 0; i < removed.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(removed.get(i));
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String componentTypeId(DataComponentType<?> type) {
        Identifier key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
        return key != null ? key.toString() : type.toString();
    }
}
