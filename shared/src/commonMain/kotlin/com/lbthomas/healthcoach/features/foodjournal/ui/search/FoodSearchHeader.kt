package com.lbthomas.healthcoach.features.foodjournal.ui.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.ui.BarcodeScanAction
import com.lbthomas.healthcoach.core.ui.Tooltip

@Composable
fun FoodSearchHeader(
    title: String,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSearchSubmit: () -> Unit,
    isSearchSubmitted: Boolean,
    onAddNewFood: () -> Unit,
    onScanBarcode: (String) -> Unit,
    onlineSearchEnabled: Boolean,
    isOnlineSearchLoading: Boolean,
    onOnlineSearch: () -> Unit,
    onPreviousSearch: () -> Boolean,
    onNextSearch: () -> Boolean,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val canSearchOnline = searchQuery.isNotBlank() && onlineSearchEnabled && !isOnlineSearchLoading
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f, fill = false)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarcodeScanAction(
                    onBarcodeScanned = onScanBarcode,
                    modifier = Modifier.size(36.dp),
                    contentDescription = "Scan barcode",
                    isSmallFab = true
                )
                Tooltip("Search Open Food Facts online (Ctrl+Enter / ⌘+Enter)") {
                    FloatingActionButton(
                        onClick = { if (canSearchOnline) onOnlineSearch() },
                        modifier = Modifier.size(36.dp).semantics {
                            if (!canSearchOnline) disabled()
                        },
                        shape = FloatingActionButtonDefaults.smallShape,
                        containerColor = if (canSearchOnline) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (canSearchOnline) {
                            MaterialTheme.colorScheme.onSecondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cloud,
                            contentDescription = "Search Open Food Facts online (Ctrl+Enter)",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Tooltip("Add new food to library") {
                    FloatingActionButton(
                        onClick = onAddNewFood,
                        modifier = Modifier.size(36.dp),
                        shape = FloatingActionButtonDefaults.smallShape,
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add new food to library",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = {
                Text(
                    text = "Search by name, brand, or description...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Tooltip("Search food library") {
                    IconButton(
                        onClick = {
                            if (searchQuery.isNotBlank()) {
                                onSearchSubmit()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = if (isSearchSubmitted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = onClearSearch) {
                        Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    if (searchQuery.isNotBlank()) {
                        onSearchSubmit()
                    }
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown) {
                        false
                    } else {
                        when {
                            keyEvent.key == Key.DirectionUp -> onPreviousSearch()
                            keyEvent.key == Key.DirectionDown -> onNextSearch()
                            (keyEvent.isCtrlPressed || keyEvent.isMetaPressed) &&
                                (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) -> {
                                if (canSearchOnline) {
                                    onOnlineSearch()
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                }
        )
    }
}
