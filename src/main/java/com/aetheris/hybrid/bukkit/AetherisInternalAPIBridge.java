package com.aetheris.hybrid.bukkit;

import com.destroystokyo.paper.SkinParts;
import io.papermc.paper.InternalAPIBridge;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import io.papermc.paper.entity.poi.PoiType;
import io.papermc.paper.persistence.PersistentDataKey;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.world.damagesource.CombatEntry;
import io.papermc.paper.world.damagesource.FallLocationType;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import org.bukkit.GameRule;
import org.bukkit.NamespacedKey;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attributable;
import org.bukkit.block.Biome;
import org.bukkit.command.CommandSender;
import org.bukkit.damage.DamageEffect;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Pose;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;

public class AetherisInternalAPIBridge implements InternalAPIBridge {

    @Override
    public Biome constructLegacyCustomBiome() {
        return Biome.PLAINS;
    }

    @Override
    public CombatEntry createCombatEntry(LivingEntity entity, DamageSource damageSource, float fallDistance) {
        return null;
    }

    @Override
    public CombatEntry createCombatEntry(DamageSource damageSource, float damage, FallLocationType fallLocationType, float fallDistance) {
        return null;
    }

    @Override
    public Predicate<CommandSourceStack> restricted(Predicate<CommandSourceStack> predicate, boolean restricted) {
        return predicate;
    }

    @Override
    public ResolvableProfile defaultMannequinProfile() {
        return null;
    }

    @Override
    public SkinParts.Mutable allSkinParts() {
        return null;
    }

    @Override
    public Component defaultMannequinDescription() {
        return Component.empty();
    }

    @Override
    public <MODERN, LEGACY> GameRule<LEGACY> legacyGameRuleBridge(
            GameRule<MODERN> rule,
            Function<LEGACY, MODERN> toModern,
            Function<MODERN, LEGACY> fromModern,
            Class<LEGACY> legacyClass) {
        return null;
    }

    @Override
    public Set<Pose> validMannequinPoses() {
        return Collections.emptySet();
    }

    @Override
    public PoiType.Occupancy createOccupancy(String key) {
        return null;
    }

    @Override
    public DamageSource.Builder createDamageSourceBuilder(DamageType damageType) {
        return (DamageSource.Builder) Proxy.newProxyInstance(
                DamageSource.Builder.class.getClassLoader(),
                new Class<?>[]{DamageSource.Builder.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "withCausingEntity", "withDirectEntity", "withDamageLocation" -> proxy;
                    case "build" -> HybridWrappers.defaultDamageSource(damageType);
                    default -> proxy;
                }
        );
    }

    @Override
    public DamageEffect getDamageEffect(String key) {
        return null;
    }

    @Override
    public String getTranslationKey(EntityType type) {
        return "entity.minecraft." + type.name().toLowerCase();
    }

    @Override
    public SpawnCategory getSpawnCategory(EntityType type) {
        return SpawnCategory.MISC;
    }

    @Override
    public ItemStack deserializeItem(byte[] bytes) {
        return null;
    }

    @Override
    public boolean hasDefaultEntityAttributes(NamespacedKey entityKey) {
        return false;
    }

    @Override
    public Attributable getDefaultEntityAttributes(NamespacedKey entityKey) {
        return null;
    }

    @Override
    public String getStatisticCriteriaKey(Statistic statistic) {
        return statistic.name().toLowerCase();
    }

    @SuppressWarnings("unchecked")
    @Override
    public LifecycleEventManager<Plugin> createPluginLifecycleEventManager(JavaPlugin plugin, BooleanSupplier allowsRegistration) {
        return (LifecycleEventManager<Plugin>) Proxy.newProxyInstance(
                LifecycleEventManager.class.getClassLoader(),
                new Class<?>[]{LifecycleEventManager.class},
                (proxy, method, args) -> null
        );
    }

    @Override
    public ItemStack createEmptyStack() {
        return null;
    }

    @Override
    public Component resolveWithContext(Component input, CommandSender context, Entity scoreboardSubject, boolean bypassPermissions) {
        return input;
    }

    @Override
    public ComponentFlattener componentFlattener() {
        return ComponentFlattener.basic();
    }

    @Override
    public <C> PersistentDataKey<C> createPersistentDataKey(Key key, PersistentDataType<?, C> type) {
        return null;
    }

    @Override
    public EnchantmentOffer[] rollEnchantmentOffers(ItemStack item, int enchantmentLevel, int seed, int bookshelfCount) {
        return new EnchantmentOffer[0];
    }
}
