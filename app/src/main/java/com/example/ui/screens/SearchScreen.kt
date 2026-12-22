package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DateFilter
import com.example.model.FileCategory
import com.example.model.FileFormatUtils
import com.example.model.FileItem
import com.example.model.SizeFilter
import com.example.model.SortOption
import com.example.ui.components.AmbientBackdrop
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnail
import com.example.ui.components.GlassCard
import com.example.ui.components.SlydeVerticalScrollbar
import com.example.ui.components.SortDropdownMenu
import com.example.ui.components.slydeListItemMotion
import com.example.ui.viewmodel.SearchState

@Composable
fun SearchScreen(
    searchState: SearchState,
    results: List<FileItem>,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCategoryChange: (FileCategory?) -> Unit,
    onSizeChange: (SizeFilter) -> Unit,
    onDateChange: (DateFilter) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onDeleteFile: (FileItem) -> Unit
) {
    BackHandler(onBack = onBack)
    var showSortMenu by remember { mutableStateOf(false) }

    AmbientBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("search_screen")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                OutlinedTextField(
                    value = searchState.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search name, extension, or type...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = if (searchState.query.isNotEmpty()) {
                        {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    } else null,
                    modifier = Modifier.weight(1f).testTag("universal_search_input")
                )
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort results")
                    SortDropdownMenu(
                        expanded = showSortMenu,
                        currentSort = searchState.sortOption,
                        onDismiss = { showSortMenu = false },
                        onSelect = onSortChange
                    )
                }
            }

            // Category chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = searchState.category == null,
                    onClick = { onCategoryChange(null) },
                    label = { Text("All") }
                )
                listOf(
                    FileCategory.IMAGE,
                    FileCategory.VIDEO,
                    FileCategory.AUDIO,
                    FileCategory.DOCUMENT,
                    FileCategory.ARCHIVE,
                    FileCategory.CODE,
                    FileCategory.APK
                ).forEach { cat ->
                    FilterChip(
                        selected = searchState.category == cat,
                        onClick = { onCategoryChange(if (searchState.category == cat) null else cat) },
                        label = { Text(cat.label) }
                    )
                }
            }

            // Size & Date filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SizeFilter.entries.filter { it != SizeFilter.ANY }.forEach { sf ->
                    FilterChip(
                        selected = searchState.sizeFilter == sf,
                        onClick = { onSizeChange(if (searchState.sizeFilter == sf) SizeFilter.ANY else sf) },
                        label = { Text(sf.label) }
                    )
                }
                DateFilter.entries.filter { it != DateFilter.ANY }.forEach { df ->
                    FilterChip(
                        selected = searchState.dateFilter == df,
                        onClick = { onDateChange(if (searchState.dateFilter == df) DateFilter.ANY else df) },
                        label = { Text(df.label) }
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${results.size} result(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = searchState.sortOption.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showSortMenu = true }
                )
            }

            if (results.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Outlined.Search,
                    title = "No matching files",
                    description = "Try a different filename, extension (like .pdf or .mov), or adjust your filters."
                )
            } else {
                val resultsListState = rememberLazyListState()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        state = resultsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(results, key = { it.stableKey }) { item ->
                            GlassCard(
                                modifier = Modifier.slydeListItemMotion(resultsListState, item.stableKey),
                                cornerRadius = 16.dp,
                                onClick = { onOpenFile(item) },
                                contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO) {
                                        FileThumbnail(item = item, modifier = Modifier.size(46.dp), cornerRadius = 12.dp, sizePx = 160)
                                    } else {
                                        CategoryIconBadge(category = item.category, size = 46.dp, iconSize = 22.dp)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${FileFormatUtils.formatBytes(item.sizeBytes)} • ${item.category.label} • ${FileFormatUtils.formatDate(item.lastModifiedMillis)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { onDeleteFile(item) }) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete ${item.name}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SlydeVerticalScrollbar(
                        state = resultsListState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        testTag = "search_list_scrollbar"
                    )
                }
            }
        }
    }
}
