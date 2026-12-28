package com.omuraisu.puffishssimplelevels.level;

import java.util.Collection;

public final class RefundCalculator {

    private RefundCalculator() {}

    public enum LevelMode {
        FINITE,
        INFINITY
    }

    public record LevelEntry(LevelMode mode, int spentPoints) {}

    /**
     * カスタムレベル状態から期待返金額を算出する。
     * FINITE は消費ポイントを合算し、INFINITY は 0 扱い。
     */
    public static int computeExpectedRefund(Collection<LevelEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return 0;
        }

        long total = 0L;
        for (LevelEntry entry : entries) {
            if (entry == null || entry.mode() != LevelMode.FINITE) {
                continue;
            }
            if (entry.spentPoints() > 0) {
                total += entry.spentPoints();
            }
        }

        if (total <= 0L) {
            return 0;
        }
        return total > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) total;
    }
}