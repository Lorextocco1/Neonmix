package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.remote.openAppNetworkSettingsScreen
import com.example.data.remote.openInternetOrWifiPanel
import com.example.network.ConnectivityState
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight

@Composable
fun StartupConsentsDialog(
    folderCount: Int,
    connectivity: ConnectivityState,
    notificationsGranted: Boolean,
    onRequestFolderAccess: () -> Unit,
    onRequestNotificationsPermission: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val hasFolderConsent = folderCount > 0
    val isWifiReady = connectivity.isOnline && !connectivity.isAppNetworkBlocked

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .neonBacklight(
                        primaryColor = colorScheme.primary,
                        secondaryColor = colorScheme.tertiary,
                        cornerRadius = 26.dp,
                        blurRadius = 14.dp,
                        spread = 3.dp,
                        intensity = 0.50f,
                    )
                    .clip(CircleShape)
                    .marbleGlass(
                        tintColor = colorScheme.primaryContainer,
                        accentColor = colorScheme.primary,
                        highlightColor = colorScheme.onSurface,
                        cornerRadius = 26.dp,
                        glassAlpha = 0.80f,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.consents_dialog_title),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.consents_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )

                // 1. Memoria & Cartella musicale
                ConsentCard(
                    icon = Icons.Rounded.FolderOpen,
                    title = stringResource(R.string.consents_storage_title),
                    description = stringResource(R.string.consents_storage_desc),
                    statusLabel = if (hasFolderConsent) {
                        stringResource(R.string.consents_storage_granted, folderCount)
                    } else {
                        stringResource(R.string.consents_storage_pending)
                    },
                    statusGranted = hasFolderConsent,
                    statusContainer = if (hasFolderConsent) {
                        colorScheme.primaryContainer
                    } else {
                        colorScheme.tertiaryContainer
                    },
                    statusContent = if (hasFolderConsent) {
                        colorScheme.onPrimaryContainer
                    } else {
                        colorScheme.onTertiaryContainer
                    },
                ) {
                    Button(
                        onClick = onRequestFolderAccess,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("consent_storage_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.consents_storage_cta),
                            modifier = Modifier.padding(start = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // 2. Wi-Fi & Rete app
                val wifiStatusLabel = when {
                    connectivity.isAppNetworkBlocked -> stringResource(R.string.consents_wifi_blocked)
                    connectivity.isOnline -> stringResource(R.string.consents_wifi_granted)
                    else -> stringResource(R.string.consents_wifi_offline)
                }
                val wifiStatusBg = when {
                    connectivity.isAppNetworkBlocked -> colorScheme.errorContainer
                    connectivity.isOnline -> colorScheme.primaryContainer
                    else -> colorScheme.secondaryContainer
                }
                val wifiStatusFg = when {
                    connectivity.isAppNetworkBlocked -> colorScheme.onErrorContainer
                    connectivity.isOnline -> colorScheme.onPrimaryContainer
                    else -> colorScheme.onSecondaryContainer
                }

                ConsentCard(
                    icon = if (isWifiReady) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    title = stringResource(R.string.consents_wifi_title),
                    description = stringResource(R.string.consents_wifi_desc),
                    statusLabel = wifiStatusLabel,
                    statusGranted = isWifiReady,
                    statusContainer = wifiStatusBg,
                    statusContent = wifiStatusFg,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { openInternetOrWifiPanel(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("consent_wifi_panel_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.consents_wifi_panel_cta),
                                modifier = Modifier.padding(start = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { openAppNetworkSettingsScreen(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("consent_wifi_app_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.consents_wifi_app_cta),
                                modifier = Modifier.padding(start = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 3. Notifiche & Mini Player di sistema (Android 13+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ConsentCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = stringResource(R.string.consents_notifications_title),
                        description = stringResource(R.string.consents_notifications_desc),
                        statusLabel = if (notificationsGranted) {
                            stringResource(R.string.consents_notifications_granted)
                        } else {
                            stringResource(R.string.consents_notifications_pending)
                        },
                        statusGranted = notificationsGranted,
                        statusContainer = if (notificationsGranted) {
                            colorScheme.primaryContainer
                        } else {
                            colorScheme.tertiaryContainer
                        },
                        statusContent = if (notificationsGranted) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onTertiaryContainer
                        },
                    ) {
                        Button(
                            onClick = onRequestNotificationsPermission,
                            enabled = !notificationsGranted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("consent_notifications_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (notificationsGranted) {
                                        R.string.consents_notifications_granted
                                    } else {
                                        R.string.consents_notifications_cta
                                    },
                                ),
                                modifier = Modifier.padding(start = 8.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("consent_continue_button"),
            ) {
                Text(text = stringResource(R.string.consents_continue))
            }
        },
    )
}

@Composable
private fun ConsentCard(
    icon: ImageVector,
    title: String,
    description: String,
    statusLabel: String,
    statusGranted: Boolean,
    statusContainer: Color,
    statusContent: Color,
    actionContent: @Composable () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.85f))
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(statusContainer.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = statusContent,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = statusContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (statusGranted) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = statusContent,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusContent,
                            maxLines = 1,
                        )
                    }
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )

            actionContent()
        }
    }
}
