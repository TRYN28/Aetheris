package com.aetheris.hybrid.bukkit;

import io.papermc.paper.plugin.PermissionManager;
import io.papermc.paper.plugin.configuration.PluginMeta;
import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import io.papermc.paper.plugin.provider.classloader.PaperClassLoaderStorage;
import io.papermc.paper.plugin.provider.entrypoint.DependencyContext;
import org.bukkit.Server;
import org.bukkit.command.PluginCommandYamlParser;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.permissions.Permissible;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginLoader;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.UnknownDependencyException;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.plugin.java.PluginClassLoader;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.jar.JarFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.regex.Pattern;

@SuppressWarnings({"deprecation", "removal"})
public class AetherisPluginManager implements PluginManager {

    private final Server server;
    private final SimpleCommandMap commandMap;
    private final Map<Pattern, PluginLoader> fileAssociations = new LinkedHashMap<>();
    private JavaPluginLoader javaPluginLoader;
    private final List<Plugin> plugins = new ArrayList<>();
    private final Map<String, Plugin> lookupNames = new ConcurrentHashMap<>();

    private final Map<String, Permission> permissions = new HashMap<>();
    private final Map<Boolean, Set<Permission>> defaultPerms = new LinkedHashMap<>();
    private final Map<String, Map<Permissible, Boolean>> permSubs = new HashMap<>();
    private final Map<Boolean, Map<Permissible, Boolean>> defSubs = new HashMap<>();

    public AetherisPluginManager(Server server, SimpleCommandMap commandMap) {
        this.server = server;
        this.commandMap = commandMap;
        this.defaultPerms.put(true, new LinkedHashSet<>());
        this.defaultPerms.put(false, new LinkedHashSet<>());
    }

