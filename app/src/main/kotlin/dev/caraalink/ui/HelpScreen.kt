package dev.caraalink.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.theme.ExpressiveMotion

@Composable
fun HelpScreen(onBack: () -> Unit, onRunSetup: () -> Unit) {
    val context = LocalContext.current
    OneUiSubScreen(stringResource(R.string.help), onBack) {
        GroupedCard {
            ExpandableHelpRow(R.string.help_blank_q, R.string.help_blank_a, showMenu = true, initiallyExpanded = true)
            SettingsDivider()
            ExpandableHelpRow(R.string.help_tap_q, R.string.help_tap_a, showMenu = true)
            SettingsDivider()
            ExpandableHelpRow(R.string.help_ask_q, R.string.help_ask_a, showMenu = false)
            SettingsDivider()
            ExpandableHelpRow(R.string.help_wireless_q, R.string.help_wireless_a, showMenu = false)
        }
        Spacer(Modifier.height(16.dp))
        ExpressivePrimaryButton(
            text = stringResource(R.string.help_setup_again),
            onClick = {
                AppSettings.setSetupComplete(context, false)
                AppSettings.setDevModeConfirmed(context, false)
                onRunSetup()
            },
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun ExpandableHelpRow(
    question: Int,
    answer: Int,
    showMenu: Boolean,
    initiallyExpanded: Boolean = false,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val chevronAngle by animateFloatAsState(if (expanded) 180f else 0f, ExpressiveMotion.fastSpatial(), label = "chevron")
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .animateContentSize(ExpressiveMotion.defaultSpatial())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(question),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.rotate(chevronAngle),
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(answer),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            if (showMenu) {
                Spacer(Modifier.height(12.dp))
                MenuHint(stringResource(R.string.menu_start_server))
            }
        }
    }
}
