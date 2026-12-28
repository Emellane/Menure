package com.menure.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.menure.app.domain.model.AppError

@Composable
fun ErrorBanner(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actionLabel: String = "Réessayer",
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text(
                        text = actionLabel,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

fun AppError.toDisplayMessage(): String = when (this) {
    AppError.InvalidUrl -> "Adresse du serveur invalide."
    AppError.InvalidCredentials -> "Identifiants invalides ou session expirée."
    AppError.NetworkUnreachable -> "Serveur injoignable. Affichage du cache local."
    is AppError.RateLimited -> {
        val wait = retryAfterSeconds?.let { " Réessayez dans ${it}s." }.orEmpty()
        "Trop de requêtes.$wait"
    }
    is AppError.ServerError -> "Erreur serveur ($code) : $message"
    is AppError.Unknown -> message ?: "Erreur inattendue."
}
