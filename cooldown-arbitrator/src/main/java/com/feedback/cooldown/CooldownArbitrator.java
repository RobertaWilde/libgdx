package com.feedback.cooldown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe cooldown arbitration component for a skill system.
 *
 * <p>Each cast is evaluated atomically across its skill slot, shared-group slot and global
 * cooldown slot. Slots have independent deadlines, so one cooldown dimension cannot overwrite
 * or suppress another. All operations are O(number of claims) with bounded claim counts and
 * O(1) map lookup per slot.
 *
 * <p>Use {@link #arbitrate(CastRequest)} for full skill/group/global/reduction requests, or
 * {@link #arbitrateSingleSkill(String, String, long, long)} for the hot single-skill path.
 */
public final class CooldownArbitrator {
    public static final int DEFAULT_MAX_ENTRIES = 65_536;
    public static final int DEFAULT_LOCK_STRIPES = 256;
    public static final long DEFAULT_MAX_COOLDOWN_NANOS = TimeUnit.DAYS.toNanos(365L);
    public static final long DEFAULT_REQUEST_TTL_NANOS = TimeUnit.SECONDS.toNanos(60L);

    private final int maxEntries;
    private final long maxCooldownNanos;
    private final long requestTtlNanos;
    private final ReductionStacking reductionStacking;
    private final CooldownObserver observer;
    private final CooldownMetrics metrics;
    private final ReentrantLock[] locks;
    private final HashMap<String, CooldownEntry>[] stripeMaps;

    @SuppressWarnings({"unchecked", "rawtypes"})
    private CooldownArbitrator(Builder builder) {
        this.maxEntries = builder.maxEntries;
        this.maxCooldownNanos = builder.maxCooldownNanos;
        this.requestTtlNanos = builder.requestTtlNanos;
        this.reductionStacking = builder.reductionStacking;
        this.observer = builder.observer == null ? CooldownObserver.NO_OP : builder.observer;
        this.metrics = new CooldownMetrics(builder.lockStripes);
        this.locks = new ReentrantLock[builder.lockStripes];
        @SuppressWarnings("unchecked")
        HashMap<String, CooldownEntry>[] maps =
                new HashMap[builder.lockStripes];
        this.stripeMaps = maps;
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new ReentrantLock();
            maps[i] = new HashMap<String, CooldownEntry>(64);
        }
    }

    private static String storageKey(String playerId, String slotId) {
        return playerId + '\u0000' + slotId;
    }

    private static String slotStorageKey(String playerId, CooldownScope scope, String id) {
        return storageKey(playerId, scope.name() + ':' + id);
    }

    private static String displayKey(String playerId, String slotId) {
        return playerId + '#' + slotId;
    }

    public CooldownArbitrator() {
        this(Builder.defaults());
    }

    public static Builder builder() {
        return new Builder();
    }

    public CooldownMetrics getMetrics() {
        return metrics;
    }

    /** Arbitrates a complete cast request and atomically commits all requested cooldown slots. */
    public ArbitrationResult arbitrate(CastRequest request) {
        ArbitrationResult result;
        long eventNowNanos = 0L;
        if (request == null) {
            result = ArbitrationResult.invalid(null, null, "CastRequest must not be null");
            metrics.recordInvalidBeforeLock();
            emitEvent(result, 0L);
            return result;
        } else {
            eventNowNanos = request.getNowNanos();
            String playerId = request.getPlayerId();
            if (playerId == null || playerId.trim().isEmpty() || request.getClaims().isEmpty()) {
                result = ArbitrationResult.invalid(playerId, request.getPrimarySkillId(),
                        "playerId and at least one cooldown claim are required");
                metrics.recordInvalidBeforeLock();
                emitEvent(result, eventNowNanos);
                return result;
            } else {
                int stripe = stripeIndex(playerId);
                ReentrantLock lock = locks[stripe];
                lock.lock();
                try {
                    result = arbitrateLocked(request, request.getNowNanos(), playerId,
                            request.getPrimarySkillId(), stripeMaps[stripe], stripe);
                    metrics.recordDecision(result, stripe);
                } finally {
                    lock.unlock();
                }
                emitEvent(result, eventNowNanos);
                return result;
            }
        }
    }

    /** Hot path for one skill-only cooldown. */
    public ArbitrationResult arbitrateSingleSkill(String playerId, String skillId,
                                                   long nowNanos, long baseCooldownNanos) {
        ArbitrationResult result;
        if (playerId == null || playerId.trim().isEmpty() || skillId == null
                || skillId.trim().isEmpty()) {
            result = ArbitrationResult.invalid(playerId, skillId,
                    "playerId and skillId are required");
            metrics.recordInvalidBeforeLock();
            emitEvent(result, nowNanos);
            return result;
        } else {
            int stripe = stripeIndex(playerId);
            long duration = normalizePositiveDuration(baseCooldownNanos, stripe);
            ReentrantLock lock = locks[stripe];
            HashMap<String, CooldownEntry> map = stripeMaps[stripe];
            lock.lock();
            try {
                String key = playerId + '\u0000' + CooldownScope.SKILL.name() + ':' + skillId;
                CooldownEntry entry = map.get(key);
                if (entry != null && entry.intact()) {
                    long remaining = entry.remainingAt(nowNanos);
                    if (remaining > 0L) {
                        String blockingKey = playerId + '#' + CooldownScope.SKILL.name() + ':'
                                + skillId;
                        result = ArbitrationResult.rejected(RejectionCode.SKILL_COOLDOWN, playerId,
                                skillId, blockingKey, CooldownScope.SKILL, skillId, remaining, 0, 0,
                                "Skill is still on cooldown");
                    } else {
                        entry.restart(nowNanos, duration);
                        result = ArbitrationResult.allowed(null, null, 0L, 0, 0);
                    }
                } else {
                    int repaired = 0;
                    if (entry != null) {
                        map.remove(key);
                        metrics.trackedEntryCount().decrementAndGet();
                        metrics.recordRepaired(stripe);
                        repaired = 1;
                    }
                    if (!reserveCapacity(1)) {
                        String blockingKey = playerId + '#' + CooldownScope.SKILL.name() + ':'
                                + skillId;
                        result = ArbitrationResult.rejected(RejectionCode.CAPACITY_EXCEEDED,
                                playerId, skillId, blockingKey, CooldownScope.SKILL, skillId, 0L, 0,
                                repaired, "Cooldown entry hard limit reached");
                    } else {
                        map.put(key, new CooldownEntry(nowNanos, duration));
                        result = ArbitrationResult.allowed(null, null, 0L, 0,
                                repaired);
                    }
                }
                if (result.isAllowed()) {
                    metrics.recordAllowedDecision(stripe);
                } else {
                    metrics.recordDecision(result, stripe);
                }
            } finally {
                lock.unlock();
            }
            emitEvent(result, nowNanos);
            return result;
        }
    }

    /** Returns remaining nanoseconds for one slot without committing anything. */
    public long getRemainingNanos(String playerId, CooldownScope scope, String id, long nowNanos) {
        if (playerId == null || playerId.isEmpty() || scope == null || id == null || id.isEmpty()) {
            return 0L;
        }
        String key = slotStorageKey(playerId, scope, id);
        int stripe = stripeIndex(playerId);
        ReentrantLock lock = locks[stripe];
        lock.lock();
        try {
            CooldownEntry entry = stripeMaps[stripe].get(key);
            return entry == null ? 0L : entry.remainingAt(nowNanos);
        } finally {
            lock.unlock();
        }
    }

    /** Removes one skill cooldown. Returns true when an entry existed. */
    public boolean resetSkill(String playerId, String skillId) {
        return resetSlot(playerId, CooldownScope.SKILL, skillId);
    }

    /** Removes one shared cooldown group. Returns true when an entry existed. */
    public boolean resetSharedGroup(String playerId, String groupId) {
        return resetSlot(playerId, CooldownScope.SHARED_GROUP, groupId);
    }

    /** Removes the global/common cooldown. Returns true when an entry existed. */
    public boolean resetGlobalCooldown(String playerId) {
        return resetSlot(playerId, CooldownScope.GLOBAL, CooldownScope.GLOBAL.name());
    }

    /** Removes every cooldown and request record for one player. */
    public int resetPlayer(String playerId) {
        if (playerId == null || playerId.isEmpty()) {
            throw new IllegalArgumentException("playerId must not be blank");
        }
        int stripe = stripeIndex(playerId);
        ReentrantLock lock = locks[stripe];
        lock.lock();
        try {
            int removed = 0;
            HashMap<String, CooldownEntry> map = stripeMaps[stripe];
            String prefix = playerId + '\u0000';
            for (String key : new ArrayList<String>(map.keySet())) {
                if (key.startsWith(prefix) && map.remove(key) != null) {
                    metrics.trackedEntryCount().decrementAndGet();
                    removed++;
                }
            }
            return removed;
        } finally {
            lock.unlock();
        }
    }

    /** Removes all entries. Intended for tests, reloads and shutdown. */
    public int resetAll() {
        for (ReentrantLock lock : locks) {
            lock.lock();
        }
        try {
            int size = 0;
            for (HashMap<String, CooldownEntry> map : stripeMaps) {
                size += map.size();
                map.clear();
            }
            metrics.trackedEntryCount().set(0L);
            return size;
        } finally {
            for (int i = locks.length - 1; i >= 0; i--) {
                locks[i].unlock();
            }
        }
    }

    /**
     * Best-effort removal of expired and internally inconsistent entries. Safe to call from a
     * game tick; locks are attempted without blocking other arbitrations.
     */
    public int purgeExpired(long nowNanos) {
        int removed = 0;
        for (int stripe = 0; stripe < locks.length; stripe++) {
            ReentrantLock lock = locks[stripe];
            if (!lock.tryLock()) {
                continue;
            }
            try {
                HashMap<String, CooldownEntry> map = stripeMaps[stripe];
                Iterator<Map.Entry<String, CooldownEntry>> iterator = map.entrySet().iterator();
                while (iterator.hasNext()) {
                    Map.Entry<String, CooldownEntry> mapEntry = iterator.next();
                    CooldownEntry current = mapEntry.getValue();
                    if (!current.consistent() || current.remainingAt(nowNanos) == 0L) {
                        iterator.remove();
                        metrics.trackedEntryCount().decrementAndGet();
                        removed++;
                    }
                }
            } finally {
                lock.unlock();
            }
        }
        return removed;
    }

    private boolean resetSlot(String playerId, CooldownScope scope, String id) {
        if (playerId == null || playerId.isEmpty() || scope == null || id == null || id.isEmpty()) {
            return false;
        }
        String key = slotStorageKey(playerId, scope, id);
        int stripe = stripeIndex(playerId);
        ReentrantLock lock = locks[stripe];
        lock.lock();
        try {
            if (stripeMaps[stripe].remove(key) != null) {
                metrics.trackedEntryCount().decrementAndGet();
                return true;
            }
            return false;
        } finally {
            lock.unlock();
        }
    }

    private ArbitrationResult arbitrateLocked(CastRequest request, long nowNanos, String playerId,
                                              String skillId,
                                              HashMap<String, CooldownEntry> entries,
                                              int stripe) {
        int[] sanitized = new int[] {0};
        int repaired = 0;
        List<PlannedSlot> plans = new ArrayList<PlannedSlot>();
        Set<String> seenKeys = new HashSet<String>();

        String requestId = request.getRequestId();
        if (requestId != null) {
            if (requestId.isEmpty()) {
                sanitized[0]++;
                metrics.recordSanitized(stripe);
            } else {
                long requestTtl = request.getDedupeTtlNanos() < 0L
                        ? this.requestTtlNanos
                        : request.getDedupeTtlNanos();
                String requestSlotId = "REQUEST:" + requestId;
                String requestKey = storageKey(playerId, requestSlotId);
                String requestDisplayKey = displayKey(playerId, requestSlotId);
                CooldownEntry requestEntry = entries.get(requestKey);
                PlannedSlot requestPlan;
                if (requestEntry != null && requestEntry.consistent()
                        && requestEntry.activeAt(nowNanos)) {
                    return ArbitrationResult.rejected(RejectionCode.DUPLICATE_REQUEST, playerId,
                            skillId, requestDisplayKey, null, requestId,
                            requestEntry.remainingAt(nowNanos), sanitized[0], repaired,
                            "Duplicate requestId is still within its deduplication window");
                }
                if (requestEntry != null && !requestEntry.consistent()) {
                    if (entries.remove(requestKey) != null) {
                        metrics.trackedEntryCount().decrementAndGet();
                    }
                    repaired++;
                    metrics.recordRepaired(stripe);
                    requestPlan = new PlannedSlot(requestKey, requestDisplayKey, null, requestId,
                            sanitizeDuration(requestTtl, sanitized, stripe), null);
                } else if (requestEntry != null) {
                    requestPlan = new PlannedSlot(requestKey, requestDisplayKey, null, requestId,
                            sanitizeDuration(requestTtl, sanitized, stripe), requestEntry);
                } else {
                    requestPlan = new PlannedSlot(requestKey, requestDisplayKey, null, requestId,
                            sanitizeDuration(requestTtl, sanitized, stripe), null);
                }
                plans.add(requestPlan);
                seenKeys.add(requestKey);
            }
        }

        Blocker bestBlocker = null;
        for (CooldownClaim claim : request.getClaims()) {
            if (claim == null || claim.getScope() == null || claim.getId() == null
                    || claim.getId().trim().isEmpty()) {
                return ArbitrationResult.invalid(playerId, skillId,
                        "Cooldown claim has a null scope or blank id");
            }

            long baseDuration = claim.getBaseCooldownNanos();
            if (baseDuration < 0L) {
                baseDuration = 0L;
                sanitized[0]++;
                metrics.recordSanitized(stripe);
            } else if (baseDuration > maxCooldownNanos) {
                baseDuration = maxCooldownNanos;
                sanitized[0]++;
                metrics.recordSanitized(stripe);
            }

            long duration = applyReductions(claim, baseDuration, sanitized, stripe);
            if (duration < 0L) {
                duration = 0L;
            } else if (duration > maxCooldownNanos) {
                duration = maxCooldownNanos;
            }

            String slotId = claim.getScope().name() + ':' + claim.getId();
            String key = storageKey(playerId, slotId);
            String displayKey = displayKey(playerId, slotId);
            if (!seenKeys.add(key)) {
                return ArbitrationResult.invalid(playerId, skillId,
                        "Duplicate cooldown slot in one request: " + displayKey);
            }

            PlannedSlot plan = new PlannedSlot(key, displayKey, claim.getScope(), claim.getId(),
                    duration, null);
            plans.add(plan);

            CooldownEntry existing = entries.get(key);
            if (existing == null) {
                continue;
            }

            if (!existing.consistent()) {
                if (entries.remove(key) != null) {
                    metrics.trackedEntryCount().decrementAndGet();
                }
                repaired++;
                metrics.recordRepaired(stripe);
                continue;
            }

            long remaining = existing.remainingAt(nowNanos);
            if (remaining > 0L) {
                Blocker blocker = new Blocker(displayKey, claim.getScope(), claim.getId(),
                        remaining);
                if (bestBlocker == null || compareBlockers(blocker, bestBlocker) < 0) {
                    bestBlocker = blocker;
                }
            } else {
                plan.reusableEntry = existing;
            }
        }

        if (bestBlocker != null) {
            RejectionCode code;
            switch (bestBlocker.scope) {
                case SKILL:
                    code = RejectionCode.SKILL_COOLDOWN;
                    break;
                case SHARED_GROUP:
                    code = RejectionCode.SHARED_GROUP_COOLDOWN;
                    break;
                default:
                    code = RejectionCode.GLOBAL_COOLDOWN;
                    break;
            }
            return ArbitrationResult.rejected(code, playerId, skillId, bestBlocker.key,
                    bestBlocker.scope, bestBlocker.id, bestBlocker.remainingNanos, sanitized[0],
                    repaired, "Cast blocked by active cooldown slot");
        }

        int newEntryCount = 0;
        long largestAppliedDuration = 0L;
        for (PlannedSlot plan : plans) {
            if (plan.reusableEntry == null) {
                newEntryCount++;
            }
            if (plan.scope != null && plan.duration > largestAppliedDuration) {
                largestAppliedDuration = plan.duration;
            }
        }

        if (newEntryCount > 0 && !reserveCapacity(newEntryCount)) {
            return ArbitrationResult.rejected(RejectionCode.CAPACITY_EXCEEDED, playerId, skillId,
                    plans.get(0).displayKey, null, plans.get(0).id, 0L, sanitized[0], repaired,
                    "Cooldown entry hard limit (" + maxEntries + ") reached");
        }

        for (PlannedSlot plan : plans) {
            if (plan.reusableEntry != null) {
                plan.reusableEntry.restart(nowNanos, plan.duration);
            } else {
                entries.put(plan.key, new CooldownEntry(nowNanos, plan.duration));
            }
        }

        return ArbitrationResult.allowed(playerId, skillId, largestAppliedDuration, sanitized[0],
                repaired);
    }

    private long sanitizeDuration(long duration, int[] sanitized, int stripe) {
        if (duration < 0L) {
            sanitized[0]++;
            metrics.recordSanitized(stripe);
            return 0L;
        }
        if (duration > maxCooldownNanos) {
            sanitized[0]++;
            metrics.recordSanitized(stripe);
            return maxCooldownNanos;
        }
        return duration;
    }

    private long normalizePositiveDuration(long duration, int stripe) {
        if (duration < 0L) {
            metrics.recordSanitized(stripe);
            return 0L;
        }
        if (duration > maxCooldownNanos) {
            metrics.recordSanitized(stripe);
            return maxCooldownNanos;
        }
        return duration;
    }

    private long applyReductions(CooldownClaim claim, long baseDuration, int[] sanitized,
                                  int stripe) {
        CooldownReduction[] reductions = claim.reductionsArray();
        if (reductions.length == 0 || baseDuration == 0L) {
            return baseDuration;
        }

        double factor;
        if (reductionStacking == ReductionStacking.MULTIPLICATIVE_PERCENT) {
            factor = 1.0d;
            for (CooldownReduction reduction : reductions) {
                double percent = sanitizePercent(reduction, sanitized, stripe);
                if (factor > 0.0d) {
                    factor *= Math.max(0.0d, 1.0d - percent / 100.0d);
                }
            }
        } else {
            double totalPercent = 0.0d;
            for (CooldownReduction reduction : reductions) {
                double percent = sanitizePercent(reduction, sanitized, stripe);
                if (totalPercent < 100.0d) {
                    totalPercent += percent;
                    if (!Double.isFinite(totalPercent) || totalPercent >= 100.0d) {
                        totalPercent = 100.0d;
                    }
                }
            }
            if (totalPercent >= 100.0d) {
                    totalPercent = 100.0d;
            }
            factor = Math.max(0.0d, 1.0d - totalPercent / 100.0d);
        }

        double scaled = baseDuration * factor;
        if (!Double.isFinite(scaled) || scaled <= 0.0d) {
            return 0L;
        }
        long result = (long) Math.floor(scaled);
        if (result < 0L) {
            return 0L;
        }
        return Math.min(result, baseDuration);
    }

    private double sanitizePercent(CooldownReduction reduction, int[] sanitized, int stripe) {
        if (reduction == null) {
            sanitized[0]++;
            metrics.recordSanitized(stripe);
            return 0.0d;
        }
        double percent = reduction.getPercent();
        if (!Double.isFinite(percent) || percent < 0.0d) {
            sanitized[0]++;
            metrics.recordSanitized(stripe);
            return 0.0d;
        }
        if (percent > 100.0d) {
            sanitized[0]++;
            metrics.recordSanitized(stripe);
            return 100.0d;
        }
        return percent;
    }

    private boolean reserveCapacity(int count) {
        AtomicLong used = metrics.trackedEntryCount();
        while (true) {
            long current = used.get();
            long required = current + count;
            if (required > maxEntries) {
                return false;
            }
            if (used.compareAndSet(current, required)) {
                return true;
            }
        }
    }

    private int stripeIndex(String playerId) {
        return Math.floorMod(playerId.hashCode(), locks.length);
    }

    private static int compareBlockers(Blocker left, Blocker right) {
        int byRemaining = Long.compare(right.remainingNanos, left.remainingNanos);
        if (byRemaining != 0) {
            return byRemaining;
        }
        int byScope = Integer.compare(scopePriority(left.scope), scopePriority(right.scope));
        if (byScope != 0) {
            return byScope;
        }
        return left.key.toString().compareTo(right.key.toString());
    }

    private static int scopePriority(CooldownScope scope) {
        if (scope == CooldownScope.GLOBAL) {
            return 0;
        }
        if (scope == CooldownScope.SHARED_GROUP) {
            return 1;
        }
        return 2;
    }

    private void emitEvent(ArbitrationResult result, long nowNanos) {
        if (observer == CooldownObserver.NO_OP) {
            return;
        }
        CooldownEvent.Type type;
        if (!result.isAllowed()) {
            switch (result.getCode()) {
                case INVALID_REQUEST:
                    type = CooldownEvent.Type.INVALID_REQUEST;
                    break;
                case CAPACITY_EXCEEDED:
                    type = CooldownEvent.Type.CAPACITY_EXCEEDED;
                    break;
                case DUPLICATE_REQUEST:
                    type = CooldownEvent.Type.DUPLICATE_REQUEST;
                    break;
                default:
                    type = CooldownEvent.Type.REJECTED;
                    break;
            }
        } else if (result.getSanitizedInputs() > 0 || result.getRepairedEntries() > 0) {
            type = result.getRepairedEntries() > 0
                    ? CooldownEvent.Type.STATE_REPAIRED
                    : CooldownEvent.Type.INPUT_SANITIZED;
        } else {
            return;
        }

        CooldownEvent event = new CooldownEvent(type, nowNanos, result.getPlayerId(),
                result.getSkillId(), result.getBlockingKey(), result.getCode(),
                result.getRemainingNanos(), result.getMessage());
        try {
            observer.onCooldownEvent(event);
        } catch (RuntimeException ignored) {
            metrics.recordObserverError();
        }
    }

    private static final class PlannedSlot {
        private final String key;
        private final String displayKey;
        private final CooldownScope scope;
        private final String id;
        private long duration;
        private CooldownEntry reusableEntry;

        private PlannedSlot(String key, String displayKey, CooldownScope scope, String id,
                            long duration,
                           CooldownEntry reusableEntry) {
            this.key = key;
            this.displayKey = displayKey;
            this.scope = scope;
            this.id = id;
            this.duration = duration;
            this.reusableEntry = reusableEntry;
        }
    }

    private static final class Blocker {
        private final String key;
        private final CooldownScope scope;
        private final String id;
        private final long remainingNanos;

        private Blocker(String key, CooldownScope scope, String id, long remainingNanos) {
            this.key = key;
            this.scope = scope;
            this.id = id;
            this.remainingNanos = remainingNanos;
        }
    }

    /** Configuration builder. */
    public static final class Builder {
        private int maxEntries = DEFAULT_MAX_ENTRIES;
        private int lockStripes = DEFAULT_LOCK_STRIPES;
        private long maxCooldownNanos = DEFAULT_MAX_COOLDOWN_NANOS;
        private long requestTtlNanos = DEFAULT_REQUEST_TTL_NANOS;
        private ReductionStacking reductionStacking = ReductionStacking.ADDITIVE_PERCENT;
        private CooldownObserver observer = CooldownObserver.NO_OP;

        private static Builder defaults() {
            return new Builder();
        }

        public Builder maxEntries(int maxEntries) {
            if (maxEntries < 1) {
                throw new IllegalArgumentException("maxEntries must be positive");
            }
            this.maxEntries = maxEntries;
            return this;
        }

        public Builder lockStripes(int lockStripes) {
            if (lockStripes < 1) {
                throw new IllegalArgumentException("lockStripes must be positive");
            }
            this.lockStripes = lockStripes;
            return this;
        }

        public Builder maxCooldownNanos(long maxCooldownNanos) {
            if (maxCooldownNanos <= 0L) {
                throw new IllegalArgumentException("maxCooldownNanos must be positive");
            }
            this.maxCooldownNanos = maxCooldownNanos;
            return this;
        }

        public Builder requestTtlNanos(long requestTtlNanos) {
            if (requestTtlNanos < 0L) {
                throw new IllegalArgumentException("requestTtlNanos must not be negative");
            }
            this.requestTtlNanos = requestTtlNanos;
            return this;
        }

        public Builder reductionStacking(ReductionStacking reductionStacking) {
            if (reductionStacking == null) {
                throw new IllegalArgumentException("reductionStacking must not be null");
            }
            this.reductionStacking = reductionStacking;
            return this;
        }

        public Builder observer(CooldownObserver observer) {
            this.observer = observer;
            return this;
        }

        public CooldownArbitrator build() {
            return new CooldownArbitrator(this);
        }
    }
}
