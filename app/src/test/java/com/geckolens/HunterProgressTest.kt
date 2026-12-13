package com.geckolens

import org.junit.Assert.assertEquals
import org.junit.Test

class HunterProgressTest {
    @Test
    fun onlyCompletedAuditsIncreaseScanCountAndRewardsAccumulate() {
        val empty = HunterProgress()
        assertEquals(HunterRank.SCOUT, empty.rank)
        assertEquals(0f, empty.fraction, 0f)
        val progress = empty.earn(HunterReward.AUDIT).earn(HunterReward.WALLET_SIGN).earn(HunterReward.PRICE_ALERT)
        assertEquals(90, progress.xp)
        assertEquals(1, progress.scannedCount)
        assertEquals(HunterReward.PRICE_ALERT, progress.reward)
    }

    @Test
    fun rankChangesAtEveryThresholdAndApexStaysFull() {
        for (rank in HunterRank.entries.drop(1)) {
            assertEquals(rank, HunterProgress(rank.threshold).rank)
            assertEquals(HunterRank.entries[rank.ordinal - 1], HunterProgress(rank.threshold - 1).rank)
        }
        assertEquals(0f, HunterProgress(250).fraction, 0f)
        assertEquals(1f, HunterProgress(750).fraction, 0f)
        assertEquals(null, HunterProgress(750).nextRank)
    }
}
