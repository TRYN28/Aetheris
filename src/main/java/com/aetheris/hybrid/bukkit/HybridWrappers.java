package com.aetheris.hybrid.bukkit;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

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
                    case "getHealth" -> (double) sp.getHealth();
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

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        return null;
    }
}
