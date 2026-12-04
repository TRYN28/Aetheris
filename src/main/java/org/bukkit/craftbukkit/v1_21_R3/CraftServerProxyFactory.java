package org.bukkit.craftbukkit.v1_21_R3;

import org.bukkit.Server;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

public final class CraftServerProxyFactory {

    interface Marker {}

    private CraftServerProxyFactory() {}

    public static Server createProxy(InvocationHandler handler) {
        return (Server) Proxy.newProxyInstance(
                Server.class.getClassLoader(),
                new Class<?>[]{Server.class, Marker.class},
                handler
        );
    }
}
