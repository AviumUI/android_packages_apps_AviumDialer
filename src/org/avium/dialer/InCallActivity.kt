package org.avium.dialer

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.ui.incall.InCallScreen
import org.avium.dialer.ui.theme.AviumDialerTheme

class InCallActivity : ComponentActivity() {

    private var showDialpadSignal by mutableIntStateOf(0)
    private var pendingAfterCameraPermission: (() -> Unit)? = null
    private var pendingAfterRecordPermission: (() -> Unit)? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingAfterCameraPermission
        pendingAfterCameraPermission = null
        if (granted) {
            action?.invoke()
        } else {
            val permanentlyDenied = !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            Toast.makeText(
                this,
                if (permanentlyDenied) R.string.permission_camera_permanently_denied else R.string.video_camera_permission_needed,
                Toast.LENGTH_LONG,
            ).show()
            if (permanentlyDenied) {
                openAppDetailsSettings()
            }
        }
    }

    private val recordPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingAfterRecordPermission
        pendingAfterRecordPermission = null
        if (granted) {
            action?.invoke()
        } else {
            val permanentlyDenied = !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
            Toast.makeText(
                this,
                if (permanentlyDenied) R.string.permission_mic_permanently_denied else R.string.incall_recording_permission_needed,
                Toast.LENGTH_LONG,
            ).show()
            if (permanentlyDenied) {
                openAppDetailsSettings()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setShowWhenLocked(true)
        setTurnScreenOn(true)

        if (intent?.getBooleanExtra(EXTRA_SHOW_DIALPAD, false) == true) {
            showDialpadSignal++
        }

        setContent {
            val uiState by CallManager.uiState.collectAsStateWithLifecycle()
            var hadCall by remember { mutableStateOf(uiState.primaryCall != null) }

            val status = uiState.primaryCall?.status
            val isVideo = uiState.primaryCall?.isActiveFullVideoCall == true || uiState.primaryCall?.isShowingVideoCrbt == true
            val hasDisconnectError = uiState.pendingDisconnectError != null
            LaunchedEffect(status, isVideo, hasDisconnectError) {
                if (status == CallStatus.RINGING ||
                    status == CallStatus.SELECT_PHONE_ACCOUNT ||
                    isVideo
                ) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }

                if (status != null) {
                    hadCall = true
                }

                // Never auto-close while a call-failure explanation dialog is waiting for user acknowledgment.
                if (hasDisconnectError) {
                    return@LaunchedEffect
                }

                if (status == null) {
                    // Grace window on cold launch so we don't prematurely finish while Telecom attaches the call.
                    if (!hadCall) {
                        delay(350L)
                    }
                    val cur = CallManager.uiState.value
                    if (cur.primaryCall == null && cur.pendingDisconnectError == null) {
                        finishAndRemoveTask()
                    }
                } else if (status == CallStatus.DISCONNECTED) {
                    val holdMs = if (!uiState.primaryCall?.disconnectCauseLabel.isNullOrBlank()) 1400L else 800L
                    delay(holdMs)
                    val cur = CallManager.uiState.value
                    val latest = cur.primaryCall
                    if (cur.pendingDisconnectError == null &&
                        (latest == null || latest.status == CallStatus.DISCONNECTED)
                    ) {
                        finishAndRemoveTask()
                    }
                }
            }

            AviumDialerTheme(darkTheme = true) {
                InCallScreen(
                    state = uiState,
                    showDialpadSignal = showDialpadSignal,
                    onAddCallClick = ::openDialpadForAddCall,
                    onToggleRecordingClick = ::handleToggleRecording,
                    onRequestVideoClick = ::handleRequestVideoCall,
                    onAnswerAsVideoClick = ::handleAnswerAsVideo,
                    onAcceptVideoUpgrade = { callId ->
                        runWithCameraPermission { CallManager.respondVideoUpgrade(callId, true) }
                    },
                    onDismissDisconnectError = {
                        CallManager.dismissDisconnectError()
                        if (!CallManager.uiState.value.hasActiveCall) {
                            finishAndRemoveTask()
                        }
                    },
                    onOpenNetworkSettings = {
                        CallManager.dismissDisconnectError()
                        openNetworkSettings()
                        if (!CallManager.uiState.value.hasActiveCall) {
                            finishAndRemoveTask()
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SHOW_DIALPAD, false)) {
            showDialpadSignal++
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (CallManager.uiState.value.primaryCall?.status == CallStatus.RINGING &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        ) {
            CallManager.silenceRinger()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun runWithCameraPermission(action: () -> Unit) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            pendingAfterCameraPermission = action
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun handleToggleRecording() {
        val callId = CallManager.uiState.value.primaryCall?.id
        if (CallManager.uiState.value.isRecording ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        ) {
            CallManager.toggleRecording(callId)
        } else {
            pendingAfterRecordPermission = { CallManager.toggleRecording(callId) }
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun handleRequestVideoCall() {
        val callId = CallManager.uiState.value.primaryCall?.id
        runWithCameraPermission { CallManager.requestVideoUpgrade(callId) }
    }

    private fun handleAnswerAsVideo(callId: String) {
        runWithCameraPermission { CallManager.answerAsVideo(callId) }
    }

    private fun runAfterKeyguardUnlock(action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        action()
                    }
                },
            )
        } else {
            action()
        }
    }

    private fun openDialpadForAddCall() {
        runAfterKeyguardUnlock {
            val intent = Intent(this, DialerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(DialerActivity.EXTRA_OPEN_DIALPAD, true)
            }
            runCatching { startActivity(intent) }
        }
    }

    private fun openNetworkSettings() {
        runAfterKeyguardUnlock {
            val intents = listOf(
                Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            for (intent in intents) {
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                if (runCatching { startActivity(intent); true }.getOrDefault(false)) {
                    break
                }
            }
        }
    }

    private fun openAppDetailsSettings() {
        runAfterKeyguardUnlock {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            runCatching { startActivity(intent) }
        }
    }

    companion object {
        const val EXTRA_SHOW_DIALPAD = "extra_show_dialpad"
    }
}
