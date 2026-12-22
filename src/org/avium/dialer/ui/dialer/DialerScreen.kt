package org.avium.dialer.ui.dialer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.DialerTab
import org.avium.dialer.data.SimAccountOption
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.telecom.InCallUiState
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.theme.AviumDialerColors
import org.avium.dialer.viewmodel.DialerViewModel

@Composable
fun DialerScreen(
    viewModel: DialerViewModel,
    onRequestDefaultDialer: () -> Unit,
    onRequestPermissions: () -> Unit,
    onReturnToCall: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val inCallState by CallManager.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.snackbarMessageRes.collect { resId ->
            snackbarHostState.showSnackbar(context.getString(resId))
        }
    }

    BackHandler(enabled = state.isDialpadOpen) {
        viewModel.closeDialpad()
    }

    BackHandler(enabled = !state.isDialpadOpen && state.searchQuery.isNotEmpty()) {
        viewModel.setSearchQuery("")
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )
        },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                // Top 28dp Floating Pill Search Bar
                ExpressiveSearchBar(
                    query = state.searchQuery,
                    onQueryChange = viewModel::setSearchQuery,
                    hasActiveCall = inCallState.hasActiveCall,
                    onReturnToCall = onReturnToCall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )

                // Live Active Call Banner
                AnimatedVisibility(
                    visible = inCallState.hasActiveCall,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut() + slideOutVertically { -it / 2 },
                ) {
                    ActiveCallReturnBanner(
                        inCallState = inCallState,
                        onClick = onReturnToCall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                // Default Phone App Prompt Banner
                AnimatedVisibility(visible = !state.isDefaultDialer) {
                    OnboardingBannerCard(
                        title = stringResource(R.string.set_default_phone_title),
                        description = stringResource(R.string.set_default_phone_desc),
                        actionLabel = stringResource(R.string.set_default_phone_action),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onAction = onRequestDefaultDialer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                // Runtime Permissions Banner
                AnimatedVisibility(visible = !state.hasRequiredPermissions) {
                    OnboardingBannerCard(
                        title = stringResource(R.string.permissions_required_title),
                        description = stringResource(R.string.permissions_required_desc),
                        actionLabel = stringResource(R.string.permissions_grant_action),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onAction = onRequestPermissions,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                // Main Tab Content
                AnimatedContent(
                    targetState = state.selectedTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f),
                    label = "dialer_tab_content",
                ) { tab ->
                    when (tab) {
                        DialerTab.FAVORITES -> FavoritesTab(
                            favorites = state.filteredFavorites,
                            onCallClick = { viewModel.initiateCall(it) },
                            onContactClick = { CallFormatting.openContactDetail(context, it.lookupUri) },
                        )
                        DialerTab.RECENTS -> RecentsTab(
                            callLogs = state.filteredCallLogs,
                            activeFilter = state.recentsFilter,
                            onSelectFilter = viewModel::setRecentsFilter,
                            onCallClick = { viewModel.initiateCall(it) },
                            onEntryClick = viewModel::openCallDetail,
                        )
                        DialerTab.CONTACTS -> ContactsTab(
                            contacts = state.filteredContacts,
                            onCallClick = { viewModel.initiateCall(it) },
                            onContactClick = { CallFormatting.openContactDetail(context, it.lookupUri) },
                            onAddContactClick = { CallFormatting.openAddContact(context, "") },
                        )
                    }
                }
            }

            // Floating Pill Navigation Bar + Expressive Squircle Dialpad FAB
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FloatingPillNavBar(
                        selectedTab = state.selectedTab,
                        onSelectTab = viewModel::selectTab,
                        modifier = Modifier.weight(1f),
                    )

                    AnimatedVisibility(
                        visible = !state.isDialpadOpen,
                        enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = 420f)) + fadeIn(),
                        exit = scaleOut() + fadeOut(),
                    ) {
                        FloatingActionButton(
                            onClick = { viewModel.openDialpad() },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            elevation = FloatingActionButtonDefaults.elevation(
                                defaultElevation = 4.dp,
                                pressedElevation = 8.dp,
                            ),
                            modifier = Modifier.size(60.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dialpad,
                                contentDescription = stringResource(R.string.open_dialpad),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }

            // Scrim behind Dialpad Sheet
            AnimatedVisibility(
                visible = state.isDialpadOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.34f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = viewModel::closeDialpad,
                        ),
                )
            }

            // Expressive MD3E Dialpad Bottom Sheet
            AnimatedVisibility(
                visible = state.isDialpadOpen,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                    initialOffsetY = { it },
                ) + fadeIn(),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                ) + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                DialpadSheet(
                    digits = state.dialpadInput,
                    t9Matches = state.t9Matches,
                    onDigitPress = viewModel::appendDialpadDigit,
                    onPasteDigits = viewModel::setDialpadInput,
                    onBackspace = viewModel::backspaceDialpad,
                    onClearAll = viewModel::clearDialpad,
                    onCallClick = { viewModel.initiateCall(it) },
                    onVoicemailLongPress = viewModel::callVoicemail,
                    onAddContact = { CallFormatting.openAddContact(context, it) },
                    onSendSms = { CallFormatting.openSms(context, it) },
                    onCopiedNotice = {
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.detail_number_copied))
                        }
                    },
                    onDismiss = viewModel::closeDialpad,
                )
            }
        }
    }

    // Call Detail Modal Sheet
    val selectedDetail: CallLogEntry? = state.selectedCallDetail
    if (selectedDetail != null) {
        CallDetailSheet(
            entry = selectedDetail,
            isBlocked = state.selectedCallIsBlocked,
            onDismiss = viewModel::closeCallDetail,
            onCall = { viewModel.initiateCall(it) },
            onMessage = { CallFormatting.openSms(context, it) },
            onAddOrViewContact = { entry ->
                if (!entry.lookupUri.isNullOrBlank()) {
                    CallFormatting.openContactDetail(context, entry.lookupUri)
                } else {
                    CallFormatting.openAddContact(context, entry.number)
                }
            },
            onCopyNumber = { number ->
                CallFormatting.copyToClipboard(context, number)
                scope.launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.detail_number_copied))
                }
            },
            onToggleBlock = viewModel::toggleBlockSelectedNumber,
            onDeleteEntry = viewModel::deleteSelectedCallLog,
        )
    }

    // Dual-SIM Picker Dialog
    val pendingSimNumber = state.pendingSimCallNumber
    if (pendingSimNumber != null && state.simAccounts.size > 1) {
        SimPickerDialog(
            number = pendingSimNumber,
            simAccounts = state.simAccounts,
            onSelect = { viewModel.confirmSimCall(it.handle) },
            onDismiss = viewModel::dismissSimPicker,
        )
    }
}

