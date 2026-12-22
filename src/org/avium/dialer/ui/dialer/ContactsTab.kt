package org.avium.dialer.ui.dialer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.dialer.R
import org.avium.dialer.data.ContactItem
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import org.avium.dialer.ui.components.ContactAvatar
import org.avium.dialer.ui.components.ExpressiveCallCircleButton
import org.avium.dialer.ui.components.ExpressivePressSurface
import org.avium.dialer.ui.components.ExpressiveSegmentedItemSurface

@Composable
fun ContactsTab(
    contacts: List<ContactItem>,
    onCallClick: (ContactItem) -> Unit,
    onContactClick: (ContactItem) -> Unit,
    onToggleFavorite: (ContactItem) -> Unit,
    onAddContactClick: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val grouped = remember(contacts) {
        contacts.groupBy { it.sortLetter }.entries.toList()
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val horizontalPadding = when {
        screenWidthDp < 360 -> 12.dp
        screenWidthDp >= 600 -> 24.dp
        else -> 16.dp
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            top = 8.dp,
            bottom = 112.dp + navBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "create_contact_action") {
            ExpressivePressSurface(
                onClick = onAddContactClick,
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                pressedScale = 0.975f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.detail_add_contact),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (contacts.isEmpty()) {
            item(key = "empty_contacts") {
                EmptyStateCard(
                    icon = Icons.Rounded.People,
                    title = stringResource(R.string.empty_contacts_title),
                    subtitle = stringResource(R.string.empty_contacts_subtitle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 36.dp),
                )
            }
        } else {
            grouped.forEachIndexed { groupIdx, (letter, list) ->
                item(key = "section_$letter") {
                    Text(
                        text = letter,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            start = 12.dp,
                            top = if (groupIdx == 0) 6.dp else 16.dp,
                            bottom = 6.dp,
                        ),
                    )
                }
                itemsIndexed(list, key = { _, contact -> contact.id }) { idx, contact ->
                    ContactRowCard(
                        contact = contact,
                        index = idx,
                        groupSize = list.size,
                        onRowClick = { onContactClick(contact) },
                        onToggleFavorite = { onToggleFavorite(contact) },
                        onCallClick = { onCallClick(contact) },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun ContactRowCard(
    contact: ContactItem,
    index: Int,
    groupSize: Int,
    onRowClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCallClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val isNarrow = LocalConfiguration.current.screenWidthDp < 360
    ExpressiveSegmentedItemSurface(
        index = index,
        count = groupSize,
        onClick = onRowClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isNarrow) 12.dp else 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ContactAvatar(
                name = contact.displayName,
                photoUri = contact.photoUri,
                size = 44.dp,
            )
            Spacer(modifier = Modifier.width(if (isNarrow) 10.dp else 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = if (contact.allNumbers.size > 1) {
                    "${contact.formattedPrimaryNumber} (+${contact.allNumbers.size - 1})"
                } else {
                    contact.formattedPrimaryNumber
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFavorite()
                },
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = if (contact.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(R.string.tab_favorites),
                    tint = if (contact.isStarred) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            ExpressiveCallCircleButton(
                onClick = onCallClick,
                contentDescription = stringResource(R.string.dialpad_call),
            )
        }
    }
}
