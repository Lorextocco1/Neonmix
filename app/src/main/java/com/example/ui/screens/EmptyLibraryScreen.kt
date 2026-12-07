package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.ScanStatus
import com.example.ui.theme.marbleGlass
import com.example.ui.theme.neonBacklight
import com.example.ui.theme.neonCircleBacklight

@Composable
fun EmptyLibraryScreen(
    scanStatus: ScanStatus,
    onAddFolderClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 28.dp, end = 28.dp, bottom = 84.dp),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = scanStatus,
            transitionSpec = {
                fadeIn(tween(240)) togetherWith fadeOut(tween(180))
            },
            label = "empty_vs_scanning",
        ) { status ->
            when (status) {
                is ScanStatus.Idle -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 400.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        ExpressivePlusButton(
                            onClick = onAddFolderClick,
                        )

                        Spacer(modifier = Modifier.height(30.dp))

                        Text(
                            text = stringResource(R.string.empty_title),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                is ScanStatus.Scanning -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 400.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier.size(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 5.dp,
                                strokeCap = StrokeCap.Round,
                                color = colorScheme.primary,
                                trackColor = colorScheme.surfaceContainerHighest,
                                modifier = Modifier.size(114.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .neonBacklight(
                                        primaryColor = colorScheme.primary,
                                        secondaryColor = colorScheme.tertiary,
                                        cornerRadius = 26.dp,
                                        blurRadius = 20.dp,
                                        spread = 4.dp,
                                        intensity = 0.65f,
                                    )
                                    .clip(RoundedCornerShape(26.dp))
                                    .marbleGlass(
                                        tintColor = colorScheme.primaryContainer,
                                        accentColor = colorScheme.primary,
                                        highlightColor = colorScheme.onSurface,
                                        cornerRadius = 26.dp,
                                        glassAlpha = 0.72f,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(34.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(26.dp))

                        Text(
                            text = stringResource(R.string.scanning_title),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = stringResource(
                                R.string.scanning_progress,
                                status.progress.foundTracks,
                                status.progress.scannedFolders,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.primary,
                            textAlign = TextAlign.Center,
                        )

                        if (status.progress.currentFolderName.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .marbleGlass(
                                        tintColor = colorScheme.surfaceContainerHigh,
                                        accentColor = colorScheme.primary,
                                        highlightColor = colorScheme.onSurface,
                                        cornerRadius = 20.dp,
                                        glassAlpha = 0.68f,
                                    ),
                            ) {
                                Text(
                                    text = status.progress.currentFolderName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressivePlusButton(
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val infiniteTransition = rememberInfiniteTransition(label = "plus_breathing")
    val breathingGlow by infiniteTransition.animateFloat(
        initialValue = 0.56f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "plus_glow_pulse",
    )

    val pressBoost by animateFloatAsState(
        targetValue = if (isPressed) 1.0f else breathingGlow,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "plus_press_glow",
    )

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "plus_btn_scale",
    )

    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 44.dp else 32.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "plus_btn_corner",
    )

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = Modifier
            .size(106.dp)
            .neonCircleBacklight(
                color = colorScheme.primary,
                secondaryColor = colorScheme.tertiary,
                blurRadius = 38.dp,
                spread = 22.dp,
                intensity = pressBoost * 0.65f,
            )
            .scale(scale)
            .minimumInteractiveComponentSize()
            .neonBacklight(
                primaryColor = colorScheme.primary,
                secondaryColor = colorScheme.tertiary,
                cornerRadius = cornerRadius,
                blurRadius = 24.dp,
                spread = 5.dp,
                intensity = pressBoost,
            )
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        colorScheme.primary.copy(alpha = 0.88f),
                        colorScheme.tertiary.copy(alpha = 0.88f),
                    ),
                ),
            )
            .marbleGlass(
                tintColor = colorScheme.primary,
                accentColor = colorScheme.tertiary,
                highlightColor = ColorSurfaceHighlight,
                cornerRadius = cornerRadius,
                glassAlpha = 0.25f,
                veinIntensity = 1.25f,
                borderWidth = 1.2.dp,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
            )
            .testTag("add_folder_center_button"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = stringResource(R.string.cd_add_folder),
            tint = colorScheme.onPrimary,
            modifier = Modifier.size(46.dp),
        )
    }
}

private val ColorSurfaceHighlight = androidx.compose.ui.graphics.Color(0xFFFFFFFF)