@Composable
private fun ExpressiveSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    hasActiveCall: Boolean,
    onReturnToCall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_placeholder),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else if (hasActiveCall) {
                Surface(
                    onClick = onReturnToCall,
                    shape = RoundedCornerShape(20.dp),
                    color = AviumDialerColors.CallGreen,
                    contentColor = Color.White,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneInTalk,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.return_to_call),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveCallReturnBanner(
    inCallState: InCallUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val call = inCallState.primaryCall ?: return
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(call.status, call.connectTimeMillis) {
        if (call.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val timerText = if (call.status == CallStatus.ACTIVE && call.connectTimeMillis > 0L) {
        CallFormatting.formatChronometer(nowMillis - call.connectTimeMillis)
    } else {
        stringResource(R.string.active_call_banner_subtitle)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = AviumDialerColors.CallGreen,
        contentColor = Color.White,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhoneInTalk,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = timerText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
            Text(
                text = stringResource(R.string.return_to_call),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun OnboardingBannerCard(
    title: String,
    description: String,
    actionLabel: String,
    containerColor: Color,
    contentColor: Color,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.82f),
                )
            }
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = contentColor,
                    contentColor = containerColor,
                ),
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun FloatingPillNavBar(
    selectedTab: DialerTab,
    onSelectTab: (DialerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = listOf(
        Triple(DialerTab.FAVORITES, Icons.Rounded.Star, R.string.tab_favorites),
        Triple(DialerTab.RECENTS, Icons.Rounded.History, R.string.tab_recents),
        Triple(DialerTab.CONTACTS, Icons.Rounded.People, R.string.tab_contacts),
    )

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        modifier = modifier.height(62.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEach { (tab, icon, labelRes) ->
                val selected = selectedTab == tab
                FloatingNavItem(
                    icon = icon,
                    label = stringResource(labelRes),
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val indicatorPadding by animateDpAsState(
        targetValue = if (selected) 0.dp else 4.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "nav_pill_pad",
    )

    Box(
        modifier = modifier
            .height(50.dp)
            .padding(horizontal = indicatorPadding)
            .clip(RoundedCornerShape(26.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SimPickerDialog(
    number: String,
    simAccounts: List<SimAccountOption>,
    onSelect: (SimAccountOption) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = stringResource(R.string.choose_sim_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                simAccounts.forEach { sim ->
                    Surface(
                        onClick = { onSelect(sim) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SimCard,
                                contentDescription = null,
                                tint = sim.accentColor?.let { Color(it) }
                                    ?: MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = sim.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.sim_slot_label, sim.slotIndex),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.post_dial_cancel))
            }
        },
    )
}
