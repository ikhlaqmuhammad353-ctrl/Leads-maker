package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Lead
import com.example.data.model.LeadStatus
import com.example.data.model.OsmBusiness
import com.example.data.model.UiState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.LeadStatusBadge
import com.example.ui.components.LoadingStateView
import com.example.ui.components.MonoCountBadge
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.MonoBadgeTextStyle

@Composable
fun SavedLeadsScreen(
    leadsState: UiState<List<Lead>>,
    activeStatusFilter: LeadStatus?,
    onFilterChange: (LeadStatus?) -> Unit,
    onWriteMessage: (OsmBusiness) -> Unit,
    onBuildWebsite: (OsmBusiness) -> Unit,
    onDeleteLead: (String) -> Unit,
    onGoFind: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDeleteLead by remember { mutableStateOf<Lead?>(null) }

    val allLeads = (leadsState as? UiState.Success)?.data.orEmpty()
    val filteredLeads = if (activeStatusFilter == null) {
        allLeads
    } else {
        allLeads.filter { it.parsedStatus() == activeStatusFilter }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Saved Leads",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Synced to your account",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    MonoCountBadge(text = "${allLeads.size} saved")
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            when (leadsState) {
                is UiState.Idle, is UiState.Loading -> {
                    LoadingStateView(message = "Loading your saved leads...")
                }

                is UiState.Error -> {
                    ErrorStateView(message = leadsState.message)
                }

                is UiState.Success -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = activeStatusFilter == null,
                                onClick = { onFilterChange(null) },
                                label = { Text("All (${allLeads.size})") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier.testTag("saved_filter_all")
                            )
                            LeadStatus.entries.forEach { status ->
                                val count = allLeads.count { it.parsedStatus() == status }
                                FilterChip(
                                    selected = activeStatusFilter == status,
                                    onClick = { onFilterChange(status) },
                                    label = { Text("${status.label} ($count)") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("saved_filter_${status.name.lowercase()}")
                                )
                            }
                        }

                        if (filteredLeads.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Filled.Bookmark,
                                title = if (activeStatusFilter == null) {
                                    stringResource(R.string.empty_saved_title)
                                } else {
                                    "No ${activeStatusFilter.label} leads"
                                },
                                body = if (activeStatusFilter == null) {
                                    stringResource(R.string.empty_saved_body)
                                } else {
                                    "Switch filters to view leads in other stages."
                                },
                                actionLabel = if (activeStatusFilter == null) "Find Clients" else "Show All",
                                onAction = {
                                    if (activeStatusFilter == null) onGoFind() else onFilterChange(null)
                                }
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("saved_leads_list"),
                                contentPadding = PaddingValues(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 4.dp,
                                    bottom = 24.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = filteredLeads,
                                    key = { it.osmKey.ifBlank { it.id } }
                                ) { lead ->
                                    SavedLeadCard(
                                        lead = lead,
                                        onWriteMessage = { onWriteMessage(lead.toOsmBusiness()) },
                                        onBuildWebsite = { onBuildWebsite(lead.toOsmBusiness()) },
                                        onDelete = { pendingDeleteLead = lead }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteLead?.let { leadToDelete ->
        AlertDialog(
            onDismissRequest = { pendingDeleteLead = null },
            title = { Text("Remove saved lead?") },
            text = {
                Text(
                    "Remove \"${leadToDelete.businessName}\" and its saved outreach status from your account?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteLead(leadToDelete.osmKey)
                        pendingDeleteLead = null
                    },
                    modifier = Modifier.testTag("confirm_delete_lead_button")
                ) {
                    Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteLead = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SavedLeadCard(
    lead: Lead,
    onWriteMessage: () -> Unit,
    onBuildWebsite: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("saved_lead_card_${lead.osmKey}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = lead.businessName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${lead.category} • ${lead.city}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (lead.phone.isNotBlank()) {
                        Text(
                            text = lead.phone,
                            style = MonoBadgeTextStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (lead.websiteGenerated) {
                        Text(
                            text = "Website HTML generated",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalSemanticColors.current.success
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LeadStatusBadge(status = lead.parsedStatus())
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_lead_button_${lead.osmKey}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_lead),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onWriteMessage,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("saved_write_message_${lead.osmKey}")
                ) {
                    Icon(Icons.Filled.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Message", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onBuildWebsite,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("saved_build_site_${lead.osmKey}")
                ) {
                    Icon(
                        Icons.Filled.Web,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Website",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
