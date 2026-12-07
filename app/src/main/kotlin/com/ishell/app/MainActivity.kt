// SPDX-License-Identifier: GPL-3.0-or-later

package com.ishell.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.media3.common.util.UnstableApi
import com.ishell.app.ui.PlayerScreen
import com.ishell.coreffi.IshellCore

private const val TAG = "MainActivity"

@UnstableApi // PlayerViewModel is @UnstableApi (see its own KDoc).
class MainActivity : ComponentActivity() {

    private val viewModel: PlayerViewModel by viewModels()

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op either way */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i(TAG, "ishell-core version: ${IshellCore.version()}")

        // targetSdk 37 forces edge-to-edge regardless; call it explicitly so we own the
        // system bar styling instead of getting whatever default triggered content being
        // drawn from y=0 under the status bar (review bug #1) -- PlayerScreen's root
        // handles the resulting inset padding itself via WindowInsets.safeDrawing.
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            PlayerScreen(viewModel = viewModel)
        }
    }
}
