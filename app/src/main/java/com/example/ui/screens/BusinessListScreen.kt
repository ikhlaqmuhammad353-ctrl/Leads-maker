package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.BusinessCategory
import com.example.data.model.Lead
import com.example.data.model.OsmBusiness
import com.example.data.model.SearchListFilter
import com.example.data.model.UiState
import com.example.data.remote.SearchBusinessesResult
import com.example.ui.components.BusinessLeadCard
import com.example.ui.components.ContextualTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorStateView
import com.example.ui.components.LoadingStateView
import com.example.ui.components.MonoCountBadge

@Composable
fun BusinessListScreen(
    cityLabel: String,
    category: BusinessCategory,
    searchState: UiState<SearchBusinessesResult>,
    activeFilter: SearchListFilter,
    savedLeadsMap: Map<String, Lead>,
    onFilterChange: (SearchListFilter) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onWriteMessage: (OsmBusiness) -> Unit,
    onToggleSave: (OsmBusiness, Boolean) -> Unit,
    onOpenMap: (OsmBusiness) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val allResults = (searchState as? UiState.Success)?.data?.businesses.orEmpty()
    val filteredResults = when (activeFilter) {
        SearchListFilter.ALL -> allResults
        SearchListFilter.HAS_PHONE -> allResults.filter { it.hasPhone }
        SearchListFilter.SAVED -> allResults.filter { savedLeadsMap.containsKey(it.osmKey) }
    }
    val headerTitle = (searchState as? UiState.Success)?.data?.city?.shortName
        ?: cityLabel.ifBlank { "Results" }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        ContextualTopBar(
            title = headerTitle,
            subtitle = category.label,
            onBack = onBack,
            trailing = {
                val badgeLabel = when (searchState) {
                    is UiState.Success -> "${filteredResults.size} found"
                    is UiState.Loading -> "..."
                    else -> "0 found"
                }
                MonoCountBadge(text = badgeLabel)
            }
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            when (searchState) {
                is UiState.Idle -> {
                    EmptyStateView(
                        title = "Ready to search",
                        body = "Pick a city and category to query OpenStreetMap for businesses without a website.",
                        actionLabel = "Back to Search",
                        onAction = onBack
                    )
                }

                is UiState.Loading -> {
                    LoadingStateView(message = searchState.message)
                }

                is UiState.Error -> {
                    ErrorStateView(
                        message = searchState.message,
                        onRetry = onRetry
                    )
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
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchListFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { onFilterChange(filter) },
                                    label = {
                                        val count = when (filter) {
                                            SearchListFilter.ALL -> allResults.size
                                            SearchListFilter.HAS_PHONE -> allResults.count { it.hasPhone }
                                            SearchListFilter.SAVED -> allResults.count { savedLeadsMap.containsKey(it.osmKey) }
                                        }
                                        Text("${filter.label} ($count)")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.testTag("results_filter_${filter.name.lowercase()}")
                                )
                            }
                        }

                        if (filteredResults.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Filled.SearchOff,
                                title = stringResource(R.string.empty_results_title),
                                body = if (activeFilter == SearchListFilter.ALL) {
                                    stringResource(R.string.empty_results_body)
                                } else {
                                    "No results match the \"${activeFilter.label}\" filter. Switch back to All to view every listing."
                                },
                                actionLabel = if (activeFilter == SearchListFilter.ALL) "Change Search" else "Show All",
                                onAction = {
                                    if (activeFilter == SearchListFilter.ALL) {
                                        onBack()
                                    } else {
                                        onFilterChange(SearchListFilter.ALL)
                                    }
                                }
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("business_results_list"),
                                contentPadding = PaddingValues(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 4.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "osm_source_note") {
                                    Text(
                                        text = "Source: OpenStreetMap (${searchState.data.sourceMirror}) • Strictly filtered to no website tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 2.dp)
                                    )
                                }
                                items(
                                    items = filteredResults,
                                    key = { it.osmKey }
                                ) { business ->
                                    val savedLead = savedLeadsMap[business.osmKey]
                                    val mergedBusiness = if (savedLead != null && savedLead.phone.isNotBlank() && business.phone.isBlank()) {
                                        business.copy(phone = savedLead.phone)
                                    } else {
                                        business
                                    }
                                    BusinessLeadCard(
                                        business = mergedBusiness,
                                        status = savedLead?.parsedStatus(),
                                        isSaved = savedLead != null,
                                        hasWebsiteGenerated = savedLead?.websiteGenerated == true,
                                        onWriteMessage = { onWriteMessage(mergedBusiness) },
                                        onToggleSave = { onToggleSave(mergedBusiness, savedLead != null) },
                                        onOpenMap = { onOpenMap(mergedBusiness) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
