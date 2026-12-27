package org.avium.dialer.ui.dialer

import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.avium.dialer.R
import org.avium.dialer.data.CallLogEntry
import org.avium.dialer.data.ContactItem
import org.avium.dialer.data.ContactPhoneNumber
import org.avium.dialer.data.DialerTab
import org.avium.dialer.data.RecentsFilter
import org.avium.dialer.data.SimAccountOption
import org.avium.dialer.telecom.CallManager
import org.avium.dialer.telecom.CallStatus
import org.avium.dialer.telecom.InCallUiState
import org.avium.dialer.ui.components.CallFormatting
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.md3eSegmentedShape
import org.avium.dialer.ui.theme.AviumDialerColors
import org.avium.dialer.ui.theme.simSlotAccent
import kotlin.math.roundToInt
import org.avium.dialer.viewmodel.DialerViewModel
import java.util.Locale

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DialerScreen(
    viewModel: DialerViewModel,
    onRequestDefaultDialer: () -> Unit,
    onRequestPermissions: () -> Unit,
    onReturnToCall: () -> Unit,
    onOpenCallingAccounts: () -> Unit,
    onOpenSystemBlockedNumbers: () -> Unit,
    onOpenNetworkSettings: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val inCallState by CallManager.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenWidthDp = configuration.screenWidthDp
    val screenHeightDp = configuration.screenHeightDp
    val isNarrow = screenWidthDp < 360
    val isWide = screenWidthDp >= 600
    val compactHeight = screenHeightDp < 580
    val horizontalPadding = when {
        isNarrow -> 12.dp
        isWide -> 24.dp
        else -> 16.dp
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val favoritesGridState = rememberLazyGridState()
    val recentsListState = rememberLazyListState()
    val contactsListState = rememberLazyListState()

    val hasActiveCall = inCallState.hasActiveCall && inCallState.primaryCall != null
    val collapseThresholdPx = remember(density) { with(density) { 36.dp.roundToPx() } }
    val expandThresholdPx = remember(density) { with(density) { 8.dp.roundToPx() } }
    var isCallBannerCompact by remember { mutableStateOf(false) }
    var lastBannerToggleMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(
        state.selectedTab,
        hasActiveCall,
        favoritesGridState,
        recentsListState,
        contactsListState,
    ) {
        if (!hasActiveCall) {
            isCallBannerCompact = false
            lastBannerToggleMs = 0L
            return@LaunchedEffect
        }
        snapshotFlow {
            when (state.selectedTab) {
                DialerTab.FAVORITES -> Triple(
                    favoritesGridState.firstVisibleItemIndex,
                    favoritesGridState.firstVisibleItemScrollOffset,
                    favoritesGridState.canScrollForward,
                )
                DialerTab.RECENTS -> Triple(
                    recentsListState.firstVisibleItemIndex,
                    recentsListState.firstVisibleItemScrollOffset,
                    recentsListState.canScrollForward,
                )
                DialerTab.CONTACTS -> Triple(
                    contactsListState.firstVisibleItemIndex,
                    contactsListState.firstVisibleItemScrollOffset,
                    contactsListState.canScrollForward,
                )
            }
        }.collect { (index, offset, canScrollForward) ->
            val shouldCompact = when {
                index >= 2 -> true
                index == 1 && offset > collapseThresholdPx && canScrollForward -> true
                index == 0 && offset < expandThresholdPx -> false
                else -> isCallBannerCompact
            }
            val nowMs = android.os.SystemClock.uptimeMillis()
            if (shouldCompact != isCallBannerCompact && (nowMs - lastBannerToggleMs >= 320L || (index == 0 && offset == 0))) {
                isCallBannerCompact = shouldCompact
                lastBannerToggleMs = nowMs
            }
        }
    }

    val showCompactCallPill = hasActiveCall && isCallBannerCompact
    val showExpandedCallBanner = hasActiveCall && !isCallBannerCompact
    val callCapsuleBoundsTransform = remember {
        BoundsTransform { _, _ ->
            spring(
                dampingRatio = 0.86f,
                stiffness = 480f,
            )
        }
    }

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
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
                    .windowInsetsPadding(
                        WindowInsets.statusBars.union(
                            WindowInsets.displayCutout.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                            ),
                        ),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top Search Bar + Morphing Active Call Return Banner (Dynamic Island-style shared bounds)
                SharedTransitionLayout(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ExpressiveSearchBar(
                            query = state.searchQuery,
                            onQueryChange = viewModel::setSearchQuery,
                            showCompactCallPill = showCompactCallPill,
                            sharedTransitionScope = this@SharedTransitionLayout,
                            boundsTransform = callCapsuleBoundsTransform,
                            onReturnToCall = onReturnToCall,
                            onOpenSettings = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.openSettings()
                            },
                            isNarrow = isNarrow,
                            modifier = Modifier.padding(
                                horizontal = horizontalPadding,
                                vertical = if (compactHeight) 6.dp else 10.dp,
                            ),
                        )

                        AnimatedVisibility(
                            visible = showExpandedCallBanner,
                            enter = expandVertically(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = 380f,
                                ),
                                expandFrom = Alignment.Top,
                                clip = false,
                            ) + fadeIn(tween(180)),
                            exit = shrinkVertically(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = 400f,
                                ),
                                shrinkTowards = Alignment.Top,
                                clip = false,
                            ) + fadeOut(tween(130)),
                        ) {
                            ActiveCallReturnBanner(
                                inCallState = inCallState,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@AnimatedVisibility,
                                boundsTransform = callCapsuleBoundsTransform,
                                onClick = onReturnToCall,
                                isNarrow = isNarrow,
                                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 4.dp),
                            )
                        }
                    }
                }

                // Default Phone App Prompt Banner
                AnimatedVisibility(
                    visible = !state.isDefaultDialer,
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                ) {
                    OnboardingBannerCard(
                        title = stringResource(R.string.set_default_phone_title),
                        description = stringResource(R.string.set_default_phone_desc),
                        actionLabel = stringResource(R.string.set_default_phone_action),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onAction = onRequestDefaultDialer,
                        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 4.dp),
                    )
                }

                // Runtime Permissions Banner
                AnimatedVisibility(
                    visible = !state.hasRequiredPermissions,
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                ) {
                    OnboardingBannerCard(
                        title = stringResource(R.string.permissions_required_title),
                        description = stringResource(R.string.permissions_required_desc),
                        actionLabel = stringResource(R.string.permissions_grant_action),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onAction = onRequestPermissions,
                        modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 4.dp),
                    )
                }

                // Main Tab Content with directional spring slide + scale + fade
                AnimatedContent(
                    targetState = state.selectedTab,
                    transitionSpec = {
                        val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                            initialOffsetX = { fullWidth -> (fullWidth * 0.14f * direction).roundToInt() },
                        ) + fadeIn(tween(210)) + scaleIn(
                            initialScale = 0.975f,
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                        )) togetherWith (slideOutHorizontally(
                            animationSpec = tween(160),
                            targetOffsetX = { fullWidth -> (-fullWidth * 0.10f * direction).roundToInt() },
                        ) + fadeOut(tween(130)))
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "dialer_tab_content",
                ) { tab ->
                    when (tab) {
                        DialerTab.FAVORITES -> FavoritesTab(
                            favorites = state.filteredFavorites,
                            isLoading = state.isLoading,
                            gridState = favoritesGridState,
                            onCallClick = { viewModel.initiateCallForContact(it) },
                            onContactClick = { CallFormatting.openContactDetail(context, it.lookupUri) },
                        )
                        DialerTab.RECENTS -> RecentsTab(
                            callLogs = state.filteredCallLogs,
                            activeFilter = state.recentsFilter,
                            isFiltered = state.recentsFilter != RecentsFilter.ALL || state.searchQuery.isNotBlank(),
                            blockedCount = state.blockedNumbers.size + state.blockedPrefixes.size,
                            showDurationOnRecents = state.showDurationOnRecents,
                            hasMultipleSims = state.simAccounts.size > 1,
                            isRefreshing = state.isLoading,
                            onRefresh = viewModel::refreshAll,
                            onOpenBlockedManager = viewModel::openBlockedManager,
                            listState = recentsListState,
                            onSelectFilter = viewModel::setRecentsFilter,
                            onCallClick = { viewModel.initiateCall(it) },
                            onMessageClick = { CallFormatting.openSms(context, it) },
                            onEntryClick = viewModel::openCallDetail,
                        )
                        DialerTab.CONTACTS -> ContactsTab(
                            contacts = state.filteredContacts,
                            isLoading = state.isLoading,
                            listState = contactsListState,
                            onCallClick = { viewModel.initiateCallForContact(it) },
                            onContactClick = { CallFormatting.openContactDetail(context, it.lookupUri) },
                            onToggleFavorite = viewModel::toggleStarContact,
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
                    .windowInsetsPadding(
                        WindowInsets.navigationBars.union(
                            WindowInsets.displayCutout.only(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                            ),
                        ),
                    )
                    .padding(
                        horizontal = if (isNarrow) 12.dp else 18.dp,
                        vertical = if (compactHeight) 10.dp else 14.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 8.dp else 12.dp),
                ) {
                    FloatingPillNavBar(
                        selectedTab = state.selectedTab,
                        onSelectTab = viewModel::selectTab,
                        isNarrow = isNarrow,
                        modifier = Modifier.weight(1f),
                    )

                    val fabInteraction = remember { MutableInteractionSource() }
                    val fabPressed by fabInteraction.collectIsPressedAsState()
                    val fabVisibilityScale by animateFloatAsState(
                        targetValue = if (state.isDialpadOpen) 0.72f else 1f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 460f),
                        label = "dialpad_fab_vis_scale",
                    )
                    val fabPressScale by animateFloatAsState(
                        targetValue = if (fabPressed) 0.90f else 1f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 580f),
                        label = "dialpad_fab_press_scale",
                    )
                    val fabAlpha by animateFloatAsState(
                        targetValue = if (state.isDialpadOpen) 0f else 1f,
                        animationSpec = tween(160),
                        label = "dialpad_fab_alpha",
                    )
                    val combinedFabScale = fabVisibilityScale * fabPressScale
                    FloatingActionButton(
                        onClick = {
                            if (!state.isDialpadOpen) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.openDialpad()
                            }
                        },
                        interactionSource = fabInteraction,
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(
                            defaultElevation = 4.dp,
                            pressedElevation = 8.dp,
                        ),
                        modifier = Modifier
                            .size(if (isNarrow) 56.dp else 60.dp)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                scaleX = combinedFabScale
                                scaleY = combinedFabScale
                                alpha = fabAlpha
                                clip = false
                            },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dialpad,
                            contentDescription = stringResource(R.string.open_dialpad),
                            modifier = Modifier.size(if (isNarrow) 24.dp else 26.dp),
                        )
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

            // Expressive MD3E Dialpad Bottom Sheet (top padding headroom prevents shadow clipping)
            AnimatedVisibility(
                visible = state.isDialpadOpen,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                    initialOffsetY = { it },
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f),
                    targetOffsetY = { it },
                ) + fadeOut(tween(140)),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                        )
                        .padding(top = if (compactHeight) 8.dp else 24.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                DialpadSheet(
                    digits = state.dialpadInput,
                    t9Matches = state.t9Matches,
                    dialpadTonesEnabled = state.dialpadTonesEnabled,
                    hasMultipleSims = state.simAccounts.size > 1,
                    simAccounts = state.simAccounts,
                    onDigitPress = viewModel::appendDialpadDigit,
                    onPasteDigits = viewModel::setDialpadInput,
                    onFillNumber = viewModel::setDialpadInput,
                    onBackspace = viewModel::backspaceDialpad,
                    onClearAll = viewModel::clearDialpad,
                    onCallClick = { viewModel.initiateCall(it) },
                    onCallWithSim = { number, handle -> viewModel.initiateCall(number, handle) },
                    onCallLongPress = { viewModel.initiateCallWithSimPicker(it) },
                    onVoicemailLongPress = viewModel::callVoicemail,
                    onAddContact = { CallFormatting.openAddContact(context, it) },
                    onSendSms = { CallFormatting.openSms(context, it) },
                    onCopiedNotice = {
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.detail_number_copied))
                        }
                    },
                    onDismiss = viewModel::closeDialpad,
                    modifier = Modifier.widthIn(max = 460.dp),
                )
                }
            }
        }
    }

    // Call Detail Modal Sheet
    val selectedDetail: CallLogEntry? = state.selectedCallDetail
    if (selectedDetail != null) {
        CallDetailSheet(
            entry = selectedDetail,
            isBlocked = state.selectedCallIsBlocked,
            currentUserTag = state.selectedCallUserTag,
            onSaveNumberTag = { label, isSpam, alsoBlock ->
                viewModel.saveCustomNumberTag(selectedDetail.number, label, isSpam, alsoBlock)
            },
            onClearNumberTag = { viewModel.clearCustomNumberTag(selectedDetail.number) },
            onDismiss = viewModel::closeCallDetail,
            onCall = { viewModel.initiateCall(it) },
            onVideoCall = { viewModel.initiateVideoCall(it) },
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
            onDeleteSingleRecord = viewModel::deleteSingleCallLogRecord,
        )
    }

    // Dialer Settings Sheet
    if (state.isSettingsOpen) {
        DialerSettingsSheet(
            isDefaultDialer = state.isDefaultDialer,
            dialpadTonesEnabled = state.dialpadTonesEnabled,
            showDurationOnRecents = state.showDurationOnRecents,
            videoCrbtEnabled = state.videoCrbtEnabled,
            autoRecordEnabled = state.autoRecordEnabled,
            whitelistContactsEnabled = state.whitelistContactsEnabled,
            blockSpamRulesEnabled = state.blockSpamRulesEnabled,
            blockOverseasUnknownEnabled = state.blockOverseasUnknownEnabled,
            blockVirtualCarrierEnabled = state.blockVirtualCarrierEnabled,
            blockHiddenUnknownEnabled = state.blockHiddenUnknownEnabled,
            onlineLookupEnabled = state.onlineLookupEnabled,
            isHomeRegionCn = state.isHomeRegionCn,
            canManageBlockedNumbers = state.canManageBlockedNumbers,
            blockedNumbers = state.blockedNumbers,
            blockedPrefixes = state.blockedPrefixes,
            quickReplies = state.quickReplies,
            callRecordings = state.callRecordings,
            onDeleteRecording = viewModel::deleteCallRecording,
            onDismiss = viewModel::closeSettings,
            onRequestDefaultDialer = onRequestDefaultDialer,
            onOpenCallingAccounts = onOpenCallingAccounts,
            onOpenBlockedManager = viewModel::openBlockedManager,
            onOpenSystemBlockedNumbers = onOpenSystemBlockedNumbers,
            onSetDialpadTones = viewModel::setDialpadTonesEnabled,
            onSetShowDurationOnRecents = viewModel::setShowDurationOnRecents,
            onSetVideoCrbtEnabled = viewModel::setVideoCrbtEnabled,
            onSetAutoRecordEnabled = viewModel::setAutoRecordEnabled,
            onSetWhitelistContacts = viewModel::setWhitelistContactsEnabled,
            onSetBlockSpamRules = viewModel::setBlockSpamRulesEnabled,
            onSetBlockOverseasUnknown = viewModel::setBlockOverseasUnknownEnabled,
            onSetBlockVirtualCarrier = viewModel::setBlockVirtualCarrierEnabled,
            onSetBlockHiddenUnknown = viewModel::setBlockHiddenUnknownEnabled,
            onSetOnlineLookup = viewModel::setOnlineLookupEnabled,
            onAddBlockedNumber = viewModel::addBlockedNumber,
            onRemoveBlockedNumber = viewModel::removeBlockedNumber,
            onAddQuickReply = viewModel::addQuickReply,
            onUpdateQuickReply = viewModel::updateQuickReply,
            onRemoveQuickReply = viewModel::removeQuickReply,
            onResetQuickReplies = viewModel::resetQuickReplies,
            onClearCallHistory = viewModel::clearAllCallLogs,
        )
    }

    // Dedicated MD3E Blocked Numbers Management Sheet
    if (state.isBlockedManagerOpen) {
        BlockedNumbersSheet(
            canManageBlockedNumbers = state.canManageBlockedNumbers,
            blockedCallNotifyEnabled = state.blockedCallNotifyEnabled,
            whitelistContactsEnabled = state.whitelistContactsEnabled,
            blockSpamRulesEnabled = state.blockSpamRulesEnabled,
            blockOverseasUnknownEnabled = state.blockOverseasUnknownEnabled,
            blockVirtualCarrierEnabled = state.blockVirtualCarrierEnabled,
            blockHiddenUnknownEnabled = state.blockHiddenUnknownEnabled,
            isHomeRegionCn = state.isHomeRegionCn,
            blockedNumbers = state.blockedNumbers,
            blockedPrefixes = state.blockedPrefixes,
            allCallLogs = state.callLogs,
            contacts = state.contacts,
            onSetBlockedCallNotify = viewModel::setBlockedCallNotifyEnabled,
            onSetWhitelistContacts = viewModel::setWhitelistContactsEnabled,
            onSetBlockSpamRules = viewModel::setBlockSpamRulesEnabled,
            onSetBlockOverseasUnknown = viewModel::setBlockOverseasUnknownEnabled,
            onSetBlockVirtualCarrier = viewModel::setBlockVirtualCarrierEnabled,
            onSetBlockHiddenUnknown = viewModel::setBlockHiddenUnknownEnabled,
            onAddBlockedNumber = viewModel::addBlockedNumber,
            onRemoveBlockedNumber = viewModel::removeBlockedNumber,
            onAddBlockedPrefix = viewModel::addBlockedPrefix,
            onRemoveBlockedPrefix = viewModel::removeBlockedPrefix,
            onOpenSystemBlockedNumbers = onOpenSystemBlockedNumbers,
            onDismiss = viewModel::closeBlockedManager,
        )
    }

    // Multi-Number Contact Picker Dialog
    val multiNumberContact: ContactItem? = state.pendingContactNumberPicker
    if (multiNumberContact != null) {
        ContactNumberPickerDialog(
            contact = multiNumberContact,
            onSelectNumber = { number ->
                viewModel.dismissContactNumberPicker()
                viewModel.initiateCall(number)
            },
            onDismiss = viewModel::dismissContactNumberPicker,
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

    // Pre-Call Network / VoLTE-IMS Diagnostic & Instant Call-Failure Dialog
    val preCallError = state.preCallError
    val activeError = preCallError ?: inCallState.pendingDisconnectError
    if (activeError != null) {
        val isPreCall = preCallError != null
        val dismissError = {
            if (isPreCall) {
                viewModel.dismissPreCallError()
            } else {
                CallManager.dismissDisconnectError()
            }
        }
        AlertDialog(
            onDismissRequest = dismissError,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = activeError.title,
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = activeError.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isPreCall && activeError.canRetryAnyway) {
                        Surface(
                            onClick = { viewModel.confirmRetryPreCallAnyway() },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.precall_retry_anyway),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = dismissError) {
                    Text(stringResource(R.string.dialog_got_it))
                }
            },
            dismissButton = if (activeError.showNetworkSettings) {
                {
                    OutlinedButton(
                        onClick = {
                            dismissError()
                            onOpenNetworkSettings()
                        },
                    ) {
                        Text(stringResource(R.string.incall_error_open_network_settings))
                    }
                }
            } else {
                null
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContactNumberPickerDialog(
    contact: ContactItem,
    onSelectNumber: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val countryIso = remember { Locale.getDefault().country }

    fun copyNumberWithToast(rawNumber: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        CallFormatting.copyToClipboard(context, rawNumber)
        Toast.makeText(context, R.string.detail_number_copied, Toast.LENGTH_SHORT).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = contact.displayName,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.choose_number_copy_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                val entries = remember(contact) {
                    contact.labeledNumbers.ifEmpty {
                        contact.allNumbers.map { ContactPhoneNumber(it) }
                    }
                }
                entries.forEachIndexed { idx, entry ->
                    val rawNumber = entry.number
                    val formatted = remember(rawNumber) {
                        runCatching { PhoneNumberUtils.formatNumber(rawNumber, countryIso) ?: rawNumber }
                            .getOrDefault(rawNumber)
                    }
                    val rowShape = md3eSegmentedShape(idx, entries.size)
                    val rowInteraction = remember(rawNumber) { MutableInteractionSource() }
                    Surface(
                        shape = rowShape,
                        color = MaterialTheme.colorScheme.surfaceBright,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .combinedClickable(
                                interactionSource = rowInteraction,
                                indication = ripple(bounded = true),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectNumber(rawNumber)
                                },
                                onLongClick = { copyNumberWithToast(rawNumber) },
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatted,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.label.isNotBlank()) {
                                    Text(
                                        text = entry.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { copyNumberWithToast(rawNumber) },
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.detail_copy_number),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.post_dial_cancel))
            }
        },
    )
}

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    showCompactCallPill: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    boundsTransform: BoundsTransform,
    onReturnToCall: () -> Unit,
    onOpenSettings: () -> Unit,
    isNarrow: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = imeVisible
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (isNarrow) 12.dp else 16.dp,
                    end = if (isNarrow) 6.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(if (isNarrow) 8.dp else 12.dp))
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus(force = true) },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onQueryChange("")
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(if (isNarrow) 32.dp else 36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            AnimatedVisibility(
                visible = showCompactCallPill,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(90)),
            ) {
                val pillInteraction = remember { MutableInteractionSource() }
                val pillPressed by pillInteraction.collectIsPressedAsState()
                val pillPressScale by animateFloatAsState(
                    targetValue = if (pillPressed) 0.93f else 1f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 560f),
                    label = "compact_call_press",
                )
                with(sharedTransitionScope) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .sharedBounds(
                                    sharedContentState = rememberSharedContentState(key = "active_call_return_capsule"),
                                    animatedVisibilityScope = this@AnimatedVisibility,
                                    boundsTransform = boundsTransform,
                                    enter = fadeIn(tween(130, delayMillis = 75)),
                                    exit = fadeOut(tween(65)),
                                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                                    clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(24.dp)),
                                )
                                .graphicsLayer {
                                    scaleX = pillPressScale
                                    scaleY = pillPressScale
                                }
                                .clip(RoundedCornerShape(16.dp))
                                .background(AviumDialerColors.CallGreen)
                                .clickable(
                                    interactionSource = pillInteraction,
                                    indication = ripple(bounded = true, color = Color.White),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onReturnToCall()
                                    },
                                )
                                .padding(horizontal = if (isNarrow) 9.dp else 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 4.dp else 5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneInTalk,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .sharedElement(
                                            sharedContentState = rememberSharedContentState(key = "active_call_return_icon"),
                                            animatedVisibilityScope = this@AnimatedVisibility,
                                            boundsTransform = boundsTransform,
                                        ),
                                )
                                Text(
                                    text = stringResource(R.string.return_to_call),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                }
            }
            IconButton(
                onClick = onOpenSettings,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(if (isNarrow) 34.dp else 38.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.settings_open),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ActiveCallReturnBanner(
    inCallState: InCallUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    boundsTransform: BoundsTransform,
    onClick: () -> Unit,
    isNarrow: Boolean = false,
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

    with(sharedTransitionScope) {
        ExpressivePressSurface(
            onClick = onClick,
            shape = RoundedCornerShape(24.dp),
            color = AviumDialerColors.CallGreen,
            contentColor = Color.White,
            pressedScale = 0.97f,
            modifier = modifier
                .fillMaxWidth()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "active_call_return_capsule"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = boundsTransform,
                    enter = fadeIn(tween(130, delayMillis = 75)),
                    exit = fadeOut(tween(65)),
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(24.dp)),
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isNarrow) 12.dp else 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 10.dp else 12.dp),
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
                        modifier = Modifier
                            .size(20.dp)
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(key = "active_call_return_icon"),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = boundsTransform,
                            ),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.return_to_call),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = contentColor,
                    contentColor = containerColor,
                ),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingPillNavBar(
    selectedTab: DialerTab,
    onSelectTab: (DialerTab) -> Unit,
    isNarrow: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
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
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = if (isNarrow) 4.dp else 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (tab, icon, labelRes) ->
                val selected = selectedTab == tab
                val label = stringResource(labelRes)
                val itemInteraction = remember { MutableInteractionSource() }
                val isPressed by itemInteraction.collectIsPressedAsState()
                val itemScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.93f else 1f,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "nav_item_scale_${tab.name}",
                )
                val indicatorBg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "nav_item_bg_${tab.name}",
                )
                val contentTint by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "nav_item_fg_${tab.name}",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = itemScale
                            scaleY = itemScale
                        }
                        .clip(RoundedCornerShape(26.dp))
                        .clickable(
                            interactionSource = itemInteraction,
                            indication = ripple(bounded = true),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(if (isNarrow) 48.dp else 56.dp)
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(indicatorBg),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = contentTint,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = label,
                            style = if (selected) {
                                MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            } else {
                                MaterialTheme.typography.labelMedium
                            },
                            color = contentTint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = stringResource(R.string.choose_sim_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                simAccounts.forEachIndexed { idx, sim ->
                    Surface(
                        onClick = { onSelect(sim) },
                        shape = md3eSegmentedShape(idx, simAccounts.size),
                        color = MaterialTheme.colorScheme.surfaceBright,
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
                                    ?: MaterialTheme.colorScheme.simSlotAccent(sim.slotIndex),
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
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.post_dial_cancel))
            }
        },
    )
}
