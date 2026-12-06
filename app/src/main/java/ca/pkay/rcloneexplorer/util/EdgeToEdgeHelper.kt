package ca.pkay.rcloneexplorer.util

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout

/**
 * Applies modern Edge-to-Edge transparent system bars with safe WindowInsets padding.
 */
object EdgeToEdgeHelper {

    @JvmStatic
    @JvmOverloads
    fun enable(activity: Activity, lightStatusBarOverride: Boolean? = null) {
        val window = activity.window ?: return
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val isDark = ActivityHelper.isDarkTheme(activity)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightStatusBarOverride ?: !isDark
        controller.isAppearanceLightNavigationBars = !isDark

        val contentRoot = activity.findViewById<View>(android.R.id.content) ?: return
        val firstChild = (contentRoot as? android.view.ViewGroup)?.getChildAt(0)
        if (firstChild is DrawerLayout) {
            // DrawerLayout handles system bar insets natively when fitsSystemWindows=true;
            // apply bottom navigation bar inset smoothly to its main content child if present.
            val mainContent = firstChild.getChildAt(0) ?: return
            val baseLeft = mainContent.paddingLeft
            val baseTop = mainContent.paddingTop
            val baseRight = mainContent.paddingRight
            val baseBottom = mainContent.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(mainContent) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
                )
                insets
            }
            ViewCompat.requestApplyInsets(mainContent)
        } else {
            val target = firstChild ?: contentRoot
            val baseLeft = target.paddingLeft
            val baseTop = target.paddingTop
            val baseRight = target.paddingRight
            val baseBottom = target.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(target) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
                )
                insets
            }
            ViewCompat.requestApplyInsets(target)
        }
    }
}
