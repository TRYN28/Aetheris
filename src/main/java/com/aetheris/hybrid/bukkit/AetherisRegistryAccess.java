package com.aetheris.hybrid.bukkit;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.tag.Tag;
import io.papermc.paper.registry.tag.TagKey;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

public class AetherisRegistryAccess implements RegistryAccess {

    private final Map<String, Registry<?>> registries = new ConcurrentHashMap<>();
    private final Map<String, Object> keyedCache = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    @Override
    public <T extends Keyed> Registry<T> getRegistry(Class<T> type) {
        String key = type != null ? type.getName() : "unknown";
        return (Registry<T>) registries.computeIfAbsent(key, k -> createRegistryProxy(type));
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends Keyed> Registry<T> getRegistry(RegistryKey<T> registryKey) {
        String key = registryKey != null ? registryKey.key().asString() : "unknown";
        Class<?> inferredType = inferTypeFromKey(registryKey != null ? registryKey.key().value() : "");
        return (Registry<T>) registries.computeIfAbsent(key, k -> createRegistryProxy((Class<T>) inferredType));
    }

    private static Class<?> inferTypeFromKey(String val) {
        return switch (val) {
            case "sound_event" -> org.bukkit.Sound.class;
            case "block" -> org.bukkit.block.BlockType.class;
            case "item" -> org.bukkit.inventory.ItemType.class;
            case "biome" -> org.bukkit.block.Biome.class;
            case "attribute" -> org.bukkit.attribute.Attribute.class;
            case "mob_effect" -> org.bukkit.potion.PotionEffectType.class;
            case "enchantment" -> org.bukkit.enchantments.Enchantment.class;
            case "entity_type" -> org.bukkit.entity.EntityType.class;
            case "particle_type" -> org.bukkit.Particle.class;
            case "damage_type" -> org.bukkit.damage.DamageType.class;
            case "fluid" -> org.bukkit.Fluid.class;
            case "menu" -> org.bukkit.inventory.MenuType.class;
            case "instrument" -> org.bukkit.MusicInstrument.class;
            case "jukebox_song" -> org.bukkit.JukeboxSong.class;
            case "trim_material" -> org.bukkit.inventory.meta.trim.TrimMaterial.class;
            case "trim_pattern" -> org.bukkit.inventory.meta.trim.TrimPattern.class;
            case "game_event" -> org.bukkit.GameEvent.class;
            case "structure" -> org.bukkit.generator.structure.Structure.class;
            case "structure_type" -> org.bukkit.generator.structure.StructureType.class;
            default -> null;
        };
    }

    @SuppressWarnings("unchecked")
    private <T extends Keyed> Registry<T> createRegistryProxy(Class<T> type) {
        return (Registry<T>) Proxy.newProxyInstance(
                Registry.class.getClassLoader(),
                new Class<?>[]{Registry.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get", "getOrThrow", "match" -> {
                        NamespacedKey nk = toNamespacedKey(args != null && args.length > 0 ? args[0] : null);
                        yield nk != null ? resolveKeyed(type, nk) : null;
                    }
                    case "getKey", "getKeyOrThrow" ->
                            args != null && args.length > 0 && args[0] instanceof Keyed kd ? kd.getKey() : null;
                    case "hasTag" -> false;
                    case "getTag" -> null;
                    case "getTagValues", "getTags" -> Collections.emptyList();
                    case "stream", "keyStream" -> Stream.empty();
                    case "iterator" -> Collections.emptyIterator();
                    case "size" -> 0;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "AetherisRegistry(" + (type != null ? type.getSimpleName() : "generic") + ")";
                    default -> null;
                }
        );
    }

    private NamespacedKey toNamespacedKey(Object arg) {
        if (arg instanceof NamespacedKey nk) return nk;
        if (arg instanceof Key k) return new NamespacedKey(k.namespace(), k.value());
        if (arg instanceof String s) return NamespacedKey.fromString(s);
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object resolveKeyed(Class<?> type, NamespacedKey nk) {
        if (type != null && type.isEnum()) {
            try {
                return Enum.valueOf((Class) type, nk.getKey().toUpperCase().replace('.', '_'));
            } catch (IllegalArgumentException ignored) {
            }
        }
        String cacheKey = (type != null ? type.getName() : "Keyed") + ":" + nk;
        return keyedCache.computeIfAbsent(cacheKey, k -> {
            if (type == PotionEffectType.class) {
                return new AetherisPotionEffectType(nk);
            }
            Class<?> iface = (type != null && type.isInterface()) ? type : Keyed.class;
            return Proxy.newProxyInstance(
                    iface.getClassLoader(),
                    new Class<?>[]{iface},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getKey", "key", "getKeyOrNull" -> nk;
                        case "asMaterial" -> Material.matchMaterial(nk.getKey().toUpperCase());
                        case "createItemStack" -> {
                            int amt = args != null && args.length >= 1 && args[0] instanceof Number n ? n.intValue() : 1;
                            Material m = Material.matchMaterial(nk.getKey().toUpperCase());
                            org.bukkit.inventory.ItemStack is = new HybridMetaAndData.AetherisItemStack(m != null ? m : Material.STONE, amt);
                            if (args != null && args.length >= 2 && args[1] instanceof java.util.function.Consumer c) {
                                c.accept(is.getItemMeta());
                            }
                            yield is;
                        }
                        case "getMaxStackSize" -> 64;
                        case "isAir" -> nk.getKey().equals("air") || nk.getKey().endsWith("_air");
                        case "hasCollision", "isSolid", "isOccluding" -> !nk.getKey().equals("air");
                        case "equals" -> args != null && args.length == 1 && proxy == args[0];
                        case "hashCode" -> nk.hashCode();
                        case "toString" -> nk.toString();
                        default -> defaultReturn(method.getReturnType());
                    }
            );
        });
    }

    @SuppressWarnings("removal")
    private static final class AetherisPotionEffectType extends PotionEffectType {
        private final NamespacedKey key;

        private AetherisPotionEffectType(NamespacedKey key) {
            this.key = key;
        }

        @Override
        public NamespacedKey getKey() {
            return key;
        }

        @Override
        public String translationKey() {
            return "effect." + key.getNamespace() + "." + key.getKey();
        }

        @Override
        public String getTranslationKey() {
            return translationKey();
        }

        @Override
        public PotionEffect createEffect(int duration, int amplifier) {
            return new PotionEffect(this, duration, amplifier);
        }

        @Override
        public boolean isInstant() {
            return key.getKey().contains("instant");
        }

        @Override
        public Color getColor() {
            return Color.WHITE;
        }

        @Override
        public double getDurationModifier() {
            return 1.0;
        }

        @Override
        public int getId() {
            return Math.abs(key.hashCode()) % 100 + 1;
        }

        @Override
        public String getName() {
            return key.getKey().toUpperCase();
        }

        @Override
        public Map<Attribute, AttributeModifier> getEffectAttributes() {
            return Collections.emptyMap();
        }

        @Override
        public double getAttributeModifierAmount(Attribute attribute, int amplifier) {
            return 0.0;
        }

        @Override
        public Category getEffectCategory() {
            return Category.NEUTRAL;
        }

        @Override
        public org.bukkit.potion.PotionEffectTypeCategory getCategory() {
            return org.bukkit.potion.PotionEffectTypeCategory.NEUTRAL;
        }
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0.0f;
        if (type == double.class) return 0.0;
        return null;
    }
}
