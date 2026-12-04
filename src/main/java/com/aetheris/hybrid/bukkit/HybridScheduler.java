package com.aetheris.hybrid.bukkit;

import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Proxy;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class HybridScheduler {

    private static final class ScheduledJob implements BukkitTask {
        final int id;
        final Plugin owner;
        final boolean sync;
        final Runnable runnable;
        final long periodTicks;
        long nextRunTick;
        volatile boolean cancelled = false;

        ScheduledJob(int id, Plugin owner, boolean sync, Runnable runnable, long nextRunTick, long periodTicks) {
            this.id = id;
            this.owner = owner;
            this.sync = sync;
            this.runnable = runnable;
            this.nextRunTick = nextRunTick;
            this.periodTicks = periodTicks;
        }

        @Override public int getTaskId() { return id; }
        @Override public Plugin getOwner() { return owner; }
        @Override public boolean isSync() { return sync; }
        @Override public boolean isCancelled() { return cancelled; }
        @Override public void cancel() { cancelled = true; }
    }

    private final AtomicInteger nextId = new AtomicInteger(1);
    private final Map<Integer, ScheduledJob> jobs = new ConcurrentHashMap<>();
    private final ExecutorService asyncPool = Executors.newCachedThreadPool();
    private long currentTick = 0;

    public void tick() {
        currentTick++;
        Iterator<ScheduledJob> it = jobs.values().iterator();
        while (it.hasNext()) {
            ScheduledJob job = it.next();
            if (job.cancelled) {
                it.remove();
                continue;
            }
            if (currentTick >= job.nextRunTick) {
                if (job.sync) {
                    try { job.runnable.run(); } catch (Throwable t) { t.printStackTrace(); }
                } else {
                    asyncPool.submit(() -> {
                        try { job.runnable.run(); } catch (Throwable t) { t.printStackTrace(); }
                    });
                }
                if (job.periodTicks > 0 && !job.cancelled) {
                    job.nextRunTick = currentTick + job.periodTicks;
                } else {
                    job.cancelled = true;
                    it.remove();
                }
            }
        }
    }

    public void shutdown() {
        jobs.clear();
        asyncPool.shutdownNow();
    }

    private BukkitTask schedule(Plugin plugin, boolean sync, Runnable task, long delay, long period) {
        int id = nextId.getAndIncrement();
        ScheduledJob job = new ScheduledJob(id, plugin, sync, task, currentTick + Math.max(0, delay), period);
        jobs.put(id, job);
        return job;
    }

    @SuppressWarnings("unchecked")
    public BukkitScheduler asProxy() {
        return (BukkitScheduler) Proxy.newProxyInstance(
                BukkitScheduler.class.getClassLoader(),
                new Class<?>[]{BukkitScheduler.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    if (m.equals("cancelTask") && args != null && args.length == 1) {
                        ScheduledJob j = jobs.remove((int) args[0]);
                        if (j != null) j.cancel();
                        return null;
                    }
                    if (m.equals("cancelTasks") && args != null && args.length == 1) {
                        Plugin owner = (Plugin) args[0];
                        jobs.values().removeIf(j -> j.owner == owner);
                        return null;
                    }
                    if (m.startsWith("runTask") && args != null && args.length >= 2 && args[0] instanceof Plugin owner) {
                        boolean sync = !m.contains("Async");
                        if (args[1] instanceof Consumer<?> cons) {
                            final ScheduledJob[] ref = new ScheduledJob[1];
                            Runnable r = () -> ((Consumer<BukkitTask>) cons).accept(ref[0]);
                            long delay = args.length >= 3 ? ((Number) args[2]).longValue() : 0L;
                            long period = args.length >= 4 ? ((Number) args[3]).longValue() : -1L;
                            ref[0] = (ScheduledJob) schedule(owner, sync, r, delay, period);
                            return null;
                        }
                        if (args[1] instanceof Runnable r) {
                            long delay = args.length >= 3 ? ((Number) args[2]).longValue() : 0L;
                            long period = args.length >= 4 ? ((Number) args[3]).longValue() : -1L;
                            return schedule(owner, sync, r, delay, period);
                        }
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
        return null;
    }
}
