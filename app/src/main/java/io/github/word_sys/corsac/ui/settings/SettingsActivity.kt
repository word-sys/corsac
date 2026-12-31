// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ActivitySettingsBinding
import io.github.word_sys.corsac.ui.anim.CorsacMotion
import io.github.word_sys.corsac.ui.insets.EdgeToEdgeHelper

interface SettingsTitleProvider {
    fun getSettingsTitle(context: Context): CharSequence
}

class SettingsActivity :
    AppCompatActivity(),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {
    private lateinit var binding: ActivitySettingsBinding
    private lateinit var backCallback: OnBackPressedCallback
    private var appliedThemePalette: AppThemePalette = AppThemePalette.LIGHT
    private var appliedThemeSignature: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        appliedThemePalette = ThemeController.applySavedActivityTheme(this)
        appliedThemeSignature = ThemeController.getActiveThemeSignature(this)
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        EdgeToEdgeHelper.applyEdgeToEdgeInsets(
            window = window,
            rootView = binding.settingsRoot,
            includeIme = true,
        )

        applyChromeTokens(ThemeController.activeTokens(this))

        binding.settingsToolbar.setNavigationOnClickListener { handleBackNavigation() }
        backCallback = onBackPressedDispatcher.addCallback(this, enabled = false) {
            handleBackNavigation()
        }
        supportFragmentManager.addOnBackStackChangedListener { syncToolbarTitle() }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, MainSettingsFragment())
                .commit()
        }
        syncToolbarTitle()
    }

    internal fun applyChromeTokens(tokens: ResolvedThemeTokens) {
        ThemeApplier.applySystemBars(window, tokens)
        binding.settingsRoot.setBackgroundColor(tokens.bg)
        binding.settingsToolbar.setBackgroundColor(tokens.bg)
        binding.settingsToolbar.setTitleTextColor(tokens.textPrimary)
        binding.settingsToolbar.navigationIcon?.setTint(tokens.textPrimary)
    }

    override fun onResume() {
        super.onResume()
        if (ThemeController.getAppThemePalette(this) != appliedThemePalette ||
            ThemeController.getActiveThemeSignature(this) != appliedThemeSignature
        ) {
            recreate()
        }
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference,
    ): Boolean {
        val className = pref.fragment ?: return false
        val fragment = supportFragmentManager.fragmentFactory.instantiate(classLoader, className)
        fragment.arguments = pref.extras
        openSubScreen(fragment, pref.title)
        return true
    }

    fun openSubScreen(fragment: Fragment, title: CharSequence? = null) {
        supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                R.anim.corsac_activity_enter,
                R.anim.corsac_activity_exit,
                R.anim.corsac_activity_pop_enter,
                R.anim.corsac_activity_pop_exit,
            )
            .replace(R.id.settings_container, fragment)
            .addToBackStack(title?.toString())
            .commit()
        if (title != null) {
            binding.settingsToolbar.title = title
        }
    }

    private fun handleBackNavigation() {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStack()
        } else {
            finish()
            applyExitTransition(this)
        }
    }

    private fun syncToolbarTitle() {
        val current = supportFragmentManager.findFragmentById(R.id.settings_container)
        val backStackCount = supportFragmentManager.backStackEntryCount
        if (::backCallback.isInitialized) {
            backCallback.isEnabled = backStackCount > 0
        }
        val backStackName = if (backStackCount > 0) {
            supportFragmentManager.getBackStackEntryAt(backStackCount - 1).name
        } else {
            null
        }
        binding.settingsToolbar.title = (current as? SettingsTitleProvider)?.getSettingsTitle(this)
            ?: backStackName
            ?: getString(R.string.settings_title)
    }

    companion object {
        fun createIntent(context: Context): Intent = Intent(context, SettingsActivity::class.java)

        fun applyEnterTransition(activity: Activity) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_OPEN,
                    R.anim.corsac_activity_enter,
                    R.anim.corsac_activity_exit,
                )
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(
                    R.anim.corsac_activity_enter,
                    R.anim.corsac_activity_exit,
                )
            }
        }

        fun applyExitTransition(activity: Activity) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                activity.overrideActivityTransition(
                    Activity.OVERRIDE_TRANSITION_CLOSE,
                    R.anim.corsac_activity_pop_enter,
                    R.anim.corsac_activity_pop_exit,
                )
            } else {
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(
                    R.anim.corsac_activity_pop_enter,
                    R.anim.corsac_activity_pop_exit,
                )
            }
        }

        fun applySharpPreferenceStyle(fragment: PreferenceFragmentCompat) {
            val context = fragment.requireContext()
            val tokens = ThemeController.activeTokens(context)
            fragment.view?.setBackgroundColor(tokens.bg)
            fragment.setDivider(ColorDrawable(tokens.divider))
            fragment.setDividerHeight(
                context.resources.getDimensionPixelSize(R.dimen.chrome_hairline),
            )
            fragment.listView?.itemAnimator = CorsacMotion.createSharpItemAnimator()
        }
    }
}
