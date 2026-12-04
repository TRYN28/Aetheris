package com.aetheris.hybrid.bukkit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class HybridWrappers {

    private static final Map<UUID, Player> PLAYER_CACHE = new HashMap<>();
    private static final Map<String, World> WORLD_CACHE = new HashMap<>();

    private HybridWrappers() {}

    public static World wrapWorld(ServerLevel level) {
        if (level == null) return null;
        final String name;
        if (level.dimension() == Level.OVERWORLD) name = "world";
        else if (level.dimension() == Level.NETHER) name = "world_nether";
        else if (level.dimension() == Level.END) name = "world_the_end";
        else name = level.dimension().identifier().getPath();
        return WORLD_CACHE.computeIfAbsent(name, n -> (World) Proxy.newProxyInstance(
                World.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getUID" -> UUID.nameUUIDFromBytes(name.getBytes());
                    case "getEnvironment" -> {
                        if (level.dimension() == Level.NETHER) yield World.Environment.NETHER;
                        if (level.dimension() == Level.END) yield World.Environment.THE_END;
                        yield World.Environment.NORMAL;
                    }
                    case "getTime" -> level.getGameTime() % 24000L;
                    case "getFullTime" -> level.getGameTime();
                    case "getMinHeight" -> level.getMinY();
                    case "getMaxHeight" -> level.getMaxY();
                    case "getPlayers" -> level.players().stream().map(HybridWrappers::wrapPlayer).toList();
                    case "getEntities", "getLivingEntities" -> new ArrayList<>();
                    case "getLoadedChunks" -> new org.bukkit.Chunk[0];
                    case "getChunkAt" -> {
                        int cx = 0, cz = 0;
                        if (args != null && args.length == 2) {
                            cx = ((Number) args[0]).intValue();
                            cz = ((Number) args[1]).intValue();
                        } else if (args != null && args.length == 1 && args[0] instanceof Location l) {
                            cx = l.getBlockX() >> 4;
                            cz = l.getBlockZ() >> 4;
                        } else if (args != null && args.length == 1 && args[0] instanceof Block b) {
                            cx = b.getX() >> 4;
                            cz = b.getZ() >> 4;
                        }
                        yield wrapChunk(level, (World) proxy, cx, cz);
                    }
                    case "getBlockAt" -> {
                        if (args != null && args.length == 3) {
                            yield wrapBlock(level, new BlockPos((int) args[0], (int) args[1], (int) args[2]));
                        }
                        if (args != null && args.length == 1 && args[0] instanceof Location l) {
                            yield wrapBlock(level, new BlockPos(l.getBlockX(), l.getBlockY(), l.getBlockZ()));
                        }
                        yield null;
                    }
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "AetherisWorld(" + name + ")";
                    default -> defaultReturn(method.getReturnType());
                }
        ));
    }

    public static org.bukkit.Chunk wrapChunk(ServerLevel level, World world, int cx, int cz) {
        return (org.bukkit.Chunk) Proxy.newProxyInstance(
                org.bukkit.Chunk.class.getClassLoader(),
                new Class<?>[]{org.bukkit.Chunk.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getX" -> cx;
                    case "getZ" -> cz;
                    case "getWorld" -> world;
                    case "isLoaded" -> level.hasChunk(cx, cz);
                    case "load" -> true;
                    case "getEntities" -> new org.bukkit.entity.Entity[0];
                    case "getTileEntities" -> new org.bukkit.block.BlockState[0];
                    case "getBlock" -> args != null && args.length == 3
                            ? wrapBlock(level, new BlockPos((cx << 4) + (int) args[0], (int) args[1], (cz << 4) + (int) args[2]))
                            : null;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> 31 * cx + cz;
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static Block wrapBlock(ServerLevel level, BlockPos pos) {
        return (Block) Proxy.newProxyInstance(
                Block.class.getClassLoader(),
                new Class<?>[]{Block.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getX" -> pos.getX();
                    case "getY" -> pos.getY();
                    case "getZ" -> pos.getZ();
                    case "getWorld" -> wrapWorld(level);
                    case "getLocation" -> new Location(wrapWorld(level), pos.getX(), pos.getY(), pos.getZ());
                    case "getType" -> Material.STONE;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> pos.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static Player wrapPlayer(ServerPlayer sp) {
        if (sp == null) return null;
        return PLAYER_CACHE.compute(sp.getUUID(), (id, existing) -> (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> sp.getScoreboardName();
                    case "getDisplayName" -> sp.getDisplayName().getString();
                    case "getUniqueId" -> sp.getUUID();
                    case "isOnline" -> !sp.hasDisconnected();
                    case "isDead" -> !sp.isAlive();
                    case "isOp" -> sp.level().getServer().getPlayerList().isOp(sp.nameAndId());
                    case "hasPermission" -> true;
                    case "getWorld" -> wrapWorld(sp.level());
                    case "getLocation" -> new Location(wrapWorld(sp.level()), sp.getX(), sp.getY(), sp.getZ(), sp.getYRot(), sp.getXRot());
                    case "getInventory" -> wrapPlayerInventory(sp);
                    case "getEnderChest" -> wrapSimpleInventory(sp, 27);
                    case "getScoreboard" -> MAIN_SCOREBOARD;
                    case "setScoreboard" -> null;
                    case "getItemInHand" -> toBukkitItem(sp.getMainHandItem());
                    case "getGameMode" -> GameMode.SURVIVAL;
                    case "getHealth" -> (double) sp.getHealth();
                    case "getMaxHealth" -> (double) sp.getMaxHealth();
                    case "getFoodLevel" -> sp.getFoodData().getFoodLevel();
                    case "setHealth" -> {
                        if (args != null && args.length == 1) sp.setHealth(((Number) args[0]).floatValue());
                        yield null;
                    }
                    case "sendMessage" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof String s) {
                            sp.sendSystemMessage(Component.literal(s));
                        }
                        yield null;
                    }
                    case "teleport" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Location l) {
                            sp.teleportTo(l.getX(), l.getY(), l.getZ());
                            yield true;
                        }
                        yield false;
                    }
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> sp.getUUID().hashCode();
                    case "toString" -> "AetherisPlayer(" + sp.getScoreboardName() + ")";
                    default -> defaultReturn(method.getReturnType());
                }
        ));
    }

    public static void evictPlayer(UUID uuid) {
        PLAYER_CACHE.remove(uuid);
    }

    public static ConsoleCommandSender createConsoleSender(MinecraftServer server) {
        return (ConsoleCommandSender) Proxy.newProxyInstance(
                ConsoleCommandSender.class.getClassLoader(),
                new Class<?>[]{ConsoleCommandSender.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> "CONSOLE";
                    case "isOp", "hasPermission" -> true;
                    case "sendMessage" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof String s) {
                            System.out.println(ChatColor.stripColor(s));
                        }
                        yield null;
                    }
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    @SuppressWarnings("deprecation")
    public static UnsafeValues createUnsafeValues() {
        return (UnsafeValues) Proxy.newProxyInstance(
                UnsafeValues.class.getClassLoader(),
                new Class<?>[]{UnsafeValues.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getDataVersion" -> 4671;
                    case "processClass" -> args != null && args.length >= 3 ? args[2] : null;
                    case "isSupportedApiVersion" -> true;
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static final Scoreboard MAIN_SCOREBOARD = createScoreboard();

    public static ScoreboardManager createScoreboardManager() {
        return (ScoreboardManager) Proxy.newProxyInstance(
                ScoreboardManager.class.getClassLoader(),
                new Class<?>[]{ScoreboardManager.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMainScoreboard" -> MAIN_SCOREBOARD;
                    case "getNewScoreboard" -> createScoreboard();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Scoreboard createScoreboard() {
        Map<String, Objective> objectives = new ConcurrentHashMap<>();
        Map<String, Team> teams = new ConcurrentHashMap<>();
        return (Scoreboard) Proxy.newProxyInstance(
                Scoreboard.class.getClassLoader(),
                new Class<?>[]{Scoreboard.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "registerNewObjective" -> {
                        String name = args != null && args.length >= 1 && args[0] instanceof String s ? s : "obj";
                        String display = args != null && args.length >= 3 && args[2] instanceof String s ? s : name;
                        yield objectives.computeIfAbsent(name, n -> createObjective(n, display));
                    }
                    case "getObjective" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) {
                            yield objectives.get(s);
                        }
                        if (args != null && args.length == 1 && args[0] instanceof DisplaySlot slot) {
                            for (Objective o : objectives.values()) {
                                if (o.getDisplaySlot() == slot) yield o;
                            }
                        }
                        yield null;
                    }
                    case "getObjectives", "getObjectivesByCriteria" -> new HashSet<>(objectives.values());
                    case "registerNewTeam" -> {
                        String name = args != null && args.length >= 1 && args[0] instanceof String s ? s : "team";
                        yield teams.computeIfAbsent(name, HybridWrappers::createTeam);
                    }
                    case "getTeam" -> args != null && args.length == 1 && args[0] instanceof String s ? teams.get(s) : null;
                    case "getTeams" -> new HashSet<>(teams.values());
                    case "getEntryTeam" -> {
                        String entry = args != null && args.length == 1 && args[0] instanceof String s ? s : "";
                        for (Team t : teams.values()) {
                            if (t.hasEntry(entry)) yield t;
                        }
                        yield null;
                    }
                    case "getPlayerTeam" -> {
                        if (args != null && args.length == 1 && args[0] instanceof OfflinePlayer op && op.getName() != null) {
                            for (Team t : teams.values()) {
                                if (t.hasEntry(op.getName())) yield t;
                            }
                        }
                        yield null;
                    }
                    case "getEntries" -> new HashSet<String>();
                    case "getPlayers" -> new HashSet<OfflinePlayer>();
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Objective createObjective(String name, String initialDisplayName) {
        Map<String, Score> scores = new ConcurrentHashMap<>();
        AtomicReference<String> displayName = new AtomicReference<>(initialDisplayName);
        AtomicReference<DisplaySlot> displaySlot = new AtomicReference<>(null);
        return (Objective) Proxy.newProxyInstance(
                Objective.class.getClassLoader(),
                new Class<?>[]{Objective.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getDisplayName" -> displayName.get();
                    case "setDisplayName" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) displayName.set(s);
                        yield null;
                    }
                    case "getDisplaySlot" -> displaySlot.get();
                    case "setDisplaySlot" -> {
                        displaySlot.set(args != null && args.length == 1 && args[0] instanceof DisplaySlot ds ? ds : null);
                        yield null;
                    }
                    case "getScore" -> {
                        String entry = args != null && args.length == 1
                                ? (args[0] instanceof OfflinePlayer op ? String.valueOf(op.getName()) : String.valueOf(args[0]))
                                : "";
                        yield scores.computeIfAbsent(entry, HybridWrappers::createScore);
                    }
                    case "isModifiable" -> true;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> name.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Score createScore(String entry) {
        AtomicInteger value = new AtomicInteger(0);
        return (Score) Proxy.newProxyInstance(
                Score.class.getClassLoader(),
                new Class<?>[]{Score.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getEntry" -> entry;
                    case "getScore" -> value.get();
                    case "setScore" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) value.set(n.intValue());
                        yield null;
                    }
                    case "isScoreSet" -> true;
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Team createTeam(String name) {
        Set<String> entries = ConcurrentHashMap.newKeySet();
        AtomicReference<String> displayName = new AtomicReference<>(name);
        AtomicReference<String> prefix = new AtomicReference<>("");
        AtomicReference<String> suffix = new AtomicReference<>("");
        return (Team) Proxy.newProxyInstance(
                Team.class.getClassLoader(),
                new Class<?>[]{Team.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getDisplayName" -> displayName.get();
                    case "setDisplayName" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) displayName.set(s);
                        yield null;
                    }
                    case "getPrefix" -> prefix.get();
                    case "setPrefix" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) prefix.set(s);
                        yield null;
                    }
                    case "getSuffix" -> suffix.get();
                    case "setSuffix" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) suffix.set(s);
                        yield null;
                    }
                    case "addEntry" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) entries.add(s);
                        yield null;
                    }
                    case "removeEntry" -> args != null && args.length == 1 && args[0] instanceof String s && entries.remove(s);
                    case "hasEntry" -> args != null && args.length == 1 && args[0] instanceof String s && entries.contains(s);
                    case "getEntries" -> new HashSet<>(entries);
                    case "getSize" -> entries.size();
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> name.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static ItemStack toBukkitItem(net.minecraft.world.item.ItemStack nms) {
        if (nms == null || nms.isEmpty()) return null;
        String path = BuiltInRegistries.ITEM.getKey(nms.getItem()).getPath();
        Material mat = Material.matchMaterial(path);
        if (mat == null) mat = Material.STONE;
        return new ItemStack(mat, Math.max(1, nms.getCount()));
    }

    public static PlayerInventory wrapPlayerInventory(ServerPlayer sp) {
        net.minecraft.world.entity.player.Inventory inv = sp.getInventory();
        return (PlayerInventory) Proxy.newProxyInstance(
                PlayerInventory.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getSize" -> Math.max(41, inv.getContainerSize());
                    case "getItem" -> {
                        int slot = args != null && args.length == 1 && args[0] instanceof Number n ? n.intValue() : 0;
                        yield (slot >= 0 && slot < inv.getContainerSize()) ? toBukkitItem(inv.getItem(slot)) : null;
                    }
                    case "getContents" -> {
                        int size = Math.max(41, inv.getContainerSize());
                        ItemStack[] arr = new ItemStack[size];
                        for (int i = 0; i < Math.min(size, inv.getContainerSize()); i++) {
                            arr[i] = toBukkitItem(inv.getItem(i));
                        }
                        yield arr;
                    }
                    case "getStorageContents" -> {
                        ItemStack[] arr = new ItemStack[36];
                        for (int i = 0; i < Math.min(36, inv.getContainerSize()); i++) {
                            arr[i] = toBukkitItem(inv.getItem(i));
                        }
                        yield arr;
                    }
                    case "getArmorContents" -> {
                        ItemStack[] arr = new ItemStack[4];
                        for (int i = 0; i < 4; i++) {
                            int slot = 36 + i;
                            arr[i] = slot < inv.getContainerSize() ? toBukkitItem(inv.getItem(slot)) : null;
                        }
                        yield arr;
                    }
                    case "getExtraContents" -> new ItemStack[]{
                            inv.getContainerSize() > 40 ? toBukkitItem(inv.getItem(40)) : null
                    };
                    case "getBoots" -> inv.getContainerSize() > 36 ? toBukkitItem(inv.getItem(36)) : null;
                    case "getLeggings" -> inv.getContainerSize() > 37 ? toBukkitItem(inv.getItem(37)) : null;
                    case "getChestplate" -> inv.getContainerSize() > 38 ? toBukkitItem(inv.getItem(38)) : null;
                    case "getHelmet" -> inv.getContainerSize() > 39 ? toBukkitItem(inv.getItem(39)) : null;
                    case "getItemInMainHand", "getItemInHand" -> toBukkitItem(sp.getMainHandItem());
                    case "getItemInOffHand" -> toBukkitItem(sp.getOffhandItem());
                    case "getHolder" -> wrapPlayer(sp);
                    case "addItem", "removeItem", "all" -> new HashMap<Integer, ItemStack>();
                    case "first", "firstEmpty" -> -1;
                    case "iterator" -> {
                        ItemStack[] arr = new ItemStack[36];
                        for (int i = 0; i < Math.min(36, inv.getContainerSize()); i++) {
                            arr[i] = toBukkitItem(inv.getItem(i));
                        }
                        yield Arrays.asList(arr).listIterator();
                    }
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Inventory wrapSimpleInventory(ServerPlayer sp, int size) {
        return (Inventory) Proxy.newProxyInstance(
                Inventory.class.getClassLoader(),
                new Class<?>[]{Inventory.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getSize" -> size;
                    case "getContents", "getStorageContents" -> new ItemStack[size];
                    case "getHolder" -> wrapPlayer(sp);
                    case "addItem", "removeItem", "all" -> new HashMap<Integer, ItemStack>();
                    case "first", "firstEmpty" -> -1;
                    case "iterator" -> Arrays.asList(new ItemStack[size]).listIterator();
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
        return null;
    }
}
