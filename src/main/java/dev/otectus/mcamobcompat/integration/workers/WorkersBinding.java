package dev.otectus.mcamobcompat.integration.workers;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.util.Faults;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The one place in this mod that knows Villager Workers' class names, as strings only, under the
 * same rule and the same exact build-time allowlist entry as {@code integration/recruits/RecruitsBinding}.
 *
 * <p>Workers' workers are Villager Recruits recruits by inheritance, so owners, follow states, groups
 * and hiring all go through {@code RecruitsBinding}; this class binds only what Workers adds: whether
 * a worker is at work, and the release of its work and home areas. Pinned to the audited Workers
 * 2.0.3 for Forge 1.20.1; the older 1.7.x line has a different design and is not claimed.
 */
public final class WorkersBinding {

    private static final String ROOT = "com.talhanation.workers.";

    private static volatile boolean resolved;
    private static volatile Class<?> workerClass;
    private static volatile Class<?> workAreaClass;
    private static volatile Method isWorking;
    private static volatile Method currentWorkArea;
    private static volatile Method setBeingWorkedOn;
    private static volatile Method canPlayerSee;
    private static volatile Method releaseHomeArea;

    private static final Map<String, String> FAILURES = new ConcurrentHashMap<>();

    private WorkersBinding() {
    }

