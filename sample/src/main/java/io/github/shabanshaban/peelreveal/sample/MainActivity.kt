package io.github.shabanshaban.peelreveal.sample

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.TextView
import android.widget.Switch
import android.widget.Toast
import io.github.shabanshaban.peelreveal.PeelRevealLayout
import io.github.shabanshaban.peelreveal.SharedPreferencesPeelFeatureStore

class MainActivity : Activity() {
    private lateinit var store: SharedPreferencesPeelFeatureStore
    private lateinit var covers: List<PeelRevealLayout>
    private var accountKey = "demo_account_a"
    private val featureKeys = listOf("sample_button_v1", "sample_image_v1", "sample_text_v1")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accountKey = savedInstanceState?.getString("account_key") ?: accountKey
        setContentView(R.layout.activity_main)
        store = SharedPreferencesPeelFeatureStore(this)
        covers = listOf(
            findViewById(R.id.buttonCover),
            findViewById(R.id.imageCover),
            findViewById(R.id.textCover),
        )
        findViewById<Switch>(R.id.soundToggle).apply {
            isChecked = savedInstanceState?.getBoolean("peel_sound_enabled") ?: true
            covers.forEach { it.soundEnabled = isChecked }
            setOnCheckedChangeListener { _, enabled ->
                covers.forEach { it.soundEnabled = enabled }
            }
        }
        findViewById<Button>(R.id.switchAccount).setOnClickListener {
            accountKey = if (accountKey == "demo_account_a") "demo_account_b" else "demo_account_a"
            bindCovers()
        }
        findViewById<Button>(R.id.resetDemo).setOnClickListener {
            featureKeys.forEach { store.forgetFeature(accountKey, it) }
            bindCovers()
        }
        listOf(R.id.actionButton, R.id.demoImage, R.id.demoText).forEach { id ->
            findViewById<View>(id).setOnClickListener {
                Toast.makeText(this, R.string.original_action, Toast.LENGTH_SHORT).show()
            }
        }
        applySystemInsets()
        bindCovers()
    }

    private fun bindCovers() {
        covers.zip(featureKeys).forEach { (cover, key) ->
            cover.bindFeature(key, accountKey, store)
        }
        val accountLabel = if (accountKey == "demo_account_a") "A" else "B"
        findViewById<TextView>(R.id.accountLabel).text = getString(R.string.current_account, accountLabel)
    }

    @Suppress("DEPRECATION")
    private fun applySystemInsets() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        val root = findViewById<View>(R.id.demoRoot)
        val padding = (20f * resources.displayMetrics.density).toInt()
        root.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(padding + bars.left, padding + bars.top, padding + bars.right, padding + bars.bottom)
            } else {
                view.setPadding(
                    padding + insets.systemWindowInsetLeft, padding + insets.systemWindowInsetTop,
                    padding + insets.systemWindowInsetRight, padding + insets.systemWindowInsetBottom,
                )
            }
            insets
        }
        root.requestApplyInsets()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("account_key", accountKey)
        outState.putBoolean("peel_sound_enabled", findViewById<Switch>(R.id.soundToggle).isChecked)
        super.onSaveInstanceState(outState)
    }
}
