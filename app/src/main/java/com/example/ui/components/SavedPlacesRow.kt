package com.example.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.SavedPlace
import com.example.domain.model.SavedPlaceSlot
import com.example.ui.theme.CopperAmber
import com.example.ui.theme.PodMint
import com.example.ui.theme.SignalCrimson

/**
 * Clean one-tap shortcut row (Home, Work, Fuel + pinned favorites) so gloved riders can start
 * common rides in a single tap without typing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SavedPlacesShortcutRow(
    savedPlaces: List<SavedPlace>,
    hasGpsFix: Boolean,
    onSelectSavedPlace: (SavedPlace) -> Unit,
    onSaveCurrentGpsForSlot: (SavedPlaceSlot) -> Unit,
    onOpenNavigateToSetSlot: () -> Unit,
    onSearchFuelNearby: () -> Unit,
    onDeleteSavedPlace: (String) -> Unit
) {
    var setupSlotPrompt by remember { mutableStateOf<SavedPlaceSlot?>(null) }
    var placeToDelete by remember { mutableStateOf<SavedPlace?>(null) }

    val homePlace = remember(savedPlaces) { savedPlaces.firstOrNull { it.slot == SavedPlaceSlot.HOME } }
    val workPlace = remember(savedPlaces) { savedPlaces.firstOrNull { it.slot == SavedPlaceSlot.WORK } }
    val fuelPlace = remember(savedPlaces) { savedPlaces.firstOrNull { it.slot == SavedPlaceSlot.FUEL } }
    val favorites = remember(savedPlaces) { savedPlaces.filter { it.slot == SavedPlaceSlot.FAVORITE } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShortcutPill(
            label = if (homePlace != null) "Home" else "Set Home",
            icon = Icons.Filled.Home,
            isConfigured = homePlace != null,
            tag = "saved_place_home",
            onClick = {
                if (homePlace != null) onSelectSavedPlace(homePlace) else setupSlotPrompt = SavedPlaceSlot.HOME
            },
            onLongClick = { if (homePlace != null) placeToDelete = homePlace }
        )

        ShortcutPill(
            label = if (workPlace != null) "Work" else "Set Work",
            icon = Icons.Filled.Work,
            isConfigured = workPlace != null,
            tag = "saved_place_work",
            onClick = {
                if (workPlace != null) onSelectSavedPlace(workPlace) else setupSlotPrompt = SavedPlaceSlot.WORK
            },
            onLongClick = { if (workPlace != null) placeToDelete = workPlace }
        )

        ShortcutPill(
            label = fuelPlace?.label ?: "Fuel",
            icon = Icons.Filled.LocalGasStation,
            isConfigured = true,
            tag = "saved_place_fuel",
            onClick = {
                if (fuelPlace != null) onSelectSavedPlace(fuelPlace) else onSearchFuelNearby()
            },
            onLongClick = { if (fuelPlace != null) placeToDelete = fuelPlace }
        )

        favorites.forEach { fav ->
            ShortcutPill(
                label = fav.label,
                icon = Icons.Filled.Bookmark,
                isConfigured = true,
                tag = "saved_place_fav_${fav.id}",
                onClick = { onSelectSavedPlace(fav) },
                onLongClick = { placeToDelete = fav }
            )
        }
    }

    setupSlotPrompt?.let { slot ->
        AlertDialog(
            onDismissRequest = { setupSlotPrompt = null },
            title = { Text("Set ${slot.displayName}") },
            text = {
                Text(
                    text = if (hasGpsFix) {
                        "Save your current GPS spot as ${slot.displayName}, or search for an address in Navigate."
                    } else {
                        "Search for your ${slot.displayName} address in Navigate and tap the Bookmark icon to pin it."
                    }
                )
            },
            confirmButton = {
                if (hasGpsFix) {
                    Button(
                        onClick = {
                            onSaveCurrentGpsForSlot(slot)
                            setupSlotPrompt = null
                        }
                    ) { Text("Use Current GPS") }
                } else {
                    Button(
                        onClick = {
                            setupSlotPrompt = null
                            onOpenNavigateToSetSlot()
                        }
                    ) { Text("Search Place") }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasGpsFix) {
                        OutlinedButton(
                            onClick = {
                                setupSlotPrompt = null
                                onOpenNavigateToSetSlot()
                            }
                        ) { Text("Search") }
                    }
                    TextButton(onClick = { setupSlotPrompt = null }) { Text("Cancel") }
                }
            }
        )
    }

    placeToDelete?.let { place ->
        AlertDialog(
            onDismissRequest = { placeToDelete = null },
            title = { Text("Remove \"${place.label}\"?") },
            text = { Text("This removes the quick shortcut from your Ride and Navigate screens.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSavedPlace(place.id)
                        placeToDelete = null
                    }
                ) { Text("Remove", color = SignalCrimson) }
            },
            dismissButton = {
                TextButton(onClick = { placeToDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutPill(
    label: String,
    icon: ImageVector,
    isConfigured: Boolean,
    tag: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        color = if (isConfigured) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag(tag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isConfigured) CopperAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isConfigured) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact dialog to save a planned destination into Home, Work, Fuel, or Favorite slot.
 */
@Composable
fun SavePlaceSlotDialog(
    placeName: String,
    onDismiss: () -> Unit,
    onSelectSlot: (SavedPlaceSlot) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save \"$placeName\"") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Pin this destination for one-tap rides:",
                    style = MaterialTheme.typography.bodySmall
                )
                SavedPlaceSlot.entries.forEach { slot ->
                    OutlinedButton(
                        onClick = {
                            onSelectSlot(slot)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        val icon = when (slot) {
                            SavedPlaceSlot.HOME -> Icons.Filled.Home
                            SavedPlaceSlot.WORK -> Icons.Filled.Work
                            SavedPlaceSlot.FUEL -> Icons.Filled.LocalGasStation
                            SavedPlaceSlot.FAVORITE -> Icons.Filled.Bookmark
                        }
                        Icon(icon, contentDescription = null, tint = PodMint, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save as ${slot.displayName}")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