    @Override
    public void registerInterface(Class<? extends PluginLoader> loaderClass) throws IllegalArgumentException {
        try {
            Constructor<? extends PluginLoader> ctor = loaderClass.getConstructor(Server.class);
            PluginLoader loader = ctor.newInstance(server);
            if (loader instanceof JavaPluginLoader jpl) {
                this.javaPluginLoader = jpl;
            }
            for (Pattern pattern : loader.getPluginFileFilters()) {
                fileAssociations.put(pattern, loader);
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to register PluginLoader: " + loaderClass.getName(), e);
        }
    }

    @Override
    public synchronized Plugin getPlugin(String name) {
        return name == null ? null : lookupNames.get(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public synchronized Plugin[] getPlugins() {
        return plugins.toArray(new Plugin[0]);
    }

    @Override
    public boolean isPluginEnabled(String name) {
        Plugin plugin = getPlugin(name);
        return plugin != null && plugin.isEnabled();
    }

    @Override
    public boolean isPluginEnabled(Plugin plugin) {
        return plugin != null && plugins.contains(plugin) && plugin.isEnabled();
    }

    @Override
    public synchronized Plugin loadPlugin(File file)
            throws InvalidPluginException, InvalidDescriptionException, UnknownDependencyException {
        if (file == null || !file.isFile()) return null;
        if (javaPluginLoader == null) {
            registerInterface(JavaPluginLoader.class);
        }
        try {
            JarFile jarFile = new JarFile(file);
            PluginDescriptionFile desc;
            try {
                desc = javaPluginLoader.getPluginDescription(file);
            } catch (InvalidDescriptionException ide) {
                var paperEntry = jarFile.getJarEntry("paper-plugin.yml");
                if (paperEntry == null) throw ide;
                try (var is = jarFile.getInputStream(paperEntry)) {
                    desc = new PluginDescriptionFile(is);
                }
            }
            File dataFolder = new File(file.getParentFile(), desc.getName());
            DependencyContext depCtx = new DependencyContext() {
                @Override
                public boolean isTransitiveDependency(PluginMeta plugin, PluginMeta dependency) {
                    return true;
                }

                @Override
                public boolean hasDependency(String pluginIdentifier) {
                    return lookupNames.containsKey(pluginIdentifier.toLowerCase(Locale.ROOT));
                }
            };
            PluginClassLoader classLoader = new PluginClassLoader(
                    AetherisPluginManager.class.getClassLoader(),
                    desc,
                    dataFolder,
                    file,
                    null,
                    jarFile,
                    depCtx
            );
            JavaPlugin plugin = classLoader.getPlugin();
            if (plugin != null) {
                plugins.add(plugin);
                lookupNames.put(plugin.getName().toLowerCase(Locale.ROOT), plugin);
                for (String provide : plugin.getDescription().getProvides()) {
                    lookupNames.putIfAbsent(provide.toLowerCase(Locale.ROOT), plugin);
                }
                commandMap.registerAll(plugin.getName(), PluginCommandYamlParser.parse(plugin));
            }
            return plugin;
        } catch (InvalidPluginException | InvalidDescriptionException | UnknownDependencyException e) {
            throw e;
        } catch (Throwable t) {
            throw new InvalidPluginException(t);
        }
    }

    @Override
    public Plugin[] loadPlugins(File directory) {
        if (directory == null || !directory.isDirectory()) return new Plugin[0];
        File[] files = directory.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".jar"));
        return loadPlugins(files != null ? files : new File[0]);
    }

    @Override
    public Plugin[] loadPlugins(File[] files) {
        if (files == null || files.length == 0) return new Plugin[0];
        List<Plugin> loaded = new ArrayList<>();
        for (File file : files) {
            if (file == null || !file.isFile()) continue;
            try {
                Plugin plugin = loadPlugin(file);
                if (plugin != null) {
                    loaded.add(plugin);
                }
            } catch (Throwable t) {
                server.getLogger().log(Level.SEVERE, "[Aetheris] Error cargando plugin " + file.getName(), t);
            }
        }
        return loaded.toArray(new Plugin[0]);
    }

    @Override
    public void enablePlugin(Plugin plugin) {
        if (plugin != null && !plugin.isEnabled()) {
            try {
                for (Permission perm : plugin.getDescription().getPermissions()) {
                    if (getPermission(perm.getName()) == null) {
                        addPermission(perm);
                    }
                }
                PluginLoader loader = plugin.getPluginLoader() != null ? plugin.getPluginLoader() : javaPluginLoader;
                loader.enablePlugin(plugin);
            } catch (Throwable t) {
                server.getLogger().log(Level.SEVERE, "[Aetheris] Error habilitando plugin " + plugin.getName(), t);
            }
        }
    }

    @Override
    public void disablePlugins() {
        Plugin[] list = getPlugins();
        for (int i = list.length - 1; i >= 0; i--) {
            disablePlugin(list[i]);
        }
    }

    @Override
    public void disablePlugin(Plugin plugin) {
        if (plugin != null && plugin.isEnabled()) {
            try {
                PluginLoader loader = plugin.getPluginLoader() != null ? plugin.getPluginLoader() : javaPluginLoader;
                loader.disablePlugin(plugin);
            } catch (Throwable t) {
                server.getLogger().log(Level.SEVERE, "[Aetheris] Error deshabilitando plugin " + plugin.getName(), t);
            }
            if (plugin.getClass().getClassLoader() instanceof ConfiguredPluginClassLoader cpcl) {
                PaperClassLoaderStorage.instance().unregisterClassloader(cpcl);
            }
            HandlerList.unregisterAll(plugin);
        }
    }

    @Override
    public synchronized void clearPlugins() {
        disablePlugins();
        plugins.clear();
        lookupNames.clear();
        HandlerList.unregisterAll();
        clearPermissions();
    }

    @Override
    public void callEvent(Event event) throws IllegalStateException {
        HandlerList handlers = event.getHandlers();
        for (RegisteredListener registration : handlers.getRegisteredListeners()) {
            if (!registration.getPlugin().isEnabled()) continue;
            try {
                registration.callEvent(event);
            } catch (Throwable t) {
                server.getLogger().log(Level.SEVERE,
                        "[Aetheris] Error despachando evento " + event.getEventName()
                                + " a " + registration.getPlugin().getName(), t);
            }
        }
    }

    @Override
    public void registerEvents(Listener listener, Plugin plugin) {
        if (!plugin.isEnabled()) {
            throw new IllegalStateException("Plugin " + plugin.getName() + " attempted to register listener while disabled");
        }
        PluginLoader loader = plugin.getPluginLoader() != null ? plugin.getPluginLoader() : javaPluginLoader;
        Map<Class<? extends Event>, Set<RegisteredListener>> listeners =
                loader.createRegisteredListeners(listener, plugin);
        for (Map.Entry<Class<? extends Event>, Set<RegisteredListener>> entry : listeners.entrySet()) {
            getEventListeners(entry.getKey()).registerAll(entry.getValue());
        }
    }

    @Override
    public void registerEvent(Class<? extends Event> event, Listener listener, EventPriority priority,
                              EventExecutor executor, Plugin plugin) {
        registerEvent(event, listener, priority, executor, plugin, false);
    }

    @Override
    public void registerEvent(Class<? extends Event> event, Listener listener, EventPriority priority,
                              EventExecutor executor, Plugin plugin, boolean ignoreCancelled) {
        if (!plugin.isEnabled()) {
            throw new IllegalStateException("Plugin " + plugin.getName() + " attempted to register event while disabled");
        }
        getEventListeners(event).register(new RegisteredListener(listener, executor, priority, plugin, ignoreCancelled));
    }

    private HandlerList getEventListeners(Class<? extends Event> type) {
        try {
            Method method = getRegistrationClass(type).getDeclaredMethod("getHandlerList");
            method.setAccessible(true);
            return (HandlerList) method.invoke(null);
        } catch (Exception e) {
            throw new IllegalArgumentException("Event " + type.getName() + " has no getHandlerList()", e);
        }
    }

    private Class<? extends Event> getRegistrationClass(Class<? extends Event> clazz) {
        try {
            clazz.getDeclaredMethod("getHandlerList");
            return clazz;
        } catch (NoSuchMethodException e) {
            if (clazz.getSuperclass() != null && !clazz.getSuperclass().equals(Event.class)
                    && Event.class.isAssignableFrom(clazz.getSuperclass())) {
                return getRegistrationClass(clazz.getSuperclass().asSubclass(Event.class));
            }
            throw new IllegalArgumentException("Unable to find handler list for event " + clazz.getName(), e);
        }
    }

    @Override
    public Permission getPermission(String name) {
        return name == null ? null : permissions.get(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public void addPermission(Permission perm) {
        String key = perm.getName().toLowerCase(Locale.ROOT);
        if (permissions.containsKey(key)) {
            throw new IllegalArgumentException("The permission " + key + " is already defined!");
        }
        permissions.put(key, perm);
        calculatePermissionDefault(perm);
    }

    @Override
    public void addPermissions(List<Permission> perms) {
        for (Permission perm : perms) {
            if (getPermission(perm.getName()) == null) {
                addPermission(perm);
            }
        }
    }

    @Override
    public void removePermission(Permission perm) {
        removePermission(perm.getName());
    }

    @Override
    public void removePermission(String name) {
        permissions.remove(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public Set<Permission> getDefaultPermissions(boolean op) {
        return Collections.unmodifiableSet(defaultPerms.getOrDefault(op, Collections.emptySet()));
    }

    @Override
    public void recalculatePermissionDefaults(Permission perm) {
        if (perm != null && permissions.containsKey(perm.getName().toLowerCase(Locale.ROOT))) {
            defaultPerms.get(true).remove(perm);
            defaultPerms.get(false).remove(perm);
            calculatePermissionDefault(perm);
        }
    }

    private void calculatePermissionDefault(Permission perm) {
        if (perm.getDefault().getValue(true)) {
            defaultPerms.get(true).add(perm);
        }
        if (perm.getDefault().getValue(false)) {
            defaultPerms.get(false).add(perm);
        }
    }

    @Override
    public void subscribeToPermission(String permission, Permissible permissible) {
        String key = permission.toLowerCase(Locale.ROOT);
        permSubs.computeIfAbsent(key, k -> new WeakHashMap<>()).put(permissible, true);
    }

    @Override
    public void unsubscribeFromPermission(String permission, Permissible permissible) {
        String key = permission.toLowerCase(Locale.ROOT);
        Map<Permissible, Boolean> map = permSubs.get(key);
        if (map != null) {
            map.remove(permissible);
            if (map.isEmpty()) permSubs.remove(key);
        }
    }

    @Override
    public Set<Permissible> getPermissionSubscriptions(String permission) {
        Map<Permissible, Boolean> map = permSubs.get(permission.toLowerCase(Locale.ROOT));
        return map == null ? Collections.emptySet() : new HashSet<>(map.keySet());
    }

    @Override
    public void subscribeToDefaultPerms(boolean op, Permissible permissible) {
        defSubs.computeIfAbsent(op, k -> new WeakHashMap<>()).put(permissible, true);
    }

    @Override
    public void unsubscribeFromDefaultPerms(boolean op, Permissible permissible) {
        Map<Permissible, Boolean> map = defSubs.get(op);
        if (map != null) {
            map.remove(permissible);
            if (map.isEmpty()) defSubs.remove(op);
        }
    }

    @Override
    public Set<Permissible> getDefaultPermSubscriptions(boolean op) {
        Map<Permissible, Boolean> map = defSubs.get(op);
        return map == null ? Collections.emptySet() : new HashSet<>(map.keySet());
    }

    @Override
    public Set<Permission> getPermissions() {
        return new HashSet<>(permissions.values());
    }

    @Override
    public void clearPermissions() {
        permissions.clear();
        defaultPerms.get(true).clear();
        defaultPerms.get(false).clear();
    }

    @Override
    public boolean useTimings() {
        return false;
    }

    @Override
    public boolean isTransitiveDependency(PluginMeta pluginMeta, PluginMeta dependency) {
        return false;
    }

    @Override
    public void overridePermissionManager(Plugin plugin, PermissionManager permissionManager) {
        // No-op in Aetheris hybrid bridge
    }
}
