package org.avium.dialer

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModelProvider
import org.avium.dialer.data.DialerTab
import org.avium.dialer.ui.dialer.DialerScreen
import org.avium.dialer.ui.theme.AviumDialerTheme
import org.avium.dialer.viewmodel.DialerViewModel

class DialerActivity : ComponentActivity() {

    private lateinit var viewModel: DialerViewModel

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.onResumeRefresh()
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onResumeRefresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(this)[DialerViewModel::class.java]
        handleIncomingIntent(intent)

        setContent {
            AviumDialerTheme {
                DialerScreen(
                    viewModel = viewModel,
                    onRequestDefaultDialer = ::requestDefaultDialerRole,
                    onRequestPermissions = ::requestRequiredPermissions,
                    onReturnToCall = ::openInCallActivity,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResumeRefresh()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action

        when (intent.getStringExtra(EXTRA_INITIAL_TAB)) {
            TAB_FAVORITES -> viewModel.selectTab(DialerTab.FAVORITES)
            TAB_RECENTS -> viewModel.selectTab(DialerTab.RECENTS)
            TAB_CONTACTS -> viewModel.selectTab(DialerTab.CONTACTS)
        }

        if (intent.getBooleanExtra(EXTRA_OPEN_DIALPAD, false)) {
            viewModel.openDialpad()
        }

        when (action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data != null && data.scheme == "tel") {
                    val number = data.schemeSpecificPart?.trim().orEmpty()
                    viewModel.openDialpad(number)
                } else if (intent.type == CallLog.Calls.CONTENT_TYPE) {
                    viewModel.selectTab(DialerTab.RECENTS)
                } else if (action == Intent.ACTION_DIAL) {
                    viewModel.openDialpad()
                }
            }
            Intent.ACTION_CALL_BUTTON -> {
                viewModel.openDialpad()
            }
        }
    }

    private fun requestDefaultDialerRole() {
        val roleManager = getSystemService(RoleManager::class.java) ?: return
        if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
            !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
        ) {
            runCatching {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER))
            }
        }
    }

    private fun requestRequiredPermissions() {
        val perms = buildList {
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CALL_LOG)
            add(Manifest.permission.WRITE_CALL_LOG)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_PHONE_NUMBERS)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun openInCallActivity() {
        val inCallIntent = Intent(this, InCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        runCatching { startActivity(inCallIntent) }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val EXTRA_OPEN_DIALPAD = "extra_open_dialpad"
        const val TAB_FAVORITES = "favorites"
        const val TAB_RECENTS = "recents"
        const val TAB_CONTACTS = "contacts"
    }
}
