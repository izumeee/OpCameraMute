package com.izumiapps.cameramute.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.izumiapps.cameramute.CameraSoundAssistApp
import com.izumiapps.cameramute.R
import com.izumiapps.cameramute.ui.theme.CameraMuteAssistTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(application as CameraSoundAssistApp)
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // 許可の画面では画面を離れた扱いにならないため、解決した理由はここで取り下げる。
            if (granted) viewModel.dismissTileNotice()
            viewModel.autoRefresh()
        }

    /** タイルから開かれ、理由と次の操作があるホームを出す。 */
    private var showHomeRequested by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.wantsHome()) showHomeRequested = true
    }

    private fun Intent.wantsHome(): Boolean = getBooleanExtra(EXTRA_SHOW_HOME, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 作り直し（回転など）では開いていた画面のままにし、まだ処理していない要求だけを引き継ぐ。
        showHomeRequested = savedInstanceState?.getBoolean(STATE_SHOW_HOME_REQUESTED) ?: intent.wantsHome()
        enableEdgeToEdge()

        setContent {
            CameraMuteAssistTheme {
                val uiState by viewModel.uiState.collectAsState()
                MainScreen(
                    uiState = uiState,
                    showHomeRequested = showHomeRequested,
                    onShowHomeHandled = { showHomeRequested = false },
                    onEnableAssist = viewModel::enableAssist,
                    onRestoreGenuine = viewModel::restoreGenuine,
                    onRefresh = viewModel::refresh,
                    onRequestShizukuPermission = viewModel::requestShizukuPermission,
                    onRequestNotificationPermission = {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                        ) openNotificationSettings()
                        else notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onOpenNotificationSettings = ::openNotificationSettings,
                    onOpenShizuku = { openShizukuApp() },
                    onOpenSoundSettings = ::openSoundSettings,
                    onAcceptSafety = viewModel::acceptSafety,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // タイル・通知・外部操作で値が変わっている可能性があるため、画面復帰時に再取得する。
        viewModel.autoRefresh()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) viewModel.dismissTileNotice()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_SHOW_HOME_REQUESTED, showHomeRequested)
    }

    private fun openSoundSettings() {
        try {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.sound_settings_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openNotificationSettings() {
        if (!launchNotificationSettings(packageName) { startActivity(it) }) {
            Toast.makeText(this, R.string.notification_settings_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun openShizukuApp() {
        val launchIntent = packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (launchIntent != null) {
            startActivity(launchIntent)
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=$SHIZUKU_PACKAGE".toUri()))
        }
    }

    companion object {
        /** 開いたときにホームを出す。 */
        private const val EXTRA_SHOW_HOME = "com.izumiapps.cameramute.extra.SHOW_HOME"
        private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val STATE_SHOW_HOME_REQUESTED = "showHomeRequested"

        /** 上に積まれた画面を閉じ、ホームを前面に出す。 */
        fun homeIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_SHOW_HOME, true)
    }
}
