package com.geckolens

internal enum class HunterReward(val xp: Int) {
    AUDIT(25), WALLET_SIGN(50), PRICE_ALERT(15),
}

internal enum class HunterRank(val label: String, val threshold: Int) {
    SCOUT("Scout", 0), TRACKER("Tracker", 100), RUG_HUNTER("Rug Hunter", 250), APEX_SEEKER("Apex Seeker", 500),
}

internal data class HunterProgress(val xp: Int = 0, val scannedCount: Int = 0, val reward: HunterReward? = null) {
    val rank get() = HunterRank.entries.last { xp >= it.threshold }
    val nextRank get() = HunterRank.entries.getOrNull(rank.ordinal + 1)
    val fraction get() = nextRank?.let { (xp - rank.threshold).toFloat() / (it.threshold - rank.threshold) } ?: 1f

    fun earn(reward: HunterReward) = copy(
        xp = xp + reward.xp,
        scannedCount = scannedCount + if (reward == HunterReward.AUDIT) 1 else 0,
        reward = reward,
    )
}
