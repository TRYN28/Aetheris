package com.aetheris.hybrid.bukkit;

import io.papermc.paper.plugin.provider.classloader.ClassLoaderAccess;
import io.papermc.paper.plugin.provider.classloader.ConfiguredPluginClassLoader;
import io.papermc.paper.plugin.provider.classloader.PaperClassLoaderStorage;
import io.papermc.paper.plugin.provider.classloader.PluginClassLoaderGroup;
import org.bukkit.plugin.java.PluginClassLoader;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class AetherisClassLoaderStorage implements PaperClassLoaderStorage {

    private final List<ConfiguredPluginClassLoader> loaders = new CopyOnWriteArrayList<>();
    private final PluginClassLoaderGroup globalGroup = new PluginClassLoaderGroup() {
        @Override
        public Class<?> getClassByName(String name, boolean resolve, ConfiguredPluginClassLoader requester) {
            for (ConfiguredPluginClassLoader loader : loaders) {
                try {
                    return loader.loadClass(name, resolve, false, true);
                } catch (ClassNotFoundException ignored) {
                } catch (IllegalStateException closed) {
                    loaders.remove(loader);
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        @Override
        public void remove(ConfiguredPluginClassLoader configuredPluginClassLoader) {
            loaders.remove(configuredPluginClassLoader);
        }

        @Override
        public void add(ConfiguredPluginClassLoader configuredPluginClassLoader) {
            if (!loaders.contains(configuredPluginClassLoader)) {
                loaders.add(configuredPluginClassLoader);
            }
        }

        @Override
        public ClassLoaderAccess getAccess() {
            return loader -> true;
        }
    };

    @Override
    public PluginClassLoaderGroup registerSpigotGroup(PluginClassLoader pluginClassLoader) {
        globalGroup.add(pluginClassLoader);
        return globalGroup;
    }

    @Override
    public PluginClassLoaderGroup registerOpenGroup(ConfiguredPluginClassLoader configuredPluginClassLoader) {
        globalGroup.add(configuredPluginClassLoader);
        return globalGroup;
    }

    @Override
    public PluginClassLoaderGroup registerAccessBackedGroup(
            ConfiguredPluginClassLoader configuredPluginClassLoader, ClassLoaderAccess access) {
        globalGroup.add(configuredPluginClassLoader);
        return globalGroup;
    }

    @Override
    public void unregisterClassloader(ConfiguredPluginClassLoader configuredPluginClassLoader) {
        globalGroup.remove(configuredPluginClassLoader);
    }

    @Override
    public boolean registerUnsafePlugin(ConfiguredPluginClassLoader configuredPluginClassLoader) {
        globalGroup.add(configuredPluginClassLoader);
        return true;
    }
}
