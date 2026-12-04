package com.aetheris.hybrid.bukkit;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.Warning;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginLoadOrder;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.SimplePluginManager;
import org.bukkit.plugin.SimpleServicesManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.plugin.messaging.StandardMessenger;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scoreboard.ScoreboardManager;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class HybridServer {

    private final MinecraftServer mcServer;
    private final Logger logger = Logger.getLogger("Aetheris");
    private final HybridScheduler scheduler = new HybridScheduler();
    private final BukkitScheduler schedulerProxy = scheduler.asProxy();
    private final SimpleServicesManager servicesManager = new SimpleServicesManager();
    private final StandardMessenger messenger = new StandardMessenger();
    private final ScoreboardManager scoreboardManager = HybridWrappers.createScoreboardManager();
    private final ConsoleCommandSender consoleSender;
    private final Server serverProxy;
    private final SimpleCommandMap commandMap;
    private final AetherisPluginManager aetherisPluginManager;
    @SuppressWarnings("removal")
    private final SimplePluginManager pluginManager;
    private final Server.Spigot spigotProxy = new Server.Spigot() {
        @Override
        public YamlConfiguration getConfig() {
            return new YamlConfiguration();
        }
    };

    @SuppressWarnings("removal")
    public HybridServer(MinecraftServer mcServer) {
        this.mcServer = mcServer;
        this.consoleSender = HybridWrappers.createConsoleSender(mcServer);
        this.serverProxy = createServerProxy();
        ClassLoader prevCl = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(HybridServer.class.getClassLoader());
            Bukkit.setServer(this.serverProxy);
        } finally {
            Thread.currentThread().setContextClassLoader(prevCl);
        }

        this.commandMap = new SimpleCommandMap(this.serverProxy, new ConcurrentHashMap<>());
        this.aetherisPluginManager = new AetherisPluginManager(this.serverProxy, this.commandMap);
        this.pluginManager = new SimplePluginManager(this.serverProxy, this.commandMap);
        this.pluginManager.paperPluginManager = this.aetherisPluginManager;
    }

    public Server getServerProxy() { return serverProxy; }
    public PluginManager getPluginManager() { return pluginManager; }
    public SimpleCommandMap getCommandMap() { return commandMap; }
    public HybridScheduler getScheduler() { return scheduler; }

    public void loadAndEnablePlugins(File pluginsDir) {
        if (!pluginsDir.exists()) pluginsDir.mkdirs();
        ClassLoader prevCl = Thread.currentThread().getContextClassLoader();
        try {
            Thread.currentThread().setContextClassLoader(HybridServer.class.getClassLoader());
            pluginManager.registerInterface(JavaPluginLoader.class);
            Plugin[] loaded = pluginManager.loadPlugins(pluginsDir);
            for (Plugin p : loaded) {
                try {
                    p.onLoad();
                } catch (Throwable t) {
                    logger.warning("[Aetheris] Error en onLoad() de " + p.getName() + ": " + t.getMessage());
                }
            }
            enableByOrder(loaded, PluginLoadOrder.STARTUP);
            enableByOrder(loaded, PluginLoadOrder.POSTWORLD);
            logger.info("[Aetheris] Plugins Bukkit/Paper cargados: " + loaded.length);
        } finally {
            Thread.currentThread().setContextClassLoader(prevCl);
        }
    }

    private void enableByOrder(Plugin[] plugins, PluginLoadOrder order) {
        for (Plugin p : plugins) {
            if (!p.isEnabled() && p.getDescription().getLoad() == order) {
                try {
                    pluginManager.enablePlugin(p);
                } catch (Throwable t) {
                    logger.warning("[Aetheris] Error habilitando " + p.getName() + ": " + t.getMessage());
                }
            }
        }
    }

    public void disableAllPlugins() {
        scheduler.shutdown();
        if (pluginManager != null) pluginManager.disablePlugins();
    }

    @SuppressWarnings("deprecation")
    private Server createServerProxy() {
        return (Server) Proxy.newProxyInstance(
                Server.class.getClassLoader(),
                new Class<?>[]{Server.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> "Aetheris";
                    case "getVersion" -> "1.0.0-26.3";
                    case "getBukkitVersion" -> "26.3-R0.1-SNAPSHOT";
                    case "getMinecraftVersion" -> "26.3";
                    case "getLogger" -> logger;
                    case "getPluginManager" -> pluginManager;
                    case "getCommandMap" -> commandMap;
                    case "getPluginCommand" -> (args != null && args.length == 1 && args[0] instanceof String cmdName
                            && commandMap.getCommand(cmdName) instanceof PluginCommand pc) ? pc : null;
                    case "getScheduler" -> schedulerProxy;
                    case "getGlobalRegionScheduler" -> scheduler.asGlobalRegionSchedulerProxy();
                    case "getAsyncScheduler" -> scheduler.asAsyncSchedulerProxy();
                    case "getServicesManager" -> servicesManager;
                    case "getScoreboardManager" -> scoreboardManager;
                    case "getMessenger" -> messenger;
                    case "getConsoleSender" -> consoleSender;
                    case "getUnsafe" -> HybridWrappers.createUnsafeValues();
                    case "getWarningState" -> Warning.WarningState.DEFAULT;
                    case "spigot" -> spigotProxy;
                    case "isPrimaryThread" -> Thread.currentThread() == mcServer.getRunningThread();
                    case "getOnlinePlayers" -> mcServer.getPlayerList().getPlayers().stream()
                            .map(HybridWrappers::wrapPlayer).toList();
                    case "getPlayer" -> {
                        if (args != null && args.length == 1) {
                            if (args[0] instanceof String s) {
                                var sp = mcServer.getPlayerList().getPlayerByName(s);
                                yield sp != null ? HybridWrappers.wrapPlayer(sp) : null;
                            }
                            if (args[0] instanceof java.util.UUID u) {
                                var sp = mcServer.getPlayerList().getPlayer(u);
                                yield sp != null ? HybridWrappers.wrapPlayer(sp) : null;
                            }
                        }
                        yield null;
                    }
                    case "getWorlds" -> {
                        List<org.bukkit.World> list = new ArrayList<>();
                        for (ServerLevel sl : mcServer.getAllLevels()) {
                            list.add(HybridWrappers.wrapWorld(sl));
                        }
                        yield list;
                    }
                    case "getWorld" -> {
                        if (args != null && args.length == 1 && args[0] instanceof String name) {
                            for (ServerLevel sl : mcServer.getAllLevels()) {
                                String bukkitName = sl.dimension() == Level.OVERWORLD ? "world"
                                        : sl.dimension() == Level.NETHER ? "world_nether"
                                        : sl.dimension() == Level.END ? "world_the_end"
                                        : sl.dimension().identifier().getPath();
                                if (bukkitName.equalsIgnoreCase(name)
                                        || sl.dimension().identifier().getPath().equalsIgnoreCase(name)) {
                                    yield HybridWrappers.wrapWorld(sl);
                                }
                            }
                        }
                        if (args != null && args.length == 1 && args[0] instanceof java.util.UUID uid) {
                            for (ServerLevel sl : mcServer.getAllLevels()) {
                                org.bukkit.World w = HybridWrappers.wrapWorld(sl);
                                if (w != null && w.getUID().equals(uid)) {
                                    yield w;
                                }
                            }
                        }
                        yield null;
                    }
                    case "broadcastMessage" -> {
                        if (args != null && args.length >= 1 && args[0] instanceof String msg) {
                            mcServer.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
                        }
                        yield mcServer.getPlayerList().getPlayerCount();
                    }
                    case "getPluginsFolder" -> new File("plugins");
                    case "getMaxPlayers" -> mcServer.getMaxPlayers();
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        return null;
    }
}
