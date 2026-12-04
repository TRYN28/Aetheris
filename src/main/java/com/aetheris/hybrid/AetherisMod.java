package com.aetheris.hybrid;

import com.aetheris.hybrid.bukkit.HybridServer;
import com.aetheris.hybrid.bukkit.HybridWrappers;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.slf4j.Logger;

import java.io.File;
import java.util.HashSet;

@Mod(AetherisMod.MODID)
public final class AetherisMod {

    public static final String MODID = "aetheris";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static HybridServer hybridServer;

    public AetherisMod(FMLJavaModLoadingContext context) {
        ServerStartingEvent.BUS.addListener(this::onServerStarting);
        ServerStoppingEvent.BUS.addListener(this::onServerStopping);
        TickEvent.ServerTickEvent.Post.BUS.addListener(this::onServerTick);
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(this::onPlayerJoin);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(this::onPlayerQuit);
        ServerChatEvent.BUS.addListener(this::onServerChat);
        BlockEvent.BreakEvent.BUS.addListener(this::onBlockBreak);
        RegisterCommandsEvent.BUS.addListener(this::onRegisterCommands);
    }

    private void onServerStarting(ServerStartingEvent event) {
        LOGGER.info("[Aetheris] Iniciando servidor hibrido Forge 26.3 + Bukkit/Paper...");
        hybridServer = new HybridServer(event.getServer());
        hybridServer.loadAndEnablePlugins(new File("plugins"));
    }

    private void onServerStopping(ServerStoppingEvent event) {
        if (hybridServer != null) {
            hybridServer.disableAllPlugins();
        }
    }

    private void onServerTick(TickEvent.ServerTickEvent.Post event) {
        if (hybridServer != null) {
            hybridServer.getScheduler().tick();
        }
    }

    @SuppressWarnings("removal")
    private void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            var bp = HybridWrappers.wrapPlayer(sp);
            hybridServer.getPluginManager().callEvent(new PlayerJoinEvent(bp, ""));
        }
    }

    @SuppressWarnings("removal")
    private void onPlayerQuit(PlayerEvent.PlayerLoggedOutEvent event) {
        if (hybridServer != null && event.getEntity() instanceof ServerPlayer sp) {
            var bp = HybridWrappers.wrapPlayer(sp);
            hybridServer.getPluginManager().callEvent(new PlayerQuitEvent(bp, ""));
            HybridWrappers.evictPlayer(sp.getUUID());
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

    private void onRegisterCommands(RegisterCommandsEvent event) {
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