    public static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        bindAgainst(WorkersBinding.class.getClassLoader());
    }

    static synchronized void bindAgainst(ClassLoader loader) {
        try {
            workerClass = Class.forName(ROOT + "entities.AbstractWorkerEntity", false, loader);
        } catch (ClassNotFoundException | LinkageError t) {
            warnMissing("AbstractWorkerEntity", t);
            return;
        }
        isWorking = typed("isWorking", boolean.class);
        releaseHomeArea = typed("releaseHomeArea", void.class);
        // Its return type is Workers' own work-area class, so it is bound by name and arity, then read
        // back through a by-name call on whatever it returns.
        for (Method method : workerClass.getMethods()) {
            if (method.getName().equals("getCurrentWorkArea") && method.getParameterCount() == 0) {
                currentWorkArea = method;
            }
        }
        if (currentWorkArea == null) {
            warnMissing("getCurrentWorkArea", new NoSuchMethodException("getCurrentWorkArea/0"));
        } else {
            // Bound once, off the accessor's own return type, so the release and player-access check are known
            // before any interaction or civilian return starts rather than discovered half-way through.
            Class<?> workAreaType = currentWorkArea.getReturnType();
            workAreaClass = workAreaType;
            try {
                Method method = workAreaType.getMethod("setBeingWorkedOn", boolean.class);
                setBeingWorkedOn = method.getReturnType() == void.class ? method : null;
            } catch (ReflectiveOperationException | LinkageError t) {
                warnMissing("setBeingWorkedOn", t);
            }
            try {
                Method method = workAreaType.getMethod("canPlayerSee", Player.class);
                if (method.getReturnType() == boolean.class) {
                    canPlayerSee = method;
                } else {
                    warnMissing("canPlayerSee", new NoSuchMethodException("canPlayerSee does not return boolean"));
                }
            } catch (ReflectiveOperationException | LinkageError t) {
                warnMissing("canPlayerSee", t);
            }
        }
    }

    /** Forgets every binding, so a probe test can bind a jar in its own loader. Test-only. */
    static synchronized void resetForProbe() {
        resolved = false;
        workerClass = null;
        workAreaClass = null;
        isWorking = null;
        currentWorkArea = null;
        setBeingWorkedOn = null;
        canPlayerSee = null;
        releaseHomeArea = null;
        FAILURES.clear();
    }

    public static boolean isAvailable() {
        return workerClass != null && isWorking != null;
    }

    public static Optional<String> problem() {
        if (workerClass == null) {
            return Optional.of("AbstractWorkerEntity not found");
        }
        return isWorking == null ? Optional.of("isWorking missing") : Optional.empty();
    }

    /** Whether this entity is a Workers worker. */
    public static boolean isWorker(Entity entity) {
        Class<?> type = workerClass;
        return type != null && type.isInstance(entity);
    }

    public static boolean isWorkerClass(Class<?> type) {
        Class<?> worker = workerClass;
        return worker != null && type != null && worker.isAssignableFrom(type);
    }

    /** Whether Workers itself reports this worker at work. */
    public static boolean working(Entity worker) {
        Method method = isWorking;
        if (method == null || !isWorker(worker)) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(worker));
        } catch (Throwable t) {
            isWorking = null;
            retire("isWorking", t);
            return false;
        }
    }

    /** Whether this worker currently holds a live, non-removed work area entity. */
    public static boolean hasActiveWorkArea(Entity worker) {
        Method areaAccessor = currentWorkArea;
        if (areaAccessor == null || !isWorker(worker)) {
            return false;
        }
        try {
            Object area = areaAccessor.invoke(worker);
            return area instanceof Entity areaEntity && !areaEntity.isRemoved();
        } catch (Throwable t) {
            currentWorkArea = null;
            retire("getCurrentWorkArea", t);
            return false;
        }
    }

    /**
     * Whether {@code player} is allowed to view and edit this worker's current work area through Workers' own
     * {@code canPlayerSee} check (owner, permitted team member, or creative operator). False when no work area
     * is assigned or removed.
     */
    public static boolean canPlayerAccessWorkArea(Entity worker, Player player) {
        if (player == null || !isWorker(worker)) {
            return false;
        }
        Method areaAccessor = currentWorkArea;
        if (areaAccessor == null) {
            return false;
        }
        Object area;
        try {
            area = areaAccessor.invoke(worker);
        } catch (Throwable t) {
            currentWorkArea = null;
            retire("getCurrentWorkArea", t);
            return false;
        }
        if (!(area instanceof Entity areaEntity) || areaEntity.isRemoved()) {
            return false;
        }
        Method access = canPlayerSee;
        Class<?> areaType = workAreaClass;
        if (access != null && (areaType == null || areaType.isInstance(area))) {
            try {
                return Boolean.TRUE.equals(access.invoke(area, player));
            } catch (Throwable t) {
                canPlayerSee = null;
                retire("canPlayerSee", t);
                return false;
            }
        }
        return RecruitsBinding.owner(worker).map(player.getUUID()::equals).orElse(false);
    }

    /** Whether a worker's work area and home can both be released, which a civilian return needs. */
    public static boolean canReleaseAssignments() {
        return currentWorkArea != null && setBeingWorkedOn != null && releaseHomeArea != null;
    }

    /** What happened to one of a worker's assignments. */
    public enum Step {
        /** It had none, so there was nothing to release. */
        NONE,
        RELEASED,
        /** The call was never made: the binding is missing. Nothing changed. */
        MISSING,
        /** The call threw. Workers may have changed part of it first. */
        FAILED
    }

    /** How a worker's assignments were released, step by step, with the first failure's reason. */
    public record Release(Step workArea, Step home, String failure) {

        /** Every step either released its assignment or had none. */
        public boolean complete() {
            return (workArea == Step.NONE || workArea == Step.RELEASED) && (home == Step.NONE || home == Step.RELEASED);
        }

        /** Whether anything may have changed: a step released or failed part-way. */
        public boolean mutated() {
            return workArea == Step.RELEASED || workArea == Step.FAILED || home == Step.RELEASED || home == Step.FAILED;
        }
    }

    /**
     * Frees the worker's current work area and its home, through Workers' own methods, so another worker
     * can take them once this one has gone back to civilian life, and reports each step. Nothing is
     * attempted when the bindings are not all there; a failed step stops the rest.
     */
    public static Release releaseAssignments(Entity worker) {
        if (!isWorker(worker)) {
            return new Release(Step.NONE, Step.NONE, "");
        }
        Method area = currentWorkArea;
        Method release = setBeingWorkedOn;
        Method home = releaseHomeArea;
        if (area == null || release == null || home == null
                || Faults.mode(Faults.WORKERS_WORK_AREA) == Faults.Mode.MISSING
                || Faults.mode(Faults.WORKERS_HOME) == Faults.Mode.MISSING) {
            return new Release(Step.MISSING, Step.MISSING, "work or home area release is not bound");
        }
        Step workArea;
        try {
            Faults.maybeThrow(Faults.WORKERS_WORK_AREA);
            Object current = area.invoke(worker);
            if (current == null) {
                workArea = Step.NONE;
            } else {
                release.invoke(current, false);
                workArea = Step.RELEASED;
            }
        } catch (Throwable t) {
            if (!Faults.injected(t)) {
                setBeingWorkedOn = null;
                retire("getCurrentWorkArea/setBeingWorkedOn", t);
            }
            return new Release(Step.FAILED, Step.MISSING, "work area: " + t);
        }
        try {
            Faults.maybeThrow(Faults.WORKERS_HOME);
            home.invoke(worker);
            return new Release(workArea, Step.RELEASED, "");
        } catch (Throwable t) {
            if (!Faults.injected(t)) {
                releaseHomeArea = null;
                retire("releaseHomeArea", t);
            }
            return new Release(workArea, Step.FAILED, "home area: " + t);
        }
    }

    public static List<String> describeBindings() {
        List<String> lines = new ArrayList<>();
        lines.add("AbstractWorkerEntity: " + (workerClass != null ? "ok" : "missing"));
        lines.add("isWorking: " + (isWorking != null ? "ok" : "missing"));
        lines.add("work and home area release: " + (canReleaseAssignments() ? "ok" : "missing"));
        lines.add("work area access (canPlayerSee): " + (canPlayerSee != null ? "ok" : "missing"));
        return lines;
    }

    public static Map<String, String> failures() {
        return Map.copyOf(FAILURES);
    }

    private static Method typed(String name, Class<?> result) {
        try {
            Method method = workerClass.getMethod(name);
            if (method.getReturnType() != result) {
                throw new NoSuchMethodException(name + " returns " + method.getReturnType().getName());
            }
            return method;
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing(name, t);
            return null;
        }
    }

    private static void warnMissing(String member, Throwable t) {
        if (FAILURES.putIfAbsent(member, t.toString()) == null) {
            McaMobCompat.LOGGER.warn("Villager Workers binding: '{}' is unavailable ({}). The feature that "
                    + "needs it is disabled; everything else keeps working.", member, t.toString());
        }
    }

    private static void retire(String member, Throwable t) {
        if (FAILURES.putIfAbsent(member, "retired: " + t) == null) {
            McaMobCompat.LOGGER.warn("Villager Workers binding: '{}' threw and is not used again this session.",
                    member, t);
        }
    }
}
