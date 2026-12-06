package com.aetheris.hybrid;

import com.aetheris.hybrid.bukkit.AetherisSkinService;
import com.aetheris.hybrid.bukkit.HybridServer;
import com.aetheris.hybrid.bukkit.HybridWrappers;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.CommandEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.slf4j.Logger;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod(AetherisMod.MODID)
public final class AetherisMod {

    public static final String MODID = "aetheris";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, Location> LAST_LOCATIONS = new ConcurrentHashMap<>();
    private static net.minecraft.server.MinecraftServer mcServer;
    private static HybridServer hybridServer;

    public AetherisMod(FMLJavaModLoadingContext context) {
        ServerStartingEvent.BUS.addListener(this::onServerStarting);
        ServerStoppingEvent.BUS.addListener(this::onServerStopping);
        TickEvent.ServerTickEvent.Post.BUS.addListener(this::onServerTick);
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(this::onPlayerJoin);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(this::onPlayerQuit);
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(this::onPlayerRespawn);
        ServerChatEvent.BUS.addListener(this::onServerChat);
        BlockEvent.BreakEvent.BUS.addListener(this::onBlockBreak);
        BlockEvent.EntityPlaceEvent.BUS.addListener(this::onBlockPlace);
        PlayerInteractEvent.RightClickBlock.BUS.addListener(this::onRightClickBlock);
        PlayerInteractEvent.RightClickItem.BUS.addListener(this::onRightClickItem);
        LivingDamageEvent.BUS.addListener(this::onLivingDamage);
        LivingDeathEvent.BUS.addListener(this::onLivingDeath);
        CommandEvent.BUS.addListener(this::onCommand);
        RegisterCommandsEvent.BUS.addListener(this::onRegisterCommands);
    }

