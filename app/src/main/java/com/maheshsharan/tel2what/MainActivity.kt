package com.maheshsharan.tel2what

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.os.bundleOf
import androidx.core.view.updatePadding
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.maheshsharan.tel2what.databinding.ActivityMainBinding
import com.maheshsharan.tel2what.ui.importpack.TelegramImportFragment
import com.maheshsharan.tel2what.ui.importpack.TelegramLink

class MainActivity : AppCompatActivity() {

    companion object {
        const val PREFS = "tel2what_prefs"
        const val KEY_ONBOARDING_DONE = "onboarding_complete"
        private val TOP_LEVEL = setOf(R.id.homeFragment, R.id.storageManagementFragment, R.id.settingsFragment)
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var navController: NavController

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHost.navController
        val graph = navController.navInflater.inflate(R.navigation.nav_graph)
        val onboarded = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDING_DONE, false)
        graph.setStartDestination(if (onboarded) R.id.homeFragment else R.id.onboardingFragment)
        navController.setGraph(graph, null) // restores the saved back stack after recreation

        binding.bottomNavigation.setupWithNavController(navController)
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val showBar = destination.id in TOP_LEVEL
            binding.bottomNavigation.visibility = if (showBar) View.VISIBLE else View.GONE
            binding.bottomNavDivider.visibility = if (showBar) View.VISIBLE else View.GONE
            ViewCompat.requestApplyInsets(binding.root)
        }

        // Edge-to-edge: pad content away from system bars and the keyboard. The bottom bar
        // pads itself for the navigation bar, so the content only needs it when the bar is hidden.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomBarShown = binding.bottomNavigation.visibility == View.VISIBLE
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.navHostFragment.updatePadding(
                bottom = when {
                    ime.bottom > 0 -> ime.bottom
                    bottomBarShown -> 0
                    else -> bars.bottom
                }
            )
            insets
        }

        if (savedInstanceState == null) openSharedLink(intent)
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
