package io.github.shabanshaban.peelreveal

import android.content.Context
import android.content.SharedPreferences

/** Uses application preferences without retaining an Activity or any global account ID. */
class SharedPreferencesPeelFeatureStore(
    private val preferences: SharedPreferences,
) : PeelFeatureStore {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences("peel_reveal_features", Context.MODE_PRIVATE),
    )

    override fun isRevealed(accountKey: String, featureKey: String): Boolean =
        preferences.getBoolean(key(accountKey, featureKey), false)

    override fun markRevealed(accountKey: String, featureKey: String) {
        preferences.edit().putBoolean(key(accountKey, featureKey), true).apply()
    }

    /** Explicit reset for a single feature/account, useful in the demo or a debug menu. */
    fun forgetFeature(accountKey: String, featureKey: String) {
        preferences.edit().remove(key(accountKey, featureKey)).apply()
    }

    private fun key(accountKey: String, featureKey: String): String {
        require(accountKey.isNotBlank() && featureKey.isNotBlank())
        // Length prefixes avoid collisions even if caller IDs contain separators.
        return "seen:${accountKey.length}:$accountKey:${featureKey.length}:$featureKey"
    }
}