    private void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("[Aetheris] Iniciando servidor hibrido Forge 26.3 + Bukkit/Paper...");
        AetherisSkinService.initNotice();
        mcServer = event.getServer();
        hybridServer = new HybridServer(mcServer);
        hybridServer.loadAndEnablePlugins(new File("plugins"));
    }

    private void onServerStopping(ServerStoppingEvent event) {
        if (hybridServer != null) {
            hybridServer.disableAllPlugins();
        }
    }

    private void onServerTick(TickEvent.ServerTickEvent.Post event) {
        if (hybridServer != null && mcServer != null) {
            hybridServer.getScheduler().tick();
            for (ServerPlayer sp : mcServer.getPlayerList().getPlayers()) {
                Player bp = HybridWrappers.wrapPlayer(sp);
                Location cur = bp.getLocation();
                Location prev = LAST_LOCATIONS.get(sp.getUUID());
                if (prev == null) {
                    LAST_LOCATIONS.put(sp.getUUID(), cur);
                } else if (prev.getBlockX() != cur.getBlockX() || prev.getBlockY() != cur.getBlockY() || prev.getBlockZ() != cur.getBlockZ()) {
                    PlayerMoveEvent pme = new PlayerMoveEvent(bp, prev, cur);
                    hybridServer.getPluginManager().callEvent(pme);
                    if (pme.isCancelled()) {
                        sp.teleportTo(prev.getX(), prev.getY(), prev.getZ());
                    } else {
                        LAST_LOCATIONS.put(sp.getUUID(), cur);
                    }
                }
            }
        }
    }

    @SuppressWarnings("removal")
    private void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            AetherisSkinService.onPlayerJoin(mcServer != null ? mcServer : sp.level().getServer(), sp);
            var bp = HybridWrappers.wrapPlayer(sp);
            hybridServer.getPluginManager().callEvent(new PlayerJoinEvent(bp, ""));
        }
    }

    @SuppressWarnings("removal")
    private void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            var bp = HybridWrappers.wrapPlayer(sp);
            hybridServer.getPluginManager().callEvent(new PlayerQuitEvent(bp, ""));
            LAST_LOCATIONS.remove(sp.getUUID());
            HybridWrappers.evictPlayer(sp.getUUID());
        }
    }

    @SuppressWarnings("removal")
    private void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            Player bp = HybridWrappers.wrapPlayer(sp);
            hybridServer.getPluginManager().callEvent(new PlayerRespawnEvent(bp, bp.getLocation(), false));
        }
    }

    private boolean onServerChat(ServerChatEvent event) {
        if (hybridServer != null) {
            var bp = HybridWrappers.wrapPlayer(event.getPlayer());
            AsyncPlayerChatEvent chatEv = new AsyncPlayerChatEvent(false, bp, event.getRawText(),
                    new HashSet<>(hybridServer.getServerProxy().getOnlinePlayers()));
            hybridServer.getPluginManager().callEvent(chatEv);
            return chatEv.isCancelled();
        }
        return false;
    }

    private boolean onBlockBreak(BlockEvent.BreakEvent event) {
        if (hybridServer != null && event.getPlayer() instanceof ServerPlayer sp) {
            var bBlock = HybridWrappers.wrapBlock(sp.level(), event.getPos());
            BlockBreakEvent bbe = new BlockBreakEvent(bBlock, HybridWrappers.wrapPlayer(sp));
            hybridServer.getPluginManager().callEvent(bbe);
            return bbe.isCancelled();
        }
        return false;
    }

    private boolean onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            var block = HybridWrappers.wrapBlock(sp.level(), event.getPos());
            BlockPlaceEvent bpe = new BlockPlaceEvent(block, block.getState(), block,
                    HybridWrappers.wrapPlayer(sp).getInventory().getItemInMainHand(),
                    HybridWrappers.wrapPlayer(sp), true, EquipmentSlot.HAND);
            hybridServer.getPluginManager().callEvent(bpe);
            return bpe.isCancelled();
        }
        return false;
    }

    private boolean onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            Player bp = HybridWrappers.wrapPlayer(sp);
            var block = HybridWrappers.wrapBlock(sp.level(), event.getPos());
            var pie = new org.bukkit.event.player.PlayerInteractEvent(
                    bp, Action.RIGHT_CLICK_BLOCK, bp.getInventory().getItemInMainHand(),
                    block, BlockFace.UP, EquipmentSlot.HAND);
            hybridServer.getPluginManager().callEvent(pie);
            return pie.isCancelled();
        }
        return false;
    }

    private boolean onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            Player bp = HybridWrappers.wrapPlayer(sp);
            var pie = new org.bukkit.event.player.PlayerInteractEvent(
                    bp, Action.RIGHT_CLICK_AIR, bp.getInventory().getItemInMainHand(),
                    null, BlockFace.SELF, EquipmentSlot.HAND);
            hybridServer.getPluginManager().callEvent(pie);
            return pie.isCancelled();
        }
        return false;
    }

    @SuppressWarnings("removal")
    private boolean onLivingDamage(LivingDamageEvent event) {
        if (hybridServer == null || event.getEntity().level().isClientSide()) return false;
        var victim = HybridWrappers.wrapEntity(event.getEntity());
        var sourceEntity = event.getSource().getEntity();
        EntityDamageEvent ede = (sourceEntity != null)
                ? new EntityDamageByEntityEvent(HybridWrappers.wrapEntity(sourceEntity), victim,
                        EntityDamageEvent.DamageCause.ENTITY_ATTACK, (double) event.getAmount())
                : new EntityDamageEvent(victim, EntityDamageEvent.DamageCause.CUSTOM, (double) event.getAmount());
        hybridServer.getPluginManager().callEvent(ede);
        if (ede.isCancelled()) {
            return true;
        }
        event.setAmount((float) ede.getDamage());
        return false;
    }

    @SuppressWarnings("removal")
    private boolean onLivingDeath(LivingDeathEvent event) {
        if (hybridServer == null || event.getEntity().level().isClientSide()) return false;
        if (event.getEntity() instanceof ServerPlayer sp) {
            Player bp = HybridWrappers.wrapPlayer(sp);
            java.util.List<org.bukkit.inventory.ItemStack> drops = new ArrayList<>();
            var inv = sp.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                var nms = inv.getItem(i);
                if (!nms.isEmpty()) {
                    org.bukkit.inventory.ItemStack bi = HybridWrappers.toBukkitItem(nms);
                    if (bi != null) drops.add(bi);
                }
            }
            PlayerDeathEvent pde = new PlayerDeathEvent(bp, HybridWrappers.defaultDamageSource(), drops, sp.totalExperience, "");
            hybridServer.getPluginManager().callEvent(pde);
            if (!pde.getKeepInventory() && drops.isEmpty()) {
                inv.clearContent();
            }
            if (!pde.getKeepLevel() && pde.getDroppedExp() == 0) {
                sp.experienceLevel = 0;
                sp.experienceProgress = 0.0f;
                sp.totalExperience = 0;
            }
        } else if (HybridWrappers.wrapEntity(event.getEntity()) instanceof org.bukkit.entity.LivingEntity le) {
            EntityDeathEvent ede = new EntityDeathEvent(le, HybridWrappers.defaultDamageSource(), new ArrayList<>(), 0);
            hybridServer.getPluginManager().callEvent(ede);
        }
        return false;
    }

    private boolean onCommand(CommandEvent event) {
        if (hybridServer == null) return false;
        var source = event.getParseResults().getContext().getSource();
        if (source.getEntity() instanceof ServerPlayer sp) {
            String raw = "/" + event.getParseResults().getReader().getString();
            PlayerCommandPreprocessEvent pcpe = new PlayerCommandPreprocessEvent(HybridWrappers.wrapPlayer(sp), raw);
            hybridServer.getPluginManager().callEvent(pcpe);
            return pcpe.isCancelled();
        }
        return false;
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        AetherisSkinService.registerCommand(event.getDispatcher());
        event.getDispatcher().register(
                Commands.literal("bukkit")
                        .then(Commands.argument("cmd", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    if (hybridServer == null) return 0;
                                    String raw = StringArgumentType.getString(ctx, "cmd");
                                    var sender = ctx.getSource().getEntity() instanceof ServerPlayer sp
                                            ? HybridWrappers.wrapPlayer(sp)
                                            : hybridServer.getServerProxy().getConsoleSender();
                                    hybridServer.getCommandMap().dispatch(sender, raw);
                                    return 1;
                                }))
        );
    }
}
