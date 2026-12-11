package com.maheshsharan.tel2what

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.maheshsharan.tel2what.data.local.AppPreferences
import com.maheshsharan.tel2what.databinding.ActivityMainBinding
import com.maheshsharan.tel2what.ui.importpack.TelegramImportFragment
import com.maheshsharan.tel2what.ui.importpack.TelegramLink
import com.maheshsharan.tel2what.update.UpdateBottomSheetDialogFragment
import com.maheshsharan.tel2what.update.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    companion object {
        const val PREFS = AppPreferences.PREFS_NAME
        const val KEY_ONBOARDING_DONE = "onboarding_complete"
        private const val KEY_STARTUP_UPDATE_CHECKED = "startup_update_checked"
        private val TOP_LEVEL = setOf(R.id.homeFragment, R.id.storageManagementFragment, R.id.settingsFragment)
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController
    private var isTopLevel = true
    private var lastInsets: WindowInsetsCompat? = null
    private var startupUpdateChecked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        startupUpdateChecked = savedInstanceState?.getBoolean(KEY_STARTUP_UPDATE_CHECKED) == true
        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHost.navController
        val graph = navController.navInflater.inflate(R.navigation.nav_graph)
        val onboarded = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDING_DONE, false)
        graph.setStartDestination(if (onboarded) R.id.homeFragment else R.id.onboardingFragment)

        navController.addOnDestinationChangedListener { _, destination, _ ->
            isTopLevel = destination.id in TOP_LEVEL
            applyBottomInsets(binding.root)
            ViewCompat.requestApplyInsets(binding.root)
            if (destination.id == R.id.homeFragment && !startupUpdateChecked) {
                startupUpdateChecked = true
                checkForUpdatesAtStartup()
            }
        }
        navController.setGraph(graph, null) // restores the saved back stack after recreation

        binding.bottomNavigation.setupWithNavController(navController)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            lastInsets = insets
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            applyBottomInsets(view)
            insets
        }
        binding.root.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            applyBottomInsets(view)
        }

        if (savedInstanceState == null) {
            val manager = (application as Tel2WhatApplication).container.updateManager
            lifecycleScope.launch(Dispatchers.IO) { manager.cleanupStaleApks() }
            openSharedLink(intent)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_STARTUP_UPDATE_CHECKED, startupUpdateChecked)
    }

    private fun checkForUpdatesAtStartup() {
        val manager = (application as Tel2WhatApplication).container.updateManager
        lifecycleScope.launch {
            val result = manager.checkForUpdate(force = false)
            if (result is UpdateCheckResult.UpdateAvailable && canShowUpdateSheet()) {
                UpdateBottomSheetDialogFragment.newInstance(manualCheck = false)
                    .show(supportFragmentManager, UpdateBottomSheetDialogFragment.TAG)
            }
        }
    }

    private fun canShowUpdateSheet(): Boolean =
        navController.currentDestination?.id != R.id.onboardingFragment &&
            !supportFragmentManager.isStateSaved &&
            supportFragmentManager.findFragmentByTag(UpdateBottomSheetDialogFragment.TAG) == null

    /**
     * Pads only the portion of the IME or system bar that actually overlaps our root view.
     * Devices where windowSoftInputMode=adjustResize already shrinks the window have 0 overlap,
     * preventing double-padding from squeezing ScrollViews to zero height.
     */
    private fun applyBottomInsets(rootView: View) {
        val insets = lastInsets ?: return
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        val imeOpen = insets.isVisible(WindowInsetsCompat.Type.ime()) && ime.bottom > 0

        val showNavBar = isTopLevel && !imeOpen
        binding.bottomNavigation.isVisible = showNavBar
        binding.bottomNavDivider.isVisible = showNavBar

        val targetBottom = when {
            imeOpen -> overlapFromWindowBottom(rootView, ime.bottom)
            showNavBar -> 0
            else -> overlapFromWindowBottom(rootView, bars.bottom)
        }
        if (binding.navHostFragment.paddingBottom != targetBottom) {
            binding.navHostFragment.updatePadding(bottom = targetBottom)
        }
    }

    private fun overlapFromWindowBottom(view: View, insetBottom: Int): Int {
        if (view.height == 0 || insetBottom <= 0) return 0
        val decorHeight = view.rootView.height
        if (decorHeight == 0) return insetBottom
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        val viewBottom = loc[1] + view.height
        return (viewBottom - (decorHeight - insetBottom)).coerceAtLeast(0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSharedLink(intent)
    }

    /** Opens the import screen for a pack link shared to the app or opened from t.me. */
    private fun openSharedLink(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        if (TelegramLink.packName(text) == null) return
        navController.navigate(R.id.action_global_telegramImportFragment, bundleOf(TelegramImportFragment.ARG_LINK to text))
    }
}
