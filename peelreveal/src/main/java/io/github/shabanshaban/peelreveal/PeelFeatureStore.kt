package io.github.shabanshaban.peelreveal

/** Local, synchronous seen-state storage. View callbacks run on the main thread. */
interface PeelFeatureStore {
    fun isRevealed(accountKey: String, featureKey: String): Boolean
    fun markRevealed(accountKey: String, featureKey: String)
}
