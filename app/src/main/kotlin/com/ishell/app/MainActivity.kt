// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.util.UnstableApi
import com.ishell.app.ui.IshellApp
import com.ishell.app.ui.theme.IshellTokens
import com.ishell.coreffi.IshellCore
import kotlinx.coroutines.flow.MutableSharedFlow

private const val TAG = "MainActivity"

@UnstableApi // PlayerViewModel is @UnstableApi (see its own KDoc).
class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op either way */ }

    private val typedChars = MutableSharedFlow<Char>(extraBufferCapacity = 64)

    /**
     * Keys of a physical keyboard nothing on screen wanted: `:` opens the
     * command line, as in vim. It's also the only way to type `:unlock`,
     * since a locked app takes no touch.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val char = event.unicodeChar.toChar()
        if (event.isCtrlPressed || event.isAltPressed || char.isISOControl()) return super.onKeyDown(keyCode, event)
        typedChars.tryEmit(char)
        return true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(TAG, "ishell-core version: ${IshellCore.version()}")

        // targetSdk 37 forces edge-to-edge regardless; call it explicitly so we own the
        // system bar styling instead of getting whatever default triggered content being
        // drawn from y=0 under the status bar (review bug #1) -- IshellApp's root
        // handles the resulting inset padding itself via WindowInsets.safeDrawing.
        // SystemBarStyle.dark: every theme is dark, so the bar icons are light; the bars
        // take the saved theme's `bg` from the first frame, and IshellApp's
        // SystemBarsFollowTheme repeats this whenever the theme (or its preview) changes.
        val bg = IshellTokens.forTheme((application as IshellApplication).configStore.current.theme).bg.toArgb()
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(bg), navigationBarStyle = SystemBarStyle.dark(bg))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            IshellApp(playerViewModel = viewModel, typedChars = typedChars)
        }
    }
}
