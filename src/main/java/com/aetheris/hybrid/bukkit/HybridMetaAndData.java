package com.aetheris.hybrid.bukkit;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.persistence.PersistentDataAdapterContext;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class HybridMetaAndData {

    private static final Map<UUID, PersistentDataContainer> PLAYER_PDC = new ConcurrentHashMap<>();
    private static final Map<String, PersistentDataContainer> WORLD_PDC = new ConcurrentHashMap<>();
    private static final Map<BanList.Type, BanList> BAN_LISTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<PermissionAttachment>> PLAYER_ATTACHMENTS = new ConcurrentHashMap<>();
    private static final Map<Inventory, String> VIRTUAL_TITLES = Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private HybridMetaAndData() {}

    public static String getInventoryTitle(Inventory inv) {
        if (inv == null) return "Menu";
        String t = VIRTUAL_TITLES.get(inv);
        return t != null ? t : "Menu";
    }

    public static PermissionAttachment addAttachment(UUID uuid, Plugin plugin, Permissible permissible) {
        PermissionAttachment att = new PermissionAttachment(plugin, permissible);
        PLAYER_ATTACHMENTS.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet()).add(att);
        return att;
    }

    public static void removeAttachment(UUID uuid, PermissionAttachment att) {
        Set<PermissionAttachment> set = PLAYER_ATTACHMENTS.get(uuid);
        if (set != null && att != null) set.remove(att);
    }

    public static boolean isPermissionSet(UUID uuid, String perm) {
        if (perm == null) return false;
        Set<PermissionAttachment> set = PLAYER_ATTACHMENTS.get(uuid);
        if (set != null) {
            for (PermissionAttachment att : set) {
                if (att.getPermissions().containsKey(perm.toLowerCase())) return true;
            }
        }
        return false;
    }

    public static boolean hasPermission(UUID uuid, String perm, boolean isOp) {
        if (perm == null) return true;
        String lower = perm.toLowerCase();
        Set<PermissionAttachment> set = PLAYER_ATTACHMENTS.get(uuid);
        if (set != null) {
            Boolean resolved = null;
            for (PermissionAttachment att : set) {
                Boolean val = att.getPermissions().get(lower);
                if (val != null) resolved = val;
            }
            if (resolved != null) return resolved;
        }
        if (isOp) return true;
        Permission registered = org.bukkit.Bukkit.getPluginManager().getPermission(perm);
        if (registered != null) {
            return switch (registered.getDefault()) {
                case TRUE -> true;
                case FALSE -> false;
                case OP -> false;
                case NOT_OP -> true;
            };
        }
        return true;
    }

    public static Set<PermissionAttachmentInfo> getEffectivePermissions(UUID uuid, Permissible permissible) {
        Set<PermissionAttachmentInfo> out = new HashSet<>();
        Set<PermissionAttachment> set = PLAYER_ATTACHMENTS.get(uuid);
        if (set != null) {
            for (PermissionAttachment att : set) {
                att.getPermissions().forEach((k, v) -> out.add(new PermissionAttachmentInfo(permissible, k, att, v)));
            }
        }
        return out;
    }

    public static PersistentDataContainer getPlayerPdc(UUID uuid) {
        return PLAYER_PDC.computeIfAbsent(uuid, k -> createPdc());
    }

    public static PersistentDataContainer getWorldPdc(String worldName) {
        return WORLD_PDC.computeIfAbsent(worldName, k -> createPdc());
    }

    @SuppressWarnings("unchecked")
    public static PersistentDataContainer createPdc() {
        Map<NamespacedKey, Object> map = new ConcurrentHashMap<>();
        PersistentDataAdapterContext context = HybridMetaAndData::createPdc;
        return (PersistentDataContainer) Proxy.newProxyInstance(
                PersistentDataContainer.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "set" -> {
                        if (args != null && args.length == 3 && args[0] instanceof NamespacedKey key
                                && args[1] instanceof PersistentDataType type && args[2] != null) {
                            map.put(key, type.toPrimitive(args[2], context));
                        }
                        yield null;
                    }
                    case "has" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof NamespacedKey key) {
                            Object val = map.get(key);
                            if (args.length == 1) yield val != null;
                            if (args[1] instanceof PersistentDataType<?, ?> type) {
                                yield val != null && type.getPrimitiveType().isInstance(val);
                            }
                        }
                        yield false;
                    }
                    case "get" -> {
                        if (args != null && args.length == 2 && args[0] instanceof NamespacedKey key
                                && args[1] instanceof PersistentDataType type) {
                            Object val = map.get(key);
                            if (val != null && type.getPrimitiveType().isInstance(val)) {
                                yield type.fromPrimitive(val, context);
                            }
                        }
                        yield null;
                    }
                    case "getOrDefault" -> {
                        if (args != null && args.length == 3 && args[0] instanceof NamespacedKey key
                                && args[1] instanceof PersistentDataType type) {
                            Object val = map.get(key);
                            if (val != null && type.getPrimitiveType().isInstance(val)) {
                                yield type.fromPrimitive(val, context);
                            }
                            yield args[2];
                        }
                        yield null;
                    }
                    case "getKeys" -> new HashSet<>(map.keySet());
                    case "remove" -> {
                        if (args != null && args.length == 1 && args[0] instanceof NamespacedKey key) map.remove(key);
                        yield null;
                    }
                    case "isEmpty" -> map.isEmpty();
                    case "getAdapterContext" -> context;
                    case "serializeToBytes" -> new byte[0];
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static ItemFactory createItemFactory() {
        return (ItemFactory) Proxy.newProxyInstance(
                ItemFactory.class.getClassLoader(),
                new Class<?>[]{ItemFactory.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getItemMeta" -> createItemMeta(args != null && args.length >= 1 && args[0] instanceof Material m ? m : Material.STONE);
                    case "isApplicable" -> true;
                    case "equals" -> {
                        if (args != null && args.length == 2) yield Objects.equals(args[0], args[1]);
                        yield args != null && args.length == 1 && proxy == args[0];
                    }
                    case "asMetaFor" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof ItemMeta im) yield im;
                        yield createItemMeta(Material.STONE);
                    }
                    case "getDefaultLeatherColor" -> Color.fromRGB(0xA06540);
                    case "ensureServerConversions" -> args != null && args.length >= 1 ? args[0] : null;
                    case "getSpawnEgg" -> Material.PIG_SPAWN_EGG;
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    @SuppressWarnings("unchecked")
    public static ItemMeta createItemMeta(Material material) {
        AtomicReference<String> displayName = new AtomicReference<>(null);
        AtomicReference<List<String>> lore = new AtomicReference<>(null);
        AtomicReference<Integer> customModelData = new AtomicReference<>(null);
        AtomicBoolean unbreakable = new AtomicBoolean(false);
        Map<Enchantment, Integer> enchants = new ConcurrentHashMap<>();
        Set<ItemFlag> flags = ConcurrentHashMap.newKeySet();
        PersistentDataContainer pdc = createPdc();
        AtomicReference<OfflinePlayer> skullOwner = new AtomicReference<>(null);
        AtomicReference<PlayerProfile> skullProfile = new AtomicReference<>(null);
        Class<?> metaIface = (material == Material.PLAYER_HEAD) ? SkullMeta.class : ItemMeta.class;

        return (ItemMeta) Proxy.newProxyInstance(
                metaIface.getClassLoader(),
                new Class<?>[]{metaIface},
                (proxy, method, args) -> switch (method.getName()) {
                    case "hasOwner" -> skullOwner.get() != null || skullProfile.get() != null;
                    case "getOwningPlayer" -> skullOwner.get();
                    case "setOwningPlayer" -> {
                        skullOwner.set(args != null && args.length == 1 && args[0] instanceof OfflinePlayer op ? op : null);
                        yield true;
                    }
                    case "getOwner" -> skullOwner.get() != null ? skullOwner.get().getName() : null;
                    case "setOwner" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) {
                            skullOwner.set(org.bukkit.Bukkit.getOfflinePlayer(s));
                            yield true;
                        }
                        yield false;
                    }
                    case "getPlayerProfile", "getOwnerProfile" -> skullProfile.get();
                    case "setPlayerProfile", "setOwnerProfile" -> {
                        skullProfile.set(args != null && args.length == 1 && args[0] instanceof PlayerProfile pp ? pp : null);
                        yield null;
                    }
                    case "hasDisplayName" -> displayName.get() != null;
                    case "getDisplayName" -> displayName.get() != null ? displayName.get() : "";
                    case "setDisplayName" -> {
                        displayName.set(args != null && args.length == 1 && args[0] instanceof String s ? s : null);
                        yield null;
                    }
                    case "hasLore" -> lore.get() != null && !lore.get().isEmpty();
                    case "getLore" -> lore.get() != null ? new ArrayList<>(lore.get()) : null;
                    case "setLore" -> {
                        if (args != null && args.length == 1 && args[0] instanceof List<?> list) {
                            List<String> copy = new ArrayList<>();
                            for (Object o : list) copy.add(String.valueOf(o));
                            lore.set(copy);
                        } else {
                            lore.set(null);
                        }
                        yield null;
                    }
                    case "hasCustomModelData" -> customModelData.get() != null;
                    case "getCustomModelData" -> customModelData.get() != null ? customModelData.get() : 0;
                    case "setCustomModelData" -> {
                        customModelData.set(args != null && args.length == 1 && args[0] instanceof Integer i ? i : null);
                        yield null;
                    }
                    case "hasEnchants" -> !enchants.isEmpty();
                    case "hasEnchant" -> args != null && args.length == 1 && enchants.containsKey(args[0]);
                    case "getEnchantLevel" -> args != null && args.length == 1 ? enchants.getOrDefault(args[0], 0) : 0;
                    case "getEnchants" -> new HashMap<>(enchants);
                    case "addEnchant" -> {
                        if (args != null && args.length >= 2 && args[0] instanceof Enchantment e && args[1] instanceof Number n) {
                            enchants.put(e, n.intValue());
                            yield true;
                        }
                        yield false;
                    }
                    case "removeEnchant" -> args != null && args.length == 1 && enchants.remove(args[0]) != null;
                    case "removeEnchantments" -> { enchants.clear(); yield null; }
                    case "hasConflictingEnchant" -> false;
                    case "addItemFlags" -> {
                        if (args != null && args.length == 1 && args[0] instanceof ItemFlag[] arr) {
                            flags.addAll(Arrays.asList(arr));
                        }
                        yield null;
                    }
                    case "removeItemFlags" -> {
                        if (args != null && args.length == 1 && args[0] instanceof ItemFlag[] arr) {
                            Arrays.asList(arr).forEach(flags::remove);
                        }
                        yield null;
                    }
                    case "getItemFlags" -> new HashSet<>(flags);
                    case "hasItemFlag" -> args != null && args.length == 1 && flags.contains(args[0]);
                    case "isUnbreakable" -> unbreakable.get();
                    case "setUnbreakable" -> {
                        unbreakable.set(args != null && args.length == 1 && Boolean.TRUE.equals(args[0]));
                        yield null;
                    }
                    case "getPersistentDataContainer" -> pdc;
                    case "serialize" -> new HashMap<String, Object>();
                    case "clone" -> proxy;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static Inventory createVirtualInventory(InventoryHolder holder, int rawSize, InventoryType type) {
        return createVirtualInventory(holder, rawSize, type, "Menu");
    }

    public static Inventory createVirtualInventory(InventoryHolder holder, int rawSize, InventoryType type, String title) {
        int size = Math.max(9, rawSize);
        ItemStack[] contents = new ItemStack[size];
        List<org.bukkit.entity.HumanEntity> viewers = Collections.synchronizedList(new ArrayList<>());
        Inventory inv = (Inventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getSize" -> size;
                    case "getType" -> type != null ? type : InventoryType.CHEST;
                    case "getHolder" -> holder;
                    case "getViewers" -> viewers;
                    case "getItem" -> {
                        int slot = args != null && args.length == 1 && args[0] instanceof Number n ? n.intValue() : 0;
                        yield (slot >= 0 && slot < size) ? contents[slot] : null;
                    }
                    case "setItem" -> {
                        if (args != null && args.length == 2 && args[0] instanceof Number n) {
                            int slot = n.intValue();
                            if (slot >= 0 && slot < size) {
                                contents[slot] = args[1] instanceof ItemStack is ? is : null;
                            }
                        }
                        yield null;
                    }
                    case "addItem" -> {
                        Map<Integer, ItemStack> leftover = new HashMap<>();
                        if (args != null && args.length == 1 && args[0] instanceof ItemStack[] items) {
                            for (int idx = 0; idx < items.length; idx++) {
                                ItemStack item = items[idx];
                                if (item == null) continue;
                                boolean placed = false;
                                for (int s = 0; s < size; s++) {
                                    if (contents[s] == null || contents[s].getType() == Material.AIR) {
                                        contents[s] = item;
                                        placed = true;
                                        break;
                                    }
                                }
                                if (!placed) leftover.put(idx, item);
                            }
                        }
                        yield leftover;
                    }
                    case "removeItem" -> new HashMap<Integer, ItemStack>();
                    case "getContents", "getStorageContents" -> Arrays.copyOf(contents, size);
                    case "setContents", "setStorageContents" -> {
                        if (args != null && args.length == 1 && args[0] instanceof ItemStack[] arr) {
                            Arrays.fill(contents, null);
                            System.arraycopy(arr, 0, contents, 0, Math.min(arr.length, size));
                        }
                        yield null;
                    }
                    case "clear" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) {
                            int slot = n.intValue();
                            if (slot >= 0 && slot < size) contents[slot] = null;
                        } else {
                            Arrays.fill(contents, null);
                        }
                        yield null;
                    }
                    case "firstEmpty" -> {
                        for (int i = 0; i < size; i++) {
                            if (contents[i] == null || contents[i].getType() == Material.AIR) yield i;
                        }
                        yield -1;
                    }
                    case "first" -> -1;
                    case "isEmpty" -> {
                        for (ItemStack is : contents) {
                            if (is != null && is.getType() != Material.AIR) yield false;
                        }
                        yield true;
                    }
                    case "all" -> new HashMap<Integer, ItemStack>();
                    case "iterator" -> Arrays.asList(contents).listIterator();
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
        if (title != null && !title.isEmpty()) {
            VIRTUAL_TITLES.put(inv, title);
        }
        return inv;
    }

    public static BossBar createBossBar(String initialTitle, BarColor initialColor, BarStyle initialStyle) {
        AtomicReference<String> title = new AtomicReference<>(initialTitle != null ? initialTitle : "");
        AtomicReference<BarColor> color = new AtomicReference<>(initialColor != null ? initialColor : BarColor.PURPLE);
        AtomicReference<BarStyle> style = new AtomicReference<>(initialStyle != null ? initialStyle : BarStyle.SOLID);
        AtomicReference<Double> progress = new AtomicReference<>(1.0);
        AtomicBoolean visible = new AtomicBoolean(true);
        Set<Player> players = ConcurrentHashMap.newKeySet();
        ServerBossEvent mcBar = new ServerBossEvent(
                UUID.randomUUID(),
                Component.literal(title.get()),
                toMcColor(color.get()),
                toMcOverlay(style.get())
        );

        return (BossBar) Proxy.newProxyInstance(
                BossBar.class.getClassLoader(),
                new Class<?>[]{BossBar.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getTitle" -> title.get();
                    case "setTitle" -> {
                        String t = args != null && args.length == 1 && args[0] instanceof String s ? s : "";
                        title.set(t);
                        mcBar.setName(Component.literal(t));
                        yield null;
                    }
                    case "getColor" -> color.get();
                    case "setColor" -> {
                        if (args != null && args.length == 1 && args[0] instanceof BarColor c) {
                            color.set(c);
                            mcBar.setColor(toMcColor(c));
                        }
                        yield null;
                    }
                    case "getStyle" -> style.get();
                    case "setStyle" -> {
                        if (args != null && args.length == 1 && args[0] instanceof BarStyle s) {
                            style.set(s);
                            mcBar.setOverlay(toMcOverlay(s));
                        }
                        yield null;
                    }
                    case "getProgress" -> progress.get();
                    case "setProgress" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) {
                            double d = Math.max(0.0, Math.min(1.0, n.doubleValue()));
                            progress.set(d);
                            mcBar.setProgress((float) d);
                        }
                        yield null;
                    }
                    case "isVisible" -> visible.get();
                    case "setVisible" -> {
                        boolean v = args != null && args.length == 1 && Boolean.TRUE.equals(args[0]);
                        visible.set(v);
                        mcBar.setVisible(v);
                        yield null;
                    }
                    case "addPlayer" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Player p) {
                            players.add(p);
                            ServerPlayer sp = HybridWrappers.unwrapPlayer(p);
                            if (sp != null) mcBar.addPlayer(sp);
                        }
                        yield null;
                    }
                    case "removePlayer" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Player p) {
                            players.remove(p);
                            ServerPlayer sp = HybridWrappers.unwrapPlayer(p);
                            if (sp != null) mcBar.removePlayer(sp);
                        }
                        yield null;
                    }
                    case "removeAll" -> {
                        players.clear();
                        mcBar.removeAllPlayers();
                        yield null;
                    }
                    case "getPlayers" -> new ArrayList<>(players);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static BossEvent.BossBarColor toMcColor(BarColor c) {
        if (c == null) return BossEvent.BossBarColor.PURPLE;
        return switch (c) {
            case PINK -> BossEvent.BossBarColor.PINK;
            case BLUE -> BossEvent.BossBarColor.BLUE;
            case RED -> BossEvent.BossBarColor.RED;
            case GREEN -> BossEvent.BossBarColor.GREEN;
            case YELLOW -> BossEvent.BossBarColor.YELLOW;
            case WHITE -> BossEvent.BossBarColor.WHITE;
            default -> BossEvent.BossBarColor.PURPLE;
        };
    }

    private static BossEvent.BossBarOverlay toMcOverlay(BarStyle s) {
        if (s == null) return BossEvent.BossBarOverlay.PROGRESS;
        return switch (s) {
            case SEGMENTED_6 -> BossEvent.BossBarOverlay.NOTCHED_6;
            case SEGMENTED_10 -> BossEvent.BossBarOverlay.NOTCHED_10;
            case SEGMENTED_12 -> BossEvent.BossBarOverlay.NOTCHED_12;
            case SEGMENTED_20 -> BossEvent.BossBarOverlay.NOTCHED_20;
            default -> BossEvent.BossBarOverlay.PROGRESS;
        };
    }

    public static OfflinePlayer createOfflinePlayer(MinecraftServer mcServer, UUID uuid, String name) {
        UUID resolvedId = uuid != null ? uuid : UUID.nameUUIDFromBytes(("OfflinePlayer:" + (name != null ? name : "")).getBytes(StandardCharsets.UTF_8));
        return (OfflinePlayer) Proxy.newProxyInstance(
                OfflinePlayer.class.getClassLoader(),
                new Class<?>[]{OfflinePlayer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> resolvedId;
                    case "getName" -> {
                        ServerPlayer sp = mcServer.getPlayerList().getPlayer(resolvedId);
                        yield sp != null ? sp.getScoreboardName() : name;
                    }
                    case "isOnline" -> mcServer.getPlayerList().getPlayer(resolvedId) != null;
                    case "getPlayer" -> HybridWrappers.wrapPlayer(mcServer.getPlayerList().getPlayer(resolvedId));
                    case "hasPlayedBefore" -> true;
                    case "getPersistentDataContainer" -> getPlayerPdc(resolvedId);
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> resolvedId.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static BanList<?> getBanList(BanList.Type type) {
        return BAN_LISTS.computeIfAbsent(type, t -> {
            Map<String, BanEntry<?>> entries = new ConcurrentHashMap<>();
            return (BanList<?>) Proxy.newProxyInstance(
                    BanList.class.getClassLoader(),
                    new Class<?>[]{BanList.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getBanEntry" -> args != null && args.length == 1 ? entries.get(String.valueOf(args[0])) : null;
                        case "isBanned" -> args != null && args.length == 1 && entries.containsKey(String.valueOf(args[0]));
                        case "pardon" -> {
                            if (args != null && args.length == 1) entries.remove(String.valueOf(args[0]));
                            yield null;
                        }
                        case "getBanEntries", "getEntries" -> new HashSet<>(entries.values());
                        default -> defaultReturn(method.getReturnType());
                    }
            );
        });
    }

    public static PlayerProfile createPlayerProfile(UUID id, String name, GameProfile backingProfile) {
        AtomicReference<UUID> uuidRef = new AtomicReference<>(id != null ? id : (backingProfile != null ? backingProfile.id() : UUID.randomUUID()));
        AtomicReference<String> nameRef = new AtomicReference<>(name != null ? name : (backingProfile != null ? backingProfile.name() : ""));
        Set<ProfileProperty> props = Collections.synchronizedSet(new LinkedHashSet<>());
        if (backingProfile != null) {
            backingProfile.properties().values().forEach(p ->
                    props.add(new ProfileProperty(p.name(), p.value(), p.signature()))
            );
        }
        return (PlayerProfile) Proxy.newProxyInstance(
                PlayerProfile.class.getClassLoader(),
                new Class<?>[]{PlayerProfile.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getId" -> uuidRef.get();
                    case "setId" -> {
                        UUID prev = uuidRef.get();
                        if (args != null && args.length == 1 && args[0] instanceof UUID u) uuidRef.set(u);
                        yield prev;
                    }
                    case "getUniqueId" -> uuidRef.get();
                    case "getName" -> nameRef.get();
                    case "setName" -> {
                        String prev = nameRef.get();
                        if (args != null && args.length == 1 && args[0] instanceof String s) nameRef.set(s);
                        yield prev;
                    }
                    case "getProperties" -> new LinkedHashSet<>(props);
                    case "setProperty" -> {
                        if (args != null && args.length == 1 && args[0] instanceof ProfileProperty pp) {
                            props.removeIf(p -> p.getName().equals(pp.getName()));
                            props.add(pp);
                        }
                        yield null;
                    }
                    case "setProperties" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Iterable<?> it) {
                            props.clear();
                            for (Object o : it) {
                                if (o instanceof ProfileProperty pp) props.add(pp);
                            }
                        }
                        yield null;
                    }
                    case "removeProperty" -> args != null && args.length == 1 && props.removeIf(p -> p.getName().equals(String.valueOf(args[0])));
                    case "clearProperties" -> { props.clear(); yield null; }
                    case "hasTextures" -> props.stream().anyMatch(p -> "textures".equals(p.getName()));
                    case "complete", "completeFromCache" -> true;
                    case "update" -> CompletableFuture.completedFuture(proxy);
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> Objects.hash(uuidRef.get(), nameRef.get());
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        return null;
    }

    public static final class AetherisItemStack extends ItemStack {
        private Material type;
        private int amount;
        private ItemMeta itemMeta;
        private final PersistentDataContainer pdc = createPdc();

        public AetherisItemStack(Material type, int amount) {
            super();
            this.type = type != null ? type : Material.AIR;
            this.amount = Math.max(0, amount);
        }

        @Override
        public Material getType() {
            return type;
        }

        @Override
        public void setType(Material type) {
            this.type = type != null ? type : Material.AIR;
        }

        @Override
        public ItemStack withType(Material type) {
            AetherisItemStack copy = new AetherisItemStack(type, this.amount);
            copy.itemMeta = this.itemMeta;
            return copy;
        }

        @Override
        public int getAmount() {
            return amount;
        }

        @Override
        public void setAmount(int amount) {
            this.amount = Math.max(0, amount);
        }

        @Override
        public boolean isEmpty() {
            return type == Material.AIR || amount <= 0;
        }

        @Override
        public int getMaxStackSize() {
            return type != null ? type.getMaxStackSize() : 64;
        }

        @Override
        public boolean hasItemMeta() {
            return itemMeta != null;
        }

        @Override
        public ItemMeta getItemMeta() {
            if (type == Material.AIR) return null;
            if (itemMeta == null) {
                itemMeta = createItemMeta(type);
            }
            return itemMeta;
        }

        @Override
        public boolean setItemMeta(ItemMeta itemMeta) {
            this.itemMeta = itemMeta;
            return true;
        }

        @Override
        public void addEnchantment(Enchantment ench, int level) {
            ItemMeta m = getItemMeta();
            if (m != null) m.addEnchant(ench, level, false);
        }

        @Override
        public void addUnsafeEnchantment(Enchantment ench, int level) {
            ItemMeta m = getItemMeta();
            if (m != null) m.addEnchant(ench, level, true);
        }

        @Override
        public int removeEnchantment(Enchantment ench) {
            ItemMeta m = getItemMeta();
            if (m == null) return 0;
            int prev = m.getEnchantLevel(ench);
            m.removeEnchant(ench);
            return prev;
        }

        @Override
        public Map<Enchantment, Integer> getEnchantments() {
            ItemMeta m = itemMeta;
            return m != null ? m.getEnchants() : Collections.emptyMap();
        }

        @Override
        public int getEnchantmentLevel(Enchantment ench) {
            ItemMeta m = itemMeta;
            return m != null ? m.getEnchantLevel(ench) : 0;
        }

        @Override
        public boolean containsEnchantment(Enchantment ench) {
            ItemMeta m = itemMeta;
            return m != null && m.hasEnchant(ench);
        }

        @Override
        public io.papermc.paper.persistence.PersistentDataContainerView getPersistentDataContainer() {
            return itemMeta != null ? itemMeta.getPersistentDataContainer() : pdc;
        }

        @Override
        public boolean editPersistentDataContainer(Consumer<PersistentDataContainer> consumer) {
            ItemMeta m = getItemMeta();
            if (m != null && consumer != null) {
                consumer.accept(m.getPersistentDataContainer());
                return true;
            }
            return false;
        }

        @Override
        public ItemStack clone() {
            AetherisItemStack copy = new AetherisItemStack(this.type, this.amount);
            copy.itemMeta = this.itemMeta;
            return copy;
        }

        @Override
        public boolean isSimilar(ItemStack stack) {
            return stack != null && stack.getType() == this.type;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ItemStack other)) return false;
            return other.getType() == this.type && other.getAmount() == this.amount;
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, amount);
        }

        @Override
        public Map<String, Object> serialize() {
            Map<String, Object> map = new HashMap<>();
            map.put("type", type.name());
            map.put("amount", amount);
            return map;
        }

        @Override
        public String toString() {
            return "ItemStack{" + type.name() + " x " + amount + "}";
        }
    }
}
