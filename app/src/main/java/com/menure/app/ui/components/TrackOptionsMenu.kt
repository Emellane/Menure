package com.menure.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun MediaOptionsMenu(
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onGoToArtist: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "Options",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Lire ensuite",
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                },
                onClick = {
                    expanded = false
                    onPlayNext()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = "Ajouter à la file",
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                },
                onClick = {
                    expanded = false
                    onAddToQueue()
                },
            )
            if (onGoToArtist != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Aller à l'artiste",
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    },
                    onClick = {
                        expanded = false
                        onGoToArtist()
                    },
                )
            }
            if (onAddToPlaylist != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Ajouter à une playlist",
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    },
                    onClick = {
                        expanded = false
                        onAddToPlaylist()
                    },
                )
            }
            if (onRemoveFromPlaylist != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Retirer de la playlist",
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    },
                    onClick = {
                        expanded = false
                        onRemoveFromPlaylist()
                    },
                )
            }
        }
    }
}
