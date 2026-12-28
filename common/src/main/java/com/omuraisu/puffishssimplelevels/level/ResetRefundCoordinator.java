package com.omuraisu.puffishssimplelevels.level;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ResetRefundCoordinator {

    private static final Set<String> IN_FLIGHT_KEYS = ConcurrentHashMap.newKeySet();

    private ResetRefundCoordinator() {}

    public enum ResetKind {
        BULK_RESET,
        SKILL_LOCK_SINGLE,
        ERASE_CATEGORY,
        ERASE_ON_DEATH
    }

    public record RefundPlan(
            int expectedRefund,
            int spentBefore,
            int deltaToApply,
            RefundMode mode
    ) {

        public enum RefundMode {
            ADDON_OWNS_COST_ZERO_IN_BASE,
            BASE_COST_MATCHES_EXPECTED,
            COMPENSATE_SPENT_DIFF
        }

        public static RefundPlan compute(int expectedRefund, int spentBefore, RefundMode mode) {
            int delta = switch (mode) {
                case ADDON_OWNS_COST_ZERO_IN_BASE -> expectedRefund;
                case BASE_COST_MATCHES_EXPECTED -> 0;
                case COMPENSATE_SPENT_DIFF -> expectedRefund - spentBefore;
            };
            return new RefundPlan(expectedRefund, spentBefore, delta, mode);
        }
    }

    public static String key(UUID playerId, String categoryId, long resetToken) {
        return playerId + ":" + categoryId + ":" + resetToken;
    }

    public static boolean shouldApplyRefund(ResetKind kind, RefundPlan plan, String idempotencyKey) {
        if (kind != ResetKind.BULK_RESET) {
            return false;
        }
        if (plan == null || plan.deltaToApply() <= 0) {
            return false;
        }
        return IN_FLIGHT_KEYS.add(idempotencyKey);
    }

    public static void clearKey(String idempotencyKey) {
        IN_FLIGHT_KEYS.remove(idempotencyKey);
    }
}