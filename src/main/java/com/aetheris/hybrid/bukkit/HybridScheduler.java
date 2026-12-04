package com.aetheris.hybrid.bukkit;

import io.papermc.paper.threadedregions.scheduler.AsyncScheduler;
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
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
    private final ScheduledExecutorService asyncPool = Executors.newScheduledThreadPool(4);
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
                    if (m.equals("getPendingTasks")) {
                        return new ArrayList<BukkitTask>(jobs.values());
                    }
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

    @SuppressWarnings("unchecked")
    public GlobalRegionScheduler asGlobalRegionSchedulerProxy() {
        return (GlobalRegionScheduler) Proxy.newProxyInstance(
                GlobalRegionScheduler.class.getClassLoader(),
                new Class<?>[]{GlobalRegionScheduler.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    if (m.equals("execute") && args != null && args.length >= 2 && args[1] instanceof Runnable r) {
                        schedule((Plugin) args[0], true, r, 0L, -1L);
                        return null;
                    }
                    if (m.equals("run") && args != null && args.length >= 2 && args[1] instanceof Consumer<?> cons) {
                        final ScheduledTask[] ref = new ScheduledTask[1];
                        ScheduledJob job = (ScheduledJob) schedule((Plugin) args[0], true, () -> ((Consumer<ScheduledTask>) cons).accept(ref[0]), 0L, -1L);
                        ref[0] = wrapBukkitAsScheduledTask(job);
                        return ref[0];
                    }
                    if (m.equals("runDelayed") && args != null && args.length >= 3 && args[1] instanceof Consumer<?> cons) {
                        long delay = ((Number) args[2]).longValue();
                        final ScheduledTask[] ref = new ScheduledTask[1];
                        ScheduledJob job = (ScheduledJob) schedule((Plugin) args[0], true, () -> ((Consumer<ScheduledTask>) cons).accept(ref[0]), delay, -1L);
                        ref[0] = wrapBukkitAsScheduledTask(job);
                        return ref[0];
                    }
                    if (m.equals("runAtFixedRate") && args != null && args.length >= 4 && args[1] instanceof Consumer<?> cons) {
                        long delay = ((Number) args[2]).longValue();
                        long period = ((Number) args[3]).longValue();
                        final ScheduledTask[] ref = new ScheduledTask[1];
                        ScheduledJob job = (ScheduledJob) schedule((Plugin) args[0], true, () -> ((Consumer<ScheduledTask>) cons).accept(ref[0]), delay, period);
                        ref[0] = wrapBukkitAsScheduledTask(job);
                        return ref[0];
                    }
                    if (m.equals("cancelTasks") && args != null && args.length == 1) {
                        Plugin owner = (Plugin) args[0];
                        jobs.values().removeIf(j -> j.owner == owner);
                        return null;
                    }
                    return defaultReturn(method.getReturnType());
                }
        );
    }

    private static ScheduledTask wrapBukkitAsScheduledTask(ScheduledJob job) {
        return (ScheduledTask) Proxy.newProxyInstance(
                ScheduledTask.class.getClassLoader(),
                new Class<?>[]{ScheduledTask.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getOwningPlugin" -> job.owner;
                    case "isCancelled" -> job.isCancelled();
                    case "cancel" -> {
                        job.cancel();
                        yield ScheduledTask.CancelledState.CANCELLED_BY_CALLER;
                    }
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    @SuppressWarnings("unchecked")
    public AsyncScheduler asAsyncSchedulerProxy() {
        return (AsyncScheduler) Proxy.newProxyInstance(
                AsyncScheduler.class.getClassLoader(),
                new Class<?>[]{AsyncScheduler.class},
                (proxy, method, args) -> {
                    String m = method.getName();
                    if (m.equals("runNow") && args != null && args.length >= 2 && args[1] instanceof Consumer<?> cons) {
                        ScheduledTask st = wrapScheduledTask((Plugin) args[0], null);
                        asyncPool.execute(() -> ((Consumer<ScheduledTask>) cons).accept(st));
                        return st;
                    }
                    if (m.equals("runDelayed") && args != null && args.length >= 4 && args[1] instanceof Consumer<?> cons) {
                        long delay = ((Number) args[2]).longValue();
                        TimeUnit unit = (TimeUnit) args[3];
                        final ScheduledTask[] ref = new ScheduledTask[1];
                        ScheduledFuture<?> fut = asyncPool.schedule(() -> ((Consumer<ScheduledTask>) cons).accept(ref[0]), delay, unit);
                        ref[0] = wrapScheduledTask((Plugin) args[0], fut);
                        return ref[0];
                    }
                    if (m.equals("runAtFixedRate") && args != null && args.length >= 5 && args[1] instanceof Consumer<?> cons) {
                        long delay = ((Number) args[2]).longValue();
                        long period = ((Number) args[3]).longValue();
                        TimeUnit unit = (TimeUnit) args[4];
                        final ScheduledTask[] ref = new ScheduledTask[1];
                        ScheduledFuture<?> fut = asyncPool.scheduleAtFixedRate(() -> ((Consumer<ScheduledTask>) cons).accept(ref[0]), delay, period, unit);
                        ref[0] = wrapScheduledTask((Plugin) args[0], fut);
                        return ref[0];
                    }
                    return defaultReturn(method.getReturnType());
                }
        );
    }

    private static ScheduledTask wrapScheduledTask(Plugin owner, ScheduledFuture<?> fut) {
        return (ScheduledTask) Proxy.newProxyInstance(
                ScheduledTask.class.getClassLoader(),
                new Class<?>[]{ScheduledTask.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getOwningPlugin" -> owner;
                    case "isCancelled" -> fut != null && fut.isCancelled();
                    case "cancel" -> {
                        if (fut != null) fut.cancel(false);
                        yield ScheduledTask.CancelledState.CANCELLED_BY_CALLER;
                    }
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
