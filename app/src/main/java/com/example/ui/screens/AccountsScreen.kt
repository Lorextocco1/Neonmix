package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.ui.ArtistPlaylist
import com.example.ui.NeonMixUiState
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.data.local.NavidromeAccountEntity
import com.example.ui.NavidromeAuthStatus

@Composable
fun AccountsScreen(
    uiState: NeonMixUiState,
    onOpenBrowserBridge: (initialArtistIndex: Int, autoDetectAll: Boolean) -> Unit,
    onImportIconUris: (uris: List<Uri>, targetArtist: ArtistPlaylist?) -> Unit,
    onLoginNavidrome: (serverUrl: String, username: String, password: String) -> Unit,
    onSyncNavidrome: () -> Unit,
    onLogoutNavidrome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasMiniPlayer = uiState.playback.currentSong != null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = if (hasMiniPlayer) 188.dp else 108.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "browser_linked_card") {
            InvidiousBrowserCard(
                artists = uiState.artistPlaylists,
                isAppNetworkBlocked = uiState.connectivity.isAppNetworkBlocked,
                onOpenIntegratedBrowser = { idx, autoDetect ->
                    onOpenBrowserBridge(idx, autoDetect)
                },
                onImportIconUris = onImportIconUris,
            )
        }

        item(key = "navidrome_account_card") {
            NavidromeAccountCard(
                account = uiState.navidromeAccount,
                syncedTrackCount = uiState.navidromeAllSongs.size,
                authStatus = uiState.navidromeAuthStatus,
                onLogin = onLoginNavidrome,
                onSync = onSyncNavidrome,
                onLogout = onLogoutNavidrome,
            )
        }
    }
}

