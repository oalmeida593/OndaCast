package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AppThemeMode

@Composable
fun ThemeModeMenuButton(
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("theme_mode_button"),
        ) {
            Icon(
                imageVector = themeModeIcon(themeMode),
                contentDescription = stringResource(R.string.theme_selector_cd),
                tint = MaterialTheme.colorScheme.onBackground,
            )
        }

        ThemeModeDropdownMenu(
            expanded = expanded,
            themeMode = themeMode,
            onDismiss = { expanded = false },
            onSelectThemeMode = {
                expanded = false
                onSelectThemeMode(it)
            },
        )
    }
}

@Composable
fun ThemeModeChip(
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val modeLabel = themeModeLabel(themeMode)

    Box(modifier = modifier) {
        AssistChip(
            onClick = { expanded = true },
            leadingIcon = {
                Icon(
                    imageVector = themeModeIcon(themeMode),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = {
                Text(text = stringResource(R.string.theme_chip_label, modeLabel))
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.surface,
                labelColor = MaterialTheme.colorScheme.onSurface,
                leadingIconContentColor = MaterialTheme.colorScheme.secondary,
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("theme_mode_chip"),
        )

        ThemeModeDropdownMenu(
            expanded = expanded,
            themeMode = themeMode,
            onDismiss = { expanded = false },
            onSelectThemeMode = {
                expanded = false
                onSelectThemeMode(it)
            },
        )
    }
}

@Composable
private fun ThemeModeDropdownMenu(
    expanded: Boolean,
    themeMode: AppThemeMode,
    onDismiss: () -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        AppThemeMode.entries.forEach { mode ->
            val selected = mode == themeMode
            DropdownMenuItem(
                text = {
                    Text(
                        text = themeModeLabel(mode),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = themeModeIcon(mode),
                        contentDescription = null,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                trailingIcon = if (selected) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    null
                },
                onClick = { onSelectThemeMode(mode) },
                modifier = Modifier.testTag("theme_option_${mode.name}"),
            )
        }
    }
}

private fun themeModeIcon(mode: AppThemeMode): ImageVector = when (mode) {
    AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
    AppThemeMode.DARK -> Icons.Rounded.DarkMode
    AppThemeMode.LIGHT -> Icons.Rounded.LightMode
}

@Composable
private fun themeModeLabel(mode: AppThemeMode): String = when (mode) {
    AppThemeMode.SYSTEM -> stringResource(R.string.theme_mode_system)
    AppThemeMode.DARK -> stringResource(R.string.theme_mode_dark)
    AppThemeMode.LIGHT -> stringResource(R.string.theme_mode_light)
}
