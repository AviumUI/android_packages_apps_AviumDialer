package org.avium.dialer

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.ContactsContract
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.ui.incall.InCallScreen
import org.avium.dialer.ui.theme.AviumDialerTheme

class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val uiState by CallManager.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.primaryCall?.status) {
                val status = uiState.primaryCall?.status
                if (status == null) {
                    finishAndRemoveTask()
                } else if (status == CallStatus.DISCONNECTED) {
                    delay(700L)
                    if (CallManager.uiState.value.primaryCall == null ||
                        CallManager.uiState.value.primaryCall?.status == CallStatus.DISCONNECTED
                    ) {
                        finishAndRemoveTask()
                    }
                }
            }

            AviumDialerTheme(darkTheme = true) {
                InCallScreen(
                    state = uiState,
                    onAddCallClick = ::openDialpadForAddCall,
                    onOpenContactsClick = ::openContactsApp,
                )
            }
        }
    }

    private fun openDialpadForAddCall() {
        val intent = Intent(this, DialerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(DialerActivity.EXTRA_OPEN_DIALPAD, true)
        }
        runCatching { startActivity(intent) }
    }

    private fun openContactsApp() {
        val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(intent) }
    }
}
