package io.papermc.paper.plugin.lifecycle.event.types;

import io.papermc.paper.plugin.lifecycle.event.LifecycleEvent;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventOwner;

import java.lang.reflect.Proxy;

public class AetherisLifecycleEventTypeProvider implements LifecycleEventTypeProvider {

    @SuppressWarnings("unchecked")
    @Override
    public <O extends LifecycleEventOwner, E extends LifecycleEvent> LifecycleEventType.Monitorable<O, E> monitor(
            String name, Class<? extends O> ownerType) {
        return (LifecycleEventType.Monitorable<O, E>) Proxy.newProxyInstance(
                LifecycleEventType.Monitorable.class.getClassLoader(),
                new Class<?>[]{LifecycleEventType.Monitorable.class},
                (proxy, method, args) -> method.getName().equals("name") ? name : null
        );
    }

    @SuppressWarnings("unchecked")
    @Override
    public <O extends LifecycleEventOwner, E extends LifecycleEvent> LifecycleEventType.Prioritizable<O, E> prioritized(
            String name, Class<? extends O> ownerType) {
        return (LifecycleEventType.Prioritizable<O, E>) Proxy.newProxyInstance(
                LifecycleEventType.Prioritizable.class.getClassLoader(),
                new Class<?>[]{LifecycleEventType.Prioritizable.class},
                (proxy, method, args) -> method.getName().equals("name") ? name : null
        );
    }

    @Override
    public TagEventTypeProvider tagProvider() {
        return (TagEventTypeProvider) Proxy.newProxyInstance(
                TagEventTypeProvider.class.getClassLoader(),
                new Class<?>[]{TagEventTypeProvider.class},
                (proxy, method, args) -> null
        );
    }
}
