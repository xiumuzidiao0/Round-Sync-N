package ca.pkay.rcloneexplorer.util

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.annotation.IdRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout

/**
 * Applies modern Edge-to-Edge transparent system bars with safe WindowInsets padding
 * (avoiding double insets on DrawerLayout and supporting colored AppBars extending under the status bar).
 */
object EdgeToEdgeHelper {

    @JvmStatic
    @JvmOverloads
    fun enable(
        activity: Activity,
        lightStatusBarOverride: Boolean? = null,
        @IdRes coloredTopBarId: Int = View.NO_ID
    ) {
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

        val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val firstChild = contentRoot.getChildAt(0) ?: return

        if (firstChild is DrawerLayout) {
            // Prevent DrawerLayout's legacy fitsSystemWindows from double-padding children
            firstChild.fitsSystemWindows = false
            val mainContent = firstChild.getChildAt(0)
            val drawerPanel = firstChild.getChildAt(1)

            if (mainContent != null) {
                applyMainContentInsets(mainContent, coloredTopBarId)
            }
            if (drawerPanel != null) {
                drawerPanel.fitsSystemWindows = false
                val dLeft = drawerPanel.paddingLeft
                val dTop = drawerPanel.paddingTop
                val dRight = drawerPanel.paddingRight
                val dBottom = drawerPanel.paddingBottom
                ViewCompat.setOnApplyWindowInsetsListener(drawerPanel) { v, insets ->
                    val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                    v.setPadding(dLeft + bars.left, dTop + bars.top, dRight, dBottom + bars.bottom)
                    insets
                }
                ViewCompat.requestApplyInsets(drawerPanel)
            }
        } else {
            applyMainContentInsets(firstChild, coloredTopBarId)
        }
    }

    private fun applyMainContentInsets(root: View, @IdRes coloredTopBarId: Int) {
        val topBar = if (coloredTopBarId != View.NO_ID) root.findViewById<View>(coloredTopBarId) else null
        val baseLeft = root.paddingLeft
        val baseTop = root.paddingTop
        val baseRight = root.paddingRight
        val baseBottom = root.paddingBottom

        val barLeft = topBar?.paddingLeft ?: 0
        val barTop = topBar?.paddingTop ?: 0
        val barRight = topBar?.paddingRight ?: 0
        val barBottom = topBar?.paddingBottom ?: 0

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            if (topBar != null) {
                topBar.setPadding(barLeft, barTop + bars.top, barRight, barBottom)
                v.setPadding(
                    baseLeft + bars.left,
                    baseTop,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
                )
            } else {
                v.setPadding(
                    baseLeft + bars.left,
                    baseTop + bars.top,
                    baseRight + bars.right,
                    baseBottom + bars.bottom
                )
            }
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }
}