@Composable
private fun NavidromeAccountCard(
    account: NavidromeAccountEntity?,
    syncedTrackCount: Int,
    authStatus: NavidromeAuthStatus,
    onLogin: (serverUrl: String, username: String, password: String) -> Unit,
    onSync: () -> Unit,
    onLogout: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isConnecting = authStatus is NavidromeAuthStatus.Connecting
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.primary,
                secondaryColor = colorScheme.tertiary,
                cornerRadius = 24.dp,
                blurRadius = 16.dp,
                spread = 2.dp,
                intensity = 0.36f,
            )
            .clip(shape)
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerLow,
                accentColor = colorScheme.primary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 24.dp,
                glassAlpha = 0.72f,
                veinIntensity = 0.85f,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = stringResource(R.string.navidrome_card_title),
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.navidrome_card_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = if (account != null) {
                            stringResource(
                                R.string.navidrome_card_subtitle_connected,
                                account.username,
                                syncedTrackCount,
                            )
                        } else {
                            stringResource(R.string.navidrome_card_subtitle_idle)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.primary,
                    )
                }
            }

            if (account == null) {
                Text(
                    text = stringResource(R.string.navidrome_card_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text(stringResource(R.string.navidrome_server_label)) },
                    placeholder = { Text(stringResource(R.string.navidrome_server_placeholder)) },
                    singleLine = true,
                    enabled = !isConnecting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("navidrome_server_input"),
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.navidrome_username_label)) },
                    singleLine = true,
                    enabled = !isConnecting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Next,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("navidrome_username_input"),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.navidrome_password_label)) },
                    singleLine = true,
                    enabled = !isConnecting,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(R.string.navidrome_cd_toggle_password),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("navidrome_password_input"),
                )

                if (isConnecting) {
                    val status = authStatus as? NavidromeAuthStatus.Connecting
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = status?.message ?: stringResource(R.string.navidrome_connecting_msg),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.primary,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                        )
                    }
                }

                val canSubmit = !isConnecting &&
                    serverUrl.isNotBlank() &&
                    username.isNotBlank() &&
                    password.isNotEmpty()
                CompactActionChip(
                    label = stringResource(R.string.navidrome_login_cta),
                    icon = Icons.Rounded.Login,
                    containerColor = if (canSubmit) {
                        colorScheme.primary
                    } else {
                        colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (canSubmit) {
                        colorScheme.onPrimary
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    onClick = {
                        if (canSubmit) {
                            onLogin(serverUrl, username, password)
                        }
                    },
                    testTag = "navidrome_login_button",
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colorScheme.surface.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = account.serverUrl,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (account.serverVersion.isNotBlank()) {
                            Text(
                                text = account.serverVersion,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (isConnecting) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactActionChip(
                        label = stringResource(R.string.navidrome_sync_cta),
                        icon = Icons.Rounded.Sync,
                        containerColor = colorScheme.primaryContainer,
                        contentColor = colorScheme.onPrimaryContainer,
                        onClick = { if (!isConnecting) onSync() },
                        testTag = "navidrome_sync_button",
                        modifier = Modifier.weight(1f),
                    )
                    CompactActionChip(
                        label = stringResource(R.string.navidrome_logout_cta),
                        icon = Icons.Rounded.Logout,
                        containerColor = colorScheme.errorContainer,
                        contentColor = colorScheme.onErrorContainer,
                        onClick = { if (!isConnecting) onLogout() },
                        testTag = "navidrome_logout_button",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun InvidiousBrowserCard(
    artists: List<ArtistPlaylist>,
    isAppNetworkBlocked: Boolean,
    onOpenIntegratedBrowser: (initialArtistIndex: Int, autoDetectAll: Boolean) -> Unit,
    onImportIconUris: (uris: List<Uri>, targetArtist: ArtistPlaylist?) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val unknownLabel = stringResource(R.string.unknown_artist).lowercase()
    val syncableArtists = remember(artists, unknownLabel) {
        artists.filter { it.id != unknownLabel && it.songs.isNotEmpty() }
    }
    val missingArtists = remember(syncableArtists) {
        syncableArtists.filter { it.channelAvatarUrl.isNullOrBlank() }
    }
    val selectableArtists = remember(missingArtists, syncableArtists) {
        missingArtists.ifEmpty { syncableArtists }
    }

    var selectedIdx by remember(selectableArtists.size) { mutableIntStateOf(0) }
    val safeIdx = selectedIdx.coerceIn(0, (selectableArtists.size - 1).coerceAtLeast(0))
    val currentTarget = selectableArtists.getOrNull(safeIdx)

    val importPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                onImportIconUris(uris, if (uris.size == 1) currentTarget else null)
            }
        },
    )

    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .neonBacklight(
                primaryColor = colorScheme.secondary,
                secondaryColor = colorScheme.primary,
                cornerRadius = 24.dp,
                blurRadius = 16.dp,
                spread = 2.dp,
                intensity = 0.34f,
            )
            .clip(shape)
            .marbleGlass(
                tintColor = colorScheme.surfaceContainerLow,
                accentColor = colorScheme.secondary,
                highlightColor = colorScheme.onSurface,
                cornerRadius = 24.dp,
                glassAlpha = 0.72f,
                veinIntensity = 0.85f,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colorScheme.secondary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = stringResource(R.string.browser_card_title),
                        tint = colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.browser_card_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = if (missingArtists.isNotEmpty()) {
                            stringResource(R.string.browser_missing_artists_count, missingArtists.size)
                        } else if (syncableArtists.isNotEmpty()) {
                            stringResource(R.string.browser_all_artists_paired)
                        } else {
                            stringResource(R.string.newpipe_sync_empty_library)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.secondary,
                    )
                }
            }

            Text(
                text = stringResource(R.string.browser_card_desc),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )

            Surface(
                shape = CircleShape,
                color = colorScheme.secondaryContainer.copy(alpha = 0.65f),
            ) {
                Text(
                    text = stringResource(R.string.browser_invidious_badge),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (isAppNetworkBlocked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.errorContainer.copy(alpha = 0.86f))
                        .clickable { openAppNetworkSettingsScreen(context) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.browser_app_blocked_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.network_open_app_settings),
                        tint = colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            if (currentTarget != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colorScheme.surface.copy(alpha = 0.50f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { if (safeIdx > 0) selectedIdx = safeIdx - 1 },
                        enabled = safeIdx > 0,
                        modifier = Modifier.testTag("browser_artist_prev"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.previous_track),
                        )
                    }

                    Text(
                        text = "${safeIdx + 1}/${selectableArtists.size} · ${currentTarget.artistName}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp),
                    )

                    IconButton(
                        onClick = { if (safeIdx < selectableArtists.lastIndex) selectedIdx = safeIdx + 1 },
                        enabled = safeIdx < selectableArtists.lastIndex,
                        modifier = Modifier.testTag("browser_artist_next"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = stringResource(R.string.next_track),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CompactActionChip(
                        label = stringResource(R.string.browser_open_integrated),
                        icon = Icons.Rounded.Public,
                        containerColor = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer,
                        onClick = { onOpenIntegratedBrowser(safeIdx, false) },
                        testTag = "browser_integrated_button",
                        modifier = Modifier.weight(1f),
                    )
                    CompactActionChip(
                        label = stringResource(R.string.browser_detect_all_cta),
                        icon = Icons.Rounded.AutoAwesome,
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                        onClick = { onOpenIntegratedBrowser(safeIdx, true) },
                        testTag = "browser_detect_all_button",
                        modifier = Modifier.weight(1f),
                    )
                }

                CompactActionChip(
                    label = stringResource(R.string.browser_import_icons),
                    icon = Icons.Rounded.Download,
                    containerColor = colorScheme.tertiaryContainer,
                    contentColor = colorScheme.onTertiaryContainer,
                    onClick = { importPickerLauncher.launch(arrayOf("image/*")) },
                    testTag = "browser_import_icons_button",
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .clickable(
                onClick = onClick,
                indication = ripple(),
                interactionSource = null,
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
