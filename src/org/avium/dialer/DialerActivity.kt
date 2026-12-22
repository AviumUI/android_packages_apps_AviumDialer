package org.avium.dialer

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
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
        viewModel.onPermissionsResult()
        val corePerms = listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
        )
        val deniedCore = corePerms.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (deniedCore.isNotEmpty() && deniedCore.all { !shouldShowRequestPermissionRationale(it) }) {
            Toast.makeText(this, R.string.permissions_open_settings_hint, Toast.LENGTH_LONG).show()
            openAppDetailsSettings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        viewModel = ViewModelProvider(this)[DialerViewModel::class.java]
        handleIncomingIntent(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.requestCallPermissionEvent.collect {
                    requestRequiredPermissions()
                }
            }
        }

        setContent {
            AviumDialerTheme {
                DialerScreen(
                    viewModel = viewModel,
                    onRequestDefaultDialer = ::requestDefaultDialerRole,
                    onRequestPermissions = ::requestRequiredPermissions,
                    onReturnToCall = ::openInCallActivity,
                    onOpenCallingAccounts = ::openCallingAccountsSettings,
                    onOpenSystemBlockedNumbers = ::openSystemBlockedNumbers,
                    onOpenNetworkSettings = ::openNetworkSettings,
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

        if (intent.getBooleanExtra(EXTRA_OPEN_BLOCKED_MANAGER, false)) {
            viewModel.openBlockedManager()
        }

        when (action) {
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                val data = intent.data
                when {
                    data != null && data.scheme == "tel" -> {
                        val number = Uri.decode(data.schemeSpecificPart.orEmpty()).trim()
                        viewModel.openDialpad(number)
                    }
                    data != null && data.scheme == "voicemail" -> {
                        viewModel.callVoicemail()
                    }
                    data != null && data.scheme == "content" -> {
                        val resolved = resolvePhoneNumberFromContentUri(data)
                        if (!resolved.isNullOrBlank()) {
                            viewModel.openDialpad(resolved)
                        } else if (action == Intent.ACTION_DIAL) {
                            viewModel.openDialpad()
                        }
                    }
                    intent.type == CallLog.Calls.CONTENT_TYPE -> {
                        viewModel.selectTab(DialerTab.RECENTS)
                    }
                    action == Intent.ACTION_DIAL -> {
                        viewModel.openDialpad()
                    }
                }
            }
            Intent.ACTION_CALL_BUTTON -> {
                val telecom = getSystemService(TelecomManager::class.java)
                val inCall = runCatching { telecom?.isInCall == true }.getOrDefault(false)
                if (inCall) {
                    openInCallActivity()
                } else {
                    viewModel.openDialpad()
                }
            }
            ACTION_TOUCH_DIALER -> {
                viewModel.openDialpad()
            }
            ACTION_RECENT_CALLS -> {
                viewModel.selectTab(DialerTab.RECENTS)
            }
        }
    }

    private fun resolvePhoneNumberFromContentUri(uri: Uri): String? {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return runCatching {
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.trim() else null
            }
        }.getOrNull()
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
            add(Manifest.permission.WRITE_CONTACTS)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_PHONE_NUMBERS)
            add(Manifest.permission.ANSWER_PHONE_CALLS)
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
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

    private fun openCallingAccountsSettings() {
        val intent = Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(intent) }
    }

    private fun openSystemBlockedNumbers() {
        val telecom = getSystemService(TelecomManager::class.java) ?: return
        runCatching {
            val intent = telecom.createManageBlockedNumbersIntent()
            startActivity(intent)
        }
    }

    private fun openNetworkSettings() {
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

    private fun openAppDetailsSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(intent) }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val EXTRA_OPEN_DIALPAD = "extra_open_dialpad"
        const val EXTRA_OPEN_BLOCKED_MANAGER = "extra_open_blocked_manager"
        const val TAB_FAVORITES = "favorites"
        const val TAB_RECENTS = "recents"
        const val TAB_CONTACTS = "contacts"
        private const val ACTION_TOUCH_DIALER = "com.android.phone.action.TOUCH_DIALER"
        private const val ACTION_RECENT_CALLS = "com.android.phone.action.RECENT_CALLS"
    }
}
