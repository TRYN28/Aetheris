package com.aetheris.hybrid.bukkit;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.Listener;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginLoader;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.UnknownDependencyException;
import org.bukkit.plugin.java.JavaPluginLoader;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@SuppressWarnings({"deprecation", "removal"})
public class AetherisDummyPluginLoader implements PluginLoader {

    private volatile JavaPluginLoader delegate;

    private JavaPluginLoader delegate() {
        if (delegate == null) {
            delegate = new JavaPluginLoader(Bukkit.getServer());
        }
        return delegate;
    }

    @Override
    public Plugin loadPlugin(File file) throws InvalidPluginException, UnknownDependencyException {
        try {
            return Bukkit.getPluginManager().loadPlugin(file);
        } catch (InvalidDescriptionException e) {
            throw new InvalidPluginException(e);
        }
    }

    @Override
    public PluginDescriptionFile getPluginDescription(File file) throws InvalidDescriptionException {
        return delegate().getPluginDescription(file);
    }

    @Override
    public Pattern[] getPluginFileFilters() {
        return delegate().getPluginFileFilters();
    }

    @Override
    public Map<Class<? extends Event>, Set<RegisteredListener>> createRegisteredListeners(Listener listener, Plugin plugin) {
        return delegate().createRegisteredListeners(listener, plugin);
    }

    @Override
    public void enablePlugin(Plugin plugin) {
        delegate().enablePlugin(plugin);
    }

    @Override
    public void disablePlugin(Plugin plugin) {
        delegate().disablePlugin(plugin);
    }
}
