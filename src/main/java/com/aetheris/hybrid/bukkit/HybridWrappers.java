package com.aetheris.hybrid.bukkit;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.mojang.authlib.properties.Property;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.UnsafeValues;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.Vector;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class HybridWrappers {

    private static final Map<UUID, Player> PLAYER_CACHE = new HashMap<>();
    private static final Map<UUID, ServerPlayer> NMS_PLAYER_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, World> WORLD_CACHE = new HashMap<>();
    private static volatile MinecraftServer mcServerRef;

    private HybridWrappers() {}

    public static ServerPlayer unwrapPlayer(Player player) {
        if (player == null) return null;
        return NMS_PLAYER_CACHE.get(player.getUniqueId());
    }

    public static void setMinecraftServer(MinecraftServer server) {
        mcServerRef = server;
    }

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
                    case "key", "getKey" -> org.bukkit.NamespacedKey.minecraft(name);
                    case "getServer" -> Bukkit.getServer();
                    case "getHandle" -> level;
                    case "getUID" -> UUID.nameUUIDFromBytes(name.getBytes());
                    case "getEnvironment" -> {
                        if (level.dimension() == Level.NETHER) yield World.Environment.NETHER;
                        if (level.dimension() == Level.END) yield World.Environment.THE_END;
                        yield World.Environment.NORMAL;
                    }
                    case "getTime" -> level.getOverworldClockTime() % 24000L;
                    case "setTime" -> null;
                    case "getFullTime" -> level.getOverworldClockTime();
                    case "setFullTime" -> null;
                    case "getHighestBlockYAt" -> {
                        int x = 0, z = 0;
                        if (args != null && args.length >= 2 && args[0] instanceof Number nx && args[1] instanceof Number nz) {
                            x = nx.intValue();
                            z = nz.intValue();
                        } else if (args != null && args.length >= 1 && args[0] instanceof Location l) {
                            x = l.getBlockX();
                            z = l.getBlockZ();
                        }
                        yield level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    }
                    case "getHighestBlockAt" -> {
                        int x = 0, z = 0;
                        if (args != null && args.length >= 2 && args[0] instanceof Number nx && args[1] instanceof Number nz) {
                            x = nx.intValue();
                            z = nz.intValue();
                        } else if (args != null && args.length >= 1 && args[0] instanceof Location l) {
                            x = l.getBlockX();
                            z = l.getBlockZ();
                        }
                        int y = Math.max(level.getMinY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1);
                        yield wrapBlock(level, new BlockPos(x, y, z));
                    }
                    case "hasStorm" -> level.isRaining();
                    case "isThundering" -> level.isThundering();
                    case "getDifficulty" -> switch (level.getDifficulty()) {
                        case PEACEFUL -> Difficulty.PEACEFUL;
                        case EASY -> Difficulty.EASY;
                        case HARD -> Difficulty.HARD;
                        default -> Difficulty.NORMAL;
                    };
                    case "getSpawnLocation" -> new Location((World) proxy, 0, 64, 0);
                    case "getMinHeight" -> level.getMinY();
                    case "getMaxHeight" -> level.getMaxY() + 1;
                    case "getPlayers" -> level.players().stream().map(HybridWrappers::wrapPlayer).toList();
                    case "getEntities" -> {
                        List<Entity> list = new ArrayList<>();
                        for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                            list.add(wrapEntity(e));
                        }
                        yield list;
                    }
                    case "getLivingEntities" -> {
                        List<org.bukkit.entity.LivingEntity> list = new ArrayList<>();
                        for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                            if (e instanceof LivingEntity && wrapEntity(e) instanceof org.bukkit.entity.LivingEntity le) {
                                list.add(le);
                            }
                        }
                        yield list;
                    }
                    case "getNearbyEntities" -> {
                        List<Entity> list = new ArrayList<>();
                        if (args != null && args.length >= 4 && args[0] instanceof Location center) {
                            double rx = ((Number) args[1]).doubleValue();
                            double ry = ((Number) args[2]).doubleValue();
                            double rz = ((Number) args[3]).doubleValue();
                            for (net.minecraft.world.entity.Entity e : level.getAllEntities()) {
                                if (Math.abs(e.getX() - center.getX()) <= rx
                                        && Math.abs(e.getY() - center.getY()) <= ry
                                        && Math.abs(e.getZ() - center.getZ()) <= rz) {
                                    list.add(wrapEntity(e));
                                }
                            }
                        }
                        yield list;
                    }
                    case "getPersistentDataContainer" -> HybridMetaAndData.getWorldPdc(name);
                    case "spawn" -> {
                        if (args != null && args.length >= 2 && args[0] instanceof Location loc && args[1] instanceof Class<?> clazz) {
                            Entity spawned = spawnEntityByClass(level, loc, clazz);
                            if (args.length >= 3 && args[2] instanceof java.util.function.Consumer c) {
                                c.accept(spawned);
                            }
                            yield spawned;
                        }
                        yield null;
                    }
                    case "spawnEntity" -> {
                        if (args != null && args.length >= 2 && args[0] instanceof Location loc && args[1] instanceof EntityType et) {
                            Class<?> clazz = et.getEntityClass() != null ? et.getEntityClass() : Entity.class;
                            yield spawnRealEntity(level, loc, et, clazz);
                        }
                        yield null;
                    }
                    case "dropItem", "dropItemNaturally" -> {
                        if (args != null && args.length >= 2 && args[0] instanceof Location loc && args[1] instanceof ItemStack is) {
                            ItemEntity ie = new ItemEntity(level, loc.getX(), loc.getY(), loc.getZ(), toNmsItem(is));
                            level.addFreshEntity(ie);
                            yield wrapEntity(ie, org.bukkit.entity.Item.class);
                        }
                        yield args != null && args.length >= 1 && args[0] instanceof Location loc
                                ? wrapSpawnedEntity(org.bukkit.entity.Item.class, loc) : null;
                    }
                    case "strikeLightning", "strikeLightningEffect" -> args != null && args.length >= 1 && args[0] instanceof Location loc
                            ? wrapSpawnedEntity(org.bukkit.entity.LightningStrike.class, loc) : null;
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
                    case "getType" -> {
                        String path = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath();
                        Material m = Material.matchMaterial(path);
                        yield m != null ? m : Material.STONE;
                    }
                    case "setType" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Material m) {
                            var mcBlock = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(m.name().toLowerCase()));
                            level.setBlock(pos, mcBlock.defaultBlockState(), 3);
                        }
                        yield null;
                    }
                    case "isEmpty" -> level.getBlockState(pos).isAir();
                    case "isLiquid" -> !level.getBlockState(pos).getFluidState().isEmpty();
                    case "isPassable" -> level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
                    case "getRelative" -> {
                        if (args != null && args.length == 1 && args[0] instanceof org.bukkit.block.BlockFace bf) {
                            yield wrapBlock(level, pos.offset(bf.getModX(), bf.getModY(), bf.getModZ()));
                        }
                        if (args != null && args.length == 3 && args[0] instanceof Number dx && args[1] instanceof Number dy && args[2] instanceof Number dz) {
                            yield wrapBlock(level, pos.offset(dx.intValue(), dy.intValue(), dz.intValue()));
                        }
                        yield proxy;
                    }
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> pos.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static Player wrapPlayer(ServerPlayer sp) {
        if (sp == null) return null;
        NMS_PLAYER_CACHE.put(sp.getUUID(), sp);
        return PLAYER_CACHE.compute(sp.getUUID(), (id, existing) -> (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> sp.getScoreboardName();
                    case "getServer" -> Bukkit.getServer();
                    case "getDisplayName" -> sp.getDisplayName().getString();
                    case "getUniqueId" -> sp.getUUID();
                    case "isOnline" -> !sp.hasDisconnected();
                    case "isDead" -> !sp.isAlive();
                    case "isOp" -> sp.level().getServer().getPlayerList().isOp(sp.nameAndId());
                    case "hasPermission" -> {
                        boolean isOp = sp.level().getServer().getPlayerList().isOp(sp.nameAndId());
                        if (args != null && args.length == 1) {
                            String perm = args[0] instanceof Permission p ? p.getName() : String.valueOf(args[0]);
                            yield HybridMetaAndData.hasPermission(sp.getUUID(), perm, isOp);
                        }
                        yield isOp;
                    }
                    case "isPermissionSet" -> args != null && args.length == 1 && HybridMetaAndData.isPermissionSet(
                            sp.getUUID(), args[0] instanceof Permission p ? p.getName() : String.valueOf(args[0]));
                    case "addAttachment" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Plugin plugin) {
                            PermissionAttachment att = HybridMetaAndData.addAttachment(sp.getUUID(), plugin, (Permissible) proxy);
                            if (args.length >= 3 && args[1] instanceof String pName && args[2] instanceof Boolean val) {
                                att.setPermission(pName, val);
                            }
                            yield att;
                        }
                        yield null;
                    }
                    case "removeAttachment" -> {
                        if (args != null && args.length == 1 && args[0] instanceof PermissionAttachment att) {
                            HybridMetaAndData.removeAttachment(sp.getUUID(), att);
                        }
                        yield null;
                    }
                    case "getEffectivePermissions" -> HybridMetaAndData.getEffectivePermissions(sp.getUUID(), (Permissible) proxy);
                    case "getHandle" -> sp;
                    case "getWorld" -> wrapWorld(sp.level());
                    case "getLocation" -> new Location(wrapWorld(sp.level()), sp.getX(), sp.getY(), sp.getZ(), sp.getYRot(), sp.getXRot());
                    case "getEyeLocation" -> new Location(wrapWorld(sp.level()), sp.getX(), sp.getY() + sp.getEyeHeight(), sp.getZ(), sp.getYRot(), sp.getXRot());
                    case "getEntityId" -> sp.getId();
                    case "getType" -> EntityType.PLAYER;
                    case "isValid" -> sp.isAlive() && !sp.hasDisconnected();
                    case "getVelocity" -> new Vector(sp.getDeltaMovement().x, sp.getDeltaMovement().y, sp.getDeltaMovement().z);
                    case "setVelocity" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Vector v) {
                            sp.setDeltaMovement(v.getX(), v.getY(), v.getZ());
                        }
                        yield null;
                    }
                    case "getAddress" -> sp.connection.getRemoteAddress() instanceof InetSocketAddress isa
                            ? isa : new InetSocketAddress("127.0.0.1", 25565);
                    case "kickPlayer", "kick" -> {
                        String reason = args != null && args.length >= 1 && args[0] instanceof String s ? s : "Desconectado";
                        sp.connection.disconnect(Component.literal(reason));
                        yield null;
                    }
                    case "performCommand" -> args != null && args.length == 1 && args[0] instanceof String cmd
                            && Bukkit.dispatchCommand((CommandSender) proxy, cmd);
                    case "getInventory" -> wrapPlayerInventory(sp);
                    case "getEnderChest" -> wrapSimpleInventory(sp, 27);
                    case "getScheduler" -> wrapEntityScheduler();
                    case "openInventory" -> {
                        Inventory targetInv = (args != null && args.length == 1 && args[0] instanceof Inventory inv)
                                ? inv
                                : HybridMetaAndData.createVirtualInventory((Player) proxy, 27, InventoryType.CHEST, "Menu");
                        String invTitle = HybridMetaAndData.getInventoryTitle(targetInv);
                        InventoryView view = wrapInventoryView((Player) proxy, targetInv, invTitle);
                        InventoryOpenEvent openEv = new InventoryOpenEvent(view);
                        Bukkit.getPluginManager().callEvent(openEv);
                        if (!openEv.isCancelled()) {
                            int rows = Math.max(1, Math.min(6, targetInv.getSize() / 9));
                            int slots = rows * 9;
                            SimpleContainer container = new SimpleContainer(slots);
                            for (int i = 0; i < Math.min(slots, targetInv.getSize()); i++) {
                                container.setItem(i, toNmsItem(targetInv.getItem(i)));
                            }
                            sp.openMenu(new SimpleMenuProvider(
                                    (containerId, playerInv, p) -> new ChestMenu(
                                            rows == 1 ? net.minecraft.world.inventory.MenuType.GENERIC_9x1
                                                    : rows == 2 ? net.minecraft.world.inventory.MenuType.GENERIC_9x2
                                                    : rows == 3 ? net.minecraft.world.inventory.MenuType.GENERIC_9x3
                                                    : rows == 4 ? net.minecraft.world.inventory.MenuType.GENERIC_9x4
                                                    : rows == 5 ? net.minecraft.world.inventory.MenuType.GENERIC_9x5
                                                    : net.minecraft.world.inventory.MenuType.GENERIC_9x6,
                                            containerId, playerInv, container, rows) {
                                        @Override
                                        public void clicked(int slotId, int button, ContainerInput clickType, net.minecraft.world.entity.player.Player player) {
                                            org.bukkit.event.inventory.ClickType bClick = button == 1
                                                    ? org.bukkit.event.inventory.ClickType.RIGHT
                                                    : org.bukkit.event.inventory.ClickType.LEFT;
                                            InventoryType.SlotType sType = slotId < 0
                                                    ? InventoryType.SlotType.OUTSIDE
                                                    : InventoryType.SlotType.CONTAINER;
                                            InventoryClickEvent clickEv = new InventoryClickEvent(
                                                    view, sType, slotId, bClick, InventoryAction.PICKUP_ALL);
                                            Bukkit.getPluginManager().callEvent(clickEv);
                                            for (int i = 0; i < Math.min(container.getContainerSize(), targetInv.getSize()); i++) {
                                                container.setItem(i, toNmsItem(targetInv.getItem(i)));
                                            }
                                            if (clickEv.isCancelled()) {
                                                broadcastChanges();
                                                return;
                                            }
                                            super.clicked(slotId, button, clickType, player);
                                        }

                                        @Override
                                        public void removed(net.minecraft.world.entity.player.Player player) {
                                            super.removed(player);
                                            Bukkit.getPluginManager().callEvent(new InventoryCloseEvent(view));
                                        }
                                    },
                                    Component.literal(invTitle)
                            ));
                        }
                        yield view;
                    }
                    case "closeInventory" -> { sp.closeContainer(); yield null; }
                    case "getScoreboard" -> PLAYER_BOARDS.getOrDefault(sp.getUUID(), MAIN_SCOREBOARD);
                    case "setScoreboard" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Scoreboard sb) {
                            assignPlayerScoreboard(sp, sb);
                        }
                        yield null;
                    }
                    case "getPersistentDataContainer" -> HybridMetaAndData.getPlayerPdc(sp.getUUID());
                    case "getPlayerProfile" -> HybridMetaAndData.createPlayerProfile(sp.getUUID(), sp.getScoreboardName(), sp.getGameProfile());
                    case "setPlayerProfile" -> {
                        if (args != null && args.length == 1 && args[0] instanceof PlayerProfile pp) {
                            try {
                                var props = sp.getGameProfile().properties();
                                props.removeAll("textures");
                                for (ProfileProperty prop : pp.getProperties()) {
                                    if ("textures".equals(prop.getName())) {
                                        props.put("textures", new Property("textures", prop.getValue(), prop.getSignature()));
                                    }
                                }
                                var srv = sp.level().getServer();
                                var removePkt = new ClientboundPlayerInfoRemovePacket(List.of(sp.getUUID()));
                                var addPkt = ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(sp));
                                for (ServerPlayer online : srv.getPlayerList().getPlayers()) {
                                    online.connection.send(removePkt);
                                    online.connection.send(addPkt);
                                }
                            } catch (Throwable ignored) {}
                        }
                        yield null;
                    }
                    case "getAttribute" -> wrapAttributeInstance(args != null && args.length == 1 && args[0] instanceof Attribute a ? a : null);
                    case "getItemInHand" -> toBukkitItem(sp.getMainHandItem());
                    case "getGameMode" -> switch (sp.gameMode.getGameModeForPlayer()) {
                        case CREATIVE -> GameMode.CREATIVE;
                        case ADVENTURE -> GameMode.ADVENTURE;
                        case SPECTATOR -> GameMode.SPECTATOR;
                        default -> GameMode.SURVIVAL;
                    };
                    case "setGameMode" -> {
                        if (args != null && args.length == 1 && args[0] instanceof GameMode gm) {
                            sp.setGameMode(switch (gm) {
                                case CREATIVE -> GameType.CREATIVE;
                                case ADVENTURE -> GameType.ADVENTURE;
                                case SPECTATOR -> GameType.SPECTATOR;
                                default -> GameType.SURVIVAL;
                            });
                        }
                        yield null;
                    }
                    case "getHealth" -> (double) sp.getHealth();
                    case "getMaxHealth" -> (double) sp.getMaxHealth();
                    case "getFoodLevel" -> sp.getFoodData().getFoodLevel();
                    case "setFoodLevel" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) sp.getFoodData().setFoodLevel(n.intValue());
                        yield null;
                    }
                    case "getLevel" -> sp.experienceLevel;
                    case "setLevel" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) sp.giveExperienceLevels(n.intValue() - sp.experienceLevel);
                        yield null;
                    }
                    case "getExp" -> sp.experienceProgress;
                    case "setExp" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) sp.experienceProgress = n.floatValue();
                        yield null;
                    }
                    case "getExpToLevel" -> sp.getXpNeededForNextLevel();
                    case "giveExpLevels" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) sp.giveExperienceLevels(n.intValue());
                        yield null;
                    }
                    case "giveExp" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) sp.giveExperiencePoints(n.intValue());
                        yield null;
                    }
                    case "getTotalExperience" -> sp.totalExperience;
                    case "getAllowFlight" -> sp.getAbilities().mayfly;
                    case "setAllowFlight" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Boolean b) {
                            sp.getAbilities().mayfly = b;
                            sp.onUpdateAbilities();
                        }
                        yield null;
                    }
                    case "isFlying" -> sp.getAbilities().flying;
                    case "setFlying" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Boolean b) {
                            sp.getAbilities().flying = b;
                            sp.onUpdateAbilities();
                        }
                        yield null;
                    }
                    case "getBedSpawnLocation", "getRespawnLocation" -> new Location(wrapWorld(sp.level()), 0, 64, 0);
                    case "sendTitle" -> {
                        String title = args != null && args.length >= 1 && args[0] != null ? String.valueOf(args[0]) : "";
                        String sub = args != null && args.length >= 2 && args[1] != null ? String.valueOf(args[1]) : "";
                        int fadeIn = args != null && args.length >= 3 && args[2] instanceof Number n ? n.intValue() : 10;
                        int stay = args != null && args.length >= 4 && args[3] instanceof Number n ? n.intValue() : 70;
                        int fadeOut = args != null && args.length >= 5 && args[4] instanceof Number n ? n.intValue() : 20;
                        sp.connection.send(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
                        sp.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
                        sp.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(sub)));
                        yield null;
                    }
                    case "showTitle" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof net.kyori.adventure.title.Title advTitle) {
                            String t = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(advTitle.title());
                            String s = net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(advTitle.subtitle());
                            sp.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
                            sp.connection.send(new ClientboundSetTitleTextPacket(Component.literal(t)));
                            sp.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(s)));
                        }
                        yield null;
                    }
                    case "resetTitle" -> {
                        sp.connection.send(new ClientboundClearTitlesPacket(true));
                        yield null;
                    }
                    case "sendActionBar" -> {
                        String text = extractLegacyText(args != null && args.length >= 1 ? args[0] : null);
                        if (text != null) {
                            sp.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(text)));
                        }
                        yield null;
                    }
                    case "spigot" -> createPlayerSpigot(sp);
                    case "setHealth" -> {
                        if (args != null && args.length == 1) sp.setHealth(((Number) args[0]).floatValue());
                        yield null;
                    }
                    case "sendMessage" -> {
                        if (args != null && args.length >= 1) {
                            if (args[0] instanceof String[] arr) {
                                for (String line : arr) {
                                    if (line != null) sp.sendSystemMessage(Component.literal(line));
                                }
                            } else {
                                String msg = extractLegacyText(args[0]);
                                if (msg != null) sp.sendSystemMessage(Component.literal(msg));
                            }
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
        NMS_PLAYER_CACHE.remove(uuid);
        CLIENT_OBJECTIVES.remove(uuid);
        Scoreboard prev = PLAYER_BOARDS.remove(uuid);
        if (prev != null) {
            BoardState st = BOARD_STATES.get(prev);
            if (st != null) st.viewers.remove(uuid);
        }
    }

    private static String extractLegacyText(Object obj) {
        if (obj == null) return null;
        if (obj instanceof String s) return s;
        if (obj instanceof net.kyori.adventure.text.Component c) {
            return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().serialize(c);
        }
        if (obj instanceof net.md_5.bungee.api.chat.BaseComponent bc) {
            return bc.toLegacyText();
        }
        if (obj instanceof net.md_5.bungee.api.chat.BaseComponent[] arr) {
            return net.md_5.bungee.api.chat.BaseComponent.toLegacyText(arr);
        }
        return String.valueOf(obj);
    }

    @SuppressWarnings("deprecation")
    private static Player.Spigot createPlayerSpigot(ServerPlayer sp) {
        return new Player.Spigot() {
            @Override
            public void sendMessage(net.md_5.bungee.api.ChatMessageType position, net.md_5.bungee.api.chat.BaseComponent... components) {
                String text = net.md_5.bungee.api.chat.BaseComponent.toLegacyText(components);
                if (position == net.md_5.bungee.api.ChatMessageType.ACTION_BAR) {
                    sp.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(text)));
                } else {
                    sp.sendSystemMessage(Component.literal(text));
                }
            }

            @Override
            public void sendMessage(net.md_5.bungee.api.ChatMessageType position, net.md_5.bungee.api.chat.BaseComponent component) {
                sendMessage(position, new net.md_5.bungee.api.chat.BaseComponent[]{component});
            }

            @Override
            public void sendMessage(net.md_5.bungee.api.chat.BaseComponent... components) {
                sp.sendSystemMessage(Component.literal(net.md_5.bungee.api.chat.BaseComponent.toLegacyText(components)));
            }

            @Override
            public void sendMessage(net.md_5.bungee.api.chat.BaseComponent component) {
                sp.sendSystemMessage(Component.literal(component != null ? component.toLegacyText() : ""));
            }
        };
    }

    public static org.bukkit.damage.DamageSource defaultDamageSource() {
        return defaultDamageSource(org.bukkit.damage.DamageType.GENERIC);
    }

    public static org.bukkit.damage.DamageSource defaultDamageSource(org.bukkit.damage.DamageType dt) {
        org.bukkit.damage.DamageType resolved = dt != null ? dt : org.bukkit.damage.DamageType.GENERIC;
        return (org.bukkit.damage.DamageSource) Proxy.newProxyInstance(
                org.bukkit.damage.DamageSource.class.getClassLoader(),
                new Class<?>[]{org.bukkit.damage.DamageSource.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getDamageType" -> resolved;
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    @SuppressWarnings("unchecked")
    private static Entity wrapSpawnedEntity(Class<?> clazz, Location loc) {
        Class<?> iface = (clazz != null && clazz.isInterface() && Entity.class.isAssignableFrom(clazz))
                ? clazz : Entity.class;
        UUID uid = UUID.randomUUID();
        AtomicReference<Location> currentLoc = new AtomicReference<>(loc);
        AtomicReference<Boolean> valid = new AtomicReference<>(true);
        return (Entity) Proxy.newProxyInstance(
                iface.getClassLoader(),
                new Class<?>[]{iface},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> uid;
                    case "getServer" -> Bukkit.getServer();
                    case "getLocation" -> currentLoc.get();
                    case "getWorld" -> currentLoc.get().getWorld();
                    case "teleport" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Location l) currentLoc.set(l);
                        yield true;
                    }
                    case "isValid" -> valid.get();
                    case "isDead" -> !valid.get();
                    case "remove" -> { valid.set(false); yield null; }
                    case "getPassengers" -> new ArrayList<Entity>();
                    case "getPersistentDataContainer" -> HybridMetaAndData.getPlayerPdc(uid);
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> uid.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static Entity wrapEntity(net.minecraft.world.entity.Entity e) {
        return wrapEntity(e, null);
    }

    public static Entity wrapEntity(net.minecraft.world.entity.Entity e, Class<?> extraIface) {
        if (e == null) return null;
        if (e instanceof ServerPlayer sp) return wrapPlayer(sp);
        Class<?> iface;
        if (extraIface != null && extraIface.isInterface() && Entity.class.isAssignableFrom(extraIface)) {
            iface = extraIface;
        } else if (e instanceof Mob) {
            iface = org.bukkit.entity.Mob.class;
        } else if (e instanceof LivingEntity) {
            iface = org.bukkit.entity.LivingEntity.class;
        } else {
            iface = Entity.class;
        }
        return (Entity) Proxy.newProxyInstance(
                iface.getClassLoader(),
                new Class<?>[]{iface},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> e.getUUID();
                    case "getServer" -> Bukkit.getServer();
                    case "getEntityId" -> e.getId();
                    case "getName" -> e.getName().getString();
                    case "getCustomName" -> e.getCustomName() != null ? e.getCustomName().getString() : null;
                    case "setCustomName" -> {
                        if (args != null && args.length == 1) {
                            e.setCustomName(args[0] instanceof String s ? Component.literal(s) : null);
                        }
                        yield null;
                    }
                    case "setCustomNameVisible" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Boolean b) e.setCustomNameVisible(b);
                        yield null;
                    }
                    case "isCustomNameVisible" -> e.isCustomNameVisible();
                    case "getWorld" -> e.level() instanceof ServerLevel sl ? wrapWorld(sl) : null;
                    case "getLocation" -> new Location(
                            e.level() instanceof ServerLevel sl ? wrapWorld(sl) : null,
                            e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot());
                    case "teleport" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Location l) {
                            e.setPos(l.getX(), l.getY(), l.getZ());
                            yield true;
                        }
                        yield false;
                    }
                    case "getVelocity" -> new Vector(e.getDeltaMovement().x, e.getDeltaMovement().y, e.getDeltaMovement().z);
                    case "setVelocity" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Vector v) {
                            e.setDeltaMovement(v.getX(), v.getY(), v.getZ());
                        }
                        yield null;
                    }
                    case "isDead" -> !e.isAlive();
                    case "isValid" -> e.isAlive() && !e.isRemoved();
                    case "remove" -> { e.discard(); yield null; }
                    case "getHealth" -> e instanceof LivingEntity le ? (double) le.getHealth() : 0.0;
                    case "getMaxHealth" -> e instanceof LivingEntity le ? (double) le.getMaxHealth() : 0.0;
                    case "setHealth" -> {
                        if (e instanceof LivingEntity le && args != null && args.length == 1 && args[0] instanceof Number n) {
                            le.setHealth(n.floatValue());
                        }
                        yield null;
                    }
                    case "getAttribute" -> wrapAttributeInstance(args != null && args.length == 1 && args[0] instanceof Attribute a ? a : null);
                    case "setAI", "setAware" -> {
                        if (e instanceof Mob m && args != null && args.length == 1 && args[0] instanceof Boolean b) {
                            m.setNoAi(!b);
                        }
                        yield null;
                    }
                    case "setPersistenceRequired", "setRemoveWhenFarAway" -> {
                        if (e instanceof Mob m && args != null && args.length == 1 && args[0] instanceof Boolean b) {
                            if ("setPersistenceRequired".equals(method.getName()) ? b : !b) m.setPersistenceRequired();
                        }
                        yield null;
                    }
                    case "getPassengers" -> new ArrayList<Entity>();
                    case "getPersistentDataContainer" -> HybridMetaAndData.getPlayerPdc(e.getUUID());
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> e.getUUID().hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Entity spawnEntityByClass(ServerLevel level, Location loc, Class<?> clazz) {
        if (clazz != null) {
            for (EntityType et : EntityType.values()) {
                if (et.getEntityClass() != null && et.getEntityClass().equals(clazz)) {
                    return spawnRealEntity(level, loc, et, clazz);
                }
            }
        }
        return wrapSpawnedEntity(clazz, loc);
    }

    private static Entity spawnRealEntity(ServerLevel level, Location loc, EntityType et, Class<?> clazz) {
        try {
            String keyPath = et.getKey().getKey();
            var mcType = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace(keyPath));
            if (mcType != null) {
                net.minecraft.world.entity.Entity spawned = mcType.create(level, EntitySpawnReason.COMMAND);
                if (spawned != null) {
                    spawned.setPos(loc.getX(), loc.getY(), loc.getZ());
                    spawned.setYRot(loc.getYaw());
                    spawned.setXRot(loc.getPitch());
                    level.addFreshEntity(spawned);
                    return wrapEntity(spawned, clazz);
                }
            }
        } catch (Throwable ignored) {}
        return wrapSpawnedEntity(clazz, loc);
    }

    private static AttributeInstance wrapAttributeInstance(Attribute attr) {
        AtomicReference<Double> base = new AtomicReference<>(20.0);
        return (AttributeInstance) Proxy.newProxyInstance(
                AttributeInstance.class.getClassLoader(),
                new Class<?>[]{AttributeInstance.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getAttribute" -> attr;
                    case "getValue", "getBaseValue", "getDefaultValue" -> base.get();
                    case "setBaseValue" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) base.set(n.doubleValue());
                        yield null;
                    }
                    case "getModifiers" -> new ArrayList<>();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static InventoryView wrapInventoryView(Player player, Inventory top, String title) {
        return (InventoryView) Proxy.newProxyInstance(
                InventoryView.class.getClassLoader(),
                new Class<?>[]{InventoryView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getTopInventory" -> top;
                    case "getBottomInventory" -> player.getInventory();
                    case "getPlayer" -> player;
                    case "getTitle", "getOriginalTitle" -> title != null ? title : "Menu";
                    case "getItem" -> {
                        int rawSlot = args != null && args.length == 1 && args[0] instanceof Number n ? n.intValue() : -1;
                        if (rawSlot >= 0 && rawSlot < top.getSize()) yield top.getItem(rawSlot);
                        int bottomSlot = rawSlot - top.getSize();
                        if (bottomSlot >= 0 && bottomSlot < player.getInventory().getSize()) yield player.getInventory().getItem(bottomSlot);
                        yield null;
                    }
                    case "setItem" -> {
                        if (args != null && args.length == 2 && args[0] instanceof Number n) {
                            int rawSlot = n.intValue();
                            ItemStack item = args[1] instanceof ItemStack is ? is : null;
                            if (rawSlot >= 0 && rawSlot < top.getSize()) top.setItem(rawSlot, item);
                            else if (rawSlot - top.getSize() >= 0 && rawSlot - top.getSize() < player.getInventory().getSize()) {
                                player.getInventory().setItem(rawSlot - top.getSize(), item);
                            }
                        }
                        yield null;
                    }
                    case "getInventory" -> {
                        int rawSlot = args != null && args.length == 1 && args[0] instanceof Number n ? n.intValue() : -1;
                        if (rawSlot >= 0 && rawSlot < top.getSize()) yield top;
                        if (rawSlot >= top.getSize()) yield player.getInventory();
                        yield null;
                    }
                    case "convertSlot" -> {
                        int rawSlot = args != null && args.length == 1 && args[0] instanceof Number n ? n.intValue() : -1;
                        yield rawSlot < top.getSize() ? rawSlot : rawSlot - top.getSize();
                    }
                    case "getSlotType" -> InventoryType.SlotType.CONTAINER;
                    case "close" -> { player.closeInventory(); yield null; }
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static ConsoleCommandSender createConsoleSender(MinecraftServer server) {
        return (ConsoleCommandSender) Proxy.newProxyInstance(
                ConsoleCommandSender.class.getClassLoader(),
                new Class<?>[]{ConsoleCommandSender.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> "CONSOLE";
                    case "getServer" -> Bukkit.getServer();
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
                    case "processClass" -> {
                        byte[] raw = args != null && args.length >= 3 && args[2] instanceof byte[] b ? b : null;
                        yield raw != null ? rewriteLegacyPluginClass(raw) : null;
                    }
                    case "isSupportedApiVersion" -> true;
                    case "fromLegacy" -> {
                        if (args != null && args.length >= 1) {
                            if (args[0] instanceof Material m) {
                                String clean = m.name().startsWith("LEGACY_") ? m.name().substring(7) : m.name();
                                Material matched = Material.matchMaterial(clean);
                                yield matched != null ? matched : Material.STONE;
                            }
                            if (args[0] instanceof org.bukkit.material.MaterialData md) {
                                Material m = md.getItemType();
                                if (m == null) yield Material.STONE;
                                String clean = m.name().startsWith("LEGACY_") ? m.name().substring(7) : m.name();
                                Material matched = Material.matchMaterial(clean);
                                yield matched != null ? matched : Material.STONE;
                            }
                            if (args[0] instanceof org.bukkit.block.data.BlockData bd) {
                                yield bd.getMaterial();
                            }
                        }
                        yield Material.STONE;
                    }
                    case "toLegacy" -> args != null && args.length >= 1 && args[0] instanceof Material m ? m : Material.STONE;
                    case "serializeItem", "serializeStack" -> new HashMap<String, Object>();
                    case "deserializeItem", "deserializeStack" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof Map<?, ?> map) {
                            Object rawType = map.get("id") != null ? map.get("id") : map.get("type");
                            String typeStr = rawType != null ? String.valueOf(rawType) : "STONE";
                            if (typeStr.startsWith("minecraft:")) typeStr = typeStr.substring(10);
                            Material m = Material.matchMaterial(typeStr);
                            int amount = 1;
                            Object rawAmt = map.get("count") != null ? map.get("count") : map.get("amount");
                            if (rawAmt instanceof Number num) amount = Math.max(1, num.intValue());
                            yield new ItemStack(m != null ? m : Material.STONE, amount);
                        }
                        yield new ItemStack(Material.STONE);
                    }
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    public static org.bukkit.Sound soundValueOf(String name) {
        if (name == null || name.isBlank()) return org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
        String key = name.trim().toLowerCase().replace('.', '_');
        org.bukkit.Sound s = org.bukkit.Registry.SOUNDS.get(org.bukkit.NamespacedKey.minecraft(key));
        return s != null ? s : org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP;
    }

    private static byte[] rewriteLegacyPluginClass(byte[] raw) {
        try {
            ClassReader cr = new ClassReader(raw);
            ClassWriter cw = new ClassWriter(cr, 0);
            final boolean[] modified = {false};
            cr.accept(new ClassVisitor(Opcodes.ASM9, cw) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
                    return new MethodVisitor(Opcodes.ASM9, mv) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isInterface) {
                            if (opcode == Opcodes.INVOKESTATIC
                                    && "org/bukkit/Sound".equals(owner)
                                    && "valueOf".equals(mName)
                                    && "(Ljava/lang/String;)Lorg/bukkit/Sound;".equals(mDesc)) {
                                modified[0] = true;
                                super.visitMethodInsn(
                                        Opcodes.INVOKESTATIC,
                                        "com/aetheris/hybrid/bukkit/HybridWrappers",
                                        "soundValueOf",
                                        "(Ljava/lang/String;)Lorg/bukkit/Sound;",
                                        false
                                );
                                return;
                            }
                            super.visitMethodInsn(opcode, owner, mName, mDesc, isInterface);
                        }
                    };
                }
            }, 0);
            return modified[0] ? cw.toByteArray() : raw;
        } catch (Throwable ignored) {
            return raw;
        }
    }

    private static final Map<UUID, Scoreboard> PLAYER_BOARDS = new ConcurrentHashMap<>();
    private static final Map<Scoreboard, BoardState> BOARD_STATES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final Scoreboard MAIN_SCOREBOARD = createScoreboard(true);

    private static final Map<UUID, Set<String>> CLIENT_OBJECTIVES = new ConcurrentHashMap<>();

    private static void sendObjectiveAdd(ServerPlayer sp, net.minecraft.world.scores.Objective obj) {
        if (sp == null || sp.hasDisconnected() || obj == null) return;
        Set<String> known = CLIENT_OBJECTIVES.computeIfAbsent(sp.getUUID(), k -> ConcurrentHashMap.newKeySet());
        boolean existsInMainBoard = mcServerRef != null && mcServerRef.getScoreboard().getObjective(obj.getName()) != null;
        boolean addedNew = known.add(obj.getName());
        int method = (addedNew && !existsInMainBoard)
                ? ClientboundSetObjectivePacket.METHOD_ADD
                : ClientboundSetObjectivePacket.METHOD_CHANGE;
        sp.connection.send(new ClientboundSetObjectivePacket(obj, method));
    }

    private static void sendObjectiveRemove(ServerPlayer sp, net.minecraft.world.scores.Objective obj) {
        if (sp == null || sp.hasDisconnected() || obj == null) return;
        Set<String> known = CLIENT_OBJECTIVES.get(sp.getUUID());
        if (known != null && known.remove(obj.getName())) {
            sp.connection.send(new ClientboundSetObjectivePacket(obj, ClientboundSetObjectivePacket.METHOD_REMOVE));
        }
    }

    private static final class BoardState {
        final boolean isMain;
        final net.minecraft.world.scores.Scoreboard localBoard = new net.minecraft.world.scores.Scoreboard();
        final Set<UUID> viewers = ConcurrentHashMap.newKeySet();
        final Map<String, Map<String, Integer>> cachedScores = new ConcurrentHashMap<>();
        final Map<String, DisplaySlot> cachedDisplaySlots = new ConcurrentHashMap<>();

        BoardState(boolean isMain) {
            this.isMain = isMain;
        }

        net.minecraft.world.scores.Scoreboard mcBoard() {
            return isMain && mcServerRef != null ? mcServerRef.getScoreboard() : localBoard;
        }

        void sendToViewers(net.minecraft.network.protocol.Packet<?> pkt) {
            if (isMain || pkt == null) return;
            for (UUID uid : viewers) {
                ServerPlayer sp = NMS_PLAYER_CACHE.get(uid);
                if (sp != null && !sp.hasDisconnected()) {
                    sp.connection.send(pkt);
                }
            }
        }

        void sendObjectiveAddToViewers(net.minecraft.world.scores.Objective obj) {
            if (isMain || obj == null) return;
            for (UUID uid : viewers) {
                sendObjectiveAdd(NMS_PLAYER_CACHE.get(uid), obj);
            }
        }

        void sendObjectiveRemoveToViewers(net.minecraft.world.scores.Objective obj) {
            if (isMain || obj == null) return;
            for (UUID uid : viewers) {
                sendObjectiveRemove(NMS_PLAYER_CACHE.get(uid), obj);
            }
        }
    }

    private static net.minecraft.world.scores.DisplaySlot toMcDisplaySlot(DisplaySlot ds) {
        return switch (ds) {
            case SIDEBAR -> net.minecraft.world.scores.DisplaySlot.SIDEBAR;
            case BELOW_NAME -> net.minecraft.world.scores.DisplaySlot.BELOW_NAME;
            case PLAYER_LIST -> net.minecraft.world.scores.DisplaySlot.LIST;
            default -> net.minecraft.world.scores.DisplaySlot.SIDEBAR;
        };
    }

    private static void assignPlayerScoreboard(ServerPlayer sp, Scoreboard newBoard) {
        UUID uid = sp.getUUID();
        Scoreboard prev = PLAYER_BOARDS.put(uid, newBoard);
        if (prev != null && prev != newBoard) {
            BoardState prevState = BOARD_STATES.get(prev);
            if (prevState != null) {
                prevState.viewers.remove(uid);
                if (!prevState.isMain) {
                    for (var obj : prevState.localBoard.getObjectives()) {
                        sendObjectiveRemove(sp, obj);
                    }
                }
            }
        }
        BoardState state = BOARD_STATES.get(newBoard);
        if (state != null && !state.isMain) {
            state.viewers.add(uid);
            for (var obj : state.localBoard.getObjectives()) {
                sendObjectiveAdd(sp, obj);
                DisplaySlot ds = state.cachedDisplaySlots.get(obj.getName());
                if (ds != null) {
                    sp.connection.send(new ClientboundSetDisplayObjectivePacket(toMcDisplaySlot(ds), obj));
                }
                Map<String, Integer> map = state.cachedScores.get(obj.getName());
                if (map != null) {
                    map.forEach((entry, val) -> sp.connection.send(new ClientboundSetScorePacket(
                            entry, obj.getName(), val, java.util.Optional.empty(), java.util.Optional.empty())));
                }
            }
        }
    }

    public static ScoreboardManager createScoreboardManager() {
        return (ScoreboardManager) Proxy.newProxyInstance(
                ScoreboardManager.class.getClassLoader(),
                new Class<?>[]{ScoreboardManager.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getMainScoreboard" -> MAIN_SCOREBOARD;
                    case "getNewScoreboard" -> createScoreboard(false);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Scoreboard createScoreboard(boolean isMain) {
        BoardState state = new BoardState(isMain);
        Map<String, Objective> objectives = new ConcurrentHashMap<>();
        Map<String, Team> teams = new ConcurrentHashMap<>();
        Scoreboard sb = (Scoreboard) Proxy.newProxyInstance(
                Scoreboard.class.getClassLoader(),
                new Class<?>[]{Scoreboard.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "registerNewObjective" -> {
                        String name = args != null && args.length >= 1 && args[0] instanceof String s ? s : "obj";
                        String display = args != null && args.length >= 3 && args[2] instanceof String s ? s : name;
                        yield objectives.computeIfAbsent(name, n -> createObjective(state, n, display));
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
                    case "resetScores" -> {
                        if (args != null && args.length == 1) {
                            String entry = args[0] instanceof OfflinePlayer op ? String.valueOf(op.getName()) : String.valueOf(args[0]);
                            try {
                                state.mcBoard().resetAllPlayerScores(net.minecraft.world.scores.ScoreHolder.forNameOnly(entry));
                                state.cachedScores.forEach((objName, map) -> {
                                    if (map.remove(entry) != null) {
                                        state.sendToViewers(new ClientboundResetScorePacket(entry, objName));
                                    }
                                });
                            } catch (Throwable ignored) {}
                        }
                        yield null;
                    }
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
        BOARD_STATES.put(sb, state);
        return sb;
    }

    private static Objective createObjective(BoardState state, String name, String initialDisplayName) {
        Map<String, Score> scores = new ConcurrentHashMap<>();
        AtomicReference<String> displayName = new AtomicReference<>(initialDisplayName);
        AtomicReference<DisplaySlot> displaySlot = new AtomicReference<>(null);
        try {
            var sb = state.mcBoard();
            if (sb.getObjective(name) == null) {
                var mcObj = sb.addObjective(name, net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY,
                        Component.literal(initialDisplayName != null ? initialDisplayName : name),
                        net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER,
                        true, null);
                state.sendObjectiveAddToViewers(mcObj);
            }
        } catch (Throwable ignored) {}
        return (Objective) Proxy.newProxyInstance(
                Objective.class.getClassLoader(),
                new Class<?>[]{Objective.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getDisplayName" -> displayName.get();
                    case "setDisplayName" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String s) {
                            displayName.set(s);
                            try {
                                var obj = state.mcBoard().getObjective(name);
                                if (obj != null) {
                                    obj.setDisplayName(Component.literal(s));
                                    state.sendToViewers(new ClientboundSetObjectivePacket(obj, ClientboundSetObjectivePacket.METHOD_CHANGE));
                                }
                            } catch (Throwable ignored) {}
                        }
                        yield null;
                    }
                    case "getDisplaySlot" -> displaySlot.get();
                    case "setDisplaySlot" -> {
                        DisplaySlot ds = args != null && args.length == 1 && args[0] instanceof DisplaySlot d ? d : null;
                        displaySlot.set(ds);
                        if (ds != null) state.cachedDisplaySlots.put(name, ds);
                        else state.cachedDisplaySlots.remove(name);
                        try {
                            var sb = state.mcBoard();
                            var obj = sb.getObjective(name);
                            if (ds != null && obj != null) {
                                var mcSlot = toMcDisplaySlot(ds);
                                sb.setDisplayObjective(mcSlot, obj);
                                state.sendToViewers(new ClientboundSetDisplayObjectivePacket(mcSlot, obj));
                            }
                        } catch (Throwable ignored) {}
                        yield null;
                    }
                    case "getScore" -> {
                        String entry = args != null && args.length == 1
                                ? (args[0] instanceof OfflinePlayer op ? String.valueOf(op.getName()) : String.valueOf(args[0]))
                                : "";
                        yield scores.computeIfAbsent(entry, e -> createScore(state, name, e));
                    }
                    case "unregister" -> {
                        try {
                            var sb = state.mcBoard();
                            var obj = sb.getObjective(name);
                            if (obj != null) {
                                state.sendObjectiveRemoveToViewers(obj);
                                sb.removeObjective(obj);
                                state.cachedScores.remove(name);
                                state.cachedDisplaySlots.remove(name);
                            }
                        } catch (Throwable ignored) {}
                        yield null;
                    }
                    case "isModifiable" -> true;
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> name.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Score createScore(BoardState state, String objectiveName, String entry) {
        AtomicInteger value = new AtomicInteger(0);
        return (Score) Proxy.newProxyInstance(
                Score.class.getClassLoader(),
                new Class<?>[]{Score.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getEntry" -> entry;
                    case "getScore" -> value.get();
                    case "setScore" -> {
                        if (args != null && args.length == 1 && args[0] instanceof Number n) {
                            int v = n.intValue();
                            value.set(v);
                            state.cachedScores.computeIfAbsent(objectiveName, k -> new ConcurrentHashMap<>()).put(entry, v);
                            try {
                                var sb = state.mcBoard();
                                var obj = sb.getObjective(objectiveName);
                                if (obj != null) {
                                    sb.getOrCreatePlayerScore(net.minecraft.world.scores.ScoreHolder.forNameOnly(entry), obj).set(v);
                                    state.sendToViewers(new ClientboundSetScorePacket(
                                            entry, objectiveName, v, java.util.Optional.empty(), java.util.Optional.empty()));
                                }
                            } catch (Throwable ignored) {}
                        }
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

    public static ItemStack toBukkitItem(net.minecraft.world.item.ItemStack nms) {
        if (nms == null || nms.isEmpty()) return null;
        String path = BuiltInRegistries.ITEM.getKey(nms.getItem()).getPath();
        Material mat = Material.matchMaterial(path);
        if (mat == null) mat = Material.STONE;
        return new ItemStack(mat, Math.max(1, nms.getCount()));
    }

    private static net.minecraft.world.item.ItemStack toNmsItem(ItemStack bukkit) {
        if (bukkit == null || bukkit.getType() == Material.AIR) return net.minecraft.world.item.ItemStack.EMPTY;
        var item = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(bukkit.getType().name().toLowerCase()));
        net.minecraft.world.item.ItemStack nms = new net.minecraft.world.item.ItemStack(item, Math.max(1, bukkit.getAmount()));
        if (bukkit.hasItemMeta()) {
            var meta = bukkit.getItemMeta();
            if (meta != null && meta.hasDisplayName()) {
                nms.set(DataComponents.CUSTOM_NAME, Component.literal(meta.getDisplayName()));
            }
        }
        return nms;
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

    private static io.papermc.paper.threadedregions.scheduler.EntityScheduler wrapEntityScheduler() {
        return (io.papermc.paper.threadedregions.scheduler.EntityScheduler) Proxy.newProxyInstance(
                io.papermc.paper.threadedregions.scheduler.EntityScheduler.class.getClassLoader(),
                new Class<?>[]{io.papermc.paper.threadedregions.scheduler.EntityScheduler.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    if ("execute".equals(m) && args != null && args.length >= 4 && args[0] instanceof Plugin plugin && args[1] instanceof Runnable run) {
                        long delay = args[3] instanceof Number n ? Math.max(0L, n.longValue()) : 0L;
                        if (delay <= 0L) Bukkit.getScheduler().runTask(plugin, run);
                        else Bukkit.getScheduler().runTaskLater(plugin, run, delay);
                        return true;
                    }
                    if (("run".equals(m) || "runDelayed".equals(m) || "runAtFixedRate".equals(m))
                            && args != null && args.length >= 2 && args[0] instanceof Plugin plugin) {
                        @SuppressWarnings("unchecked")
                        java.util.function.Consumer<io.papermc.paper.threadedregions.scheduler.ScheduledTask> consumer =
                                (java.util.function.Consumer<io.papermc.paper.threadedregions.scheduler.ScheduledTask>) args[1];
                        final org.bukkit.scheduler.BukkitTask[] holder = new org.bukkit.scheduler.BukkitTask[1];
                        final boolean repeating = "runAtFixedRate".equals(m);
                        io.papermc.paper.threadedregions.scheduler.ScheduledTask st =
                                (io.papermc.paper.threadedregions.scheduler.ScheduledTask) Proxy.newProxyInstance(
                                        io.papermc.paper.threadedregions.scheduler.ScheduledTask.class.getClassLoader(),
                                        new Class<?>[]{io.papermc.paper.threadedregions.scheduler.ScheduledTask.class},
                                        (tp, tm, ta) -> switch (tm.getName()) {
                                            case "getOwningPlugin" -> plugin;
                                            case "isRepeatingTask" -> repeating;
                                            case "isCancelled" -> holder[0] != null && holder[0].isCancelled();
                                            case "cancel" -> {
                                                if (holder[0] != null) holder[0].cancel();
                                                yield io.papermc.paper.threadedregions.scheduler.ScheduledTask.CancelledState.CANCELLED_BY_CALLER;
                                            }
                                            case "getExecutionState" -> (holder[0] != null && holder[0].isCancelled())
                                                    ? io.papermc.paper.threadedregions.scheduler.ScheduledTask.ExecutionState.CANCELLED
                                                    : io.papermc.paper.threadedregions.scheduler.ScheduledTask.ExecutionState.IDLE;
                                            default -> defaultReturn(tm.getReturnType());
                                        }
                                );
                        Runnable runner = () -> { if (consumer != null) consumer.accept(st); };
                        if ("run".equals(m)) {
                            holder[0] = Bukkit.getScheduler().runTask(plugin, runner);
                        } else if ("runDelayed".equals(m)) {
                            long delay = args.length >= 4 && args[3] instanceof Number n ? Math.max(1L, n.longValue()) : 1L;
                            holder[0] = Bukkit.getScheduler().runTaskLater(plugin, runner, delay);
                        } else {
                            long delay = args.length >= 4 && args[3] instanceof Number n ? Math.max(1L, n.longValue()) : 1L;
                            long period = args.length >= 5 && args[4] instanceof Number n ? Math.max(1L, n.longValue()) : 1L;
                            holder[0] = Bukkit.getScheduler().runTaskTimer(plugin, runner, delay, period);
                        }
                        return st;
                    }
                    return defaultReturn(method.getReturnType());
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
