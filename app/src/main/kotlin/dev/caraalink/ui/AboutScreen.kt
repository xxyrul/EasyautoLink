package dev.caraalink.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.caraalink.BuildConfig
import dev.caraalink.R

private const val MAINTAINER_URL = "https://gitea.com/xvyrul"
private const val SOURCE_URL = "https://gitea.com/xvyrul/EasyautoLink"
private const val LICENSE_URL = "https://gitea.com/xvyrul/EasyautoLink/src/branch/main/LICENSE"
private const val UPSTREAM_URL = "https://github.com/alimorgaan/AA-Bridge"
private const val CREDIT_URL = "https://github.com/JObersi10/CarAALink"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    val open: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    OneUiSubScreen(stringResource(R.string.settings_about), onBack) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_stat_bridge),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
            Spacer(Modifier.height(4.dp))
            Text(
                "v${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.about_fork_notice),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        GroupedCard {
            SettingsItemRow(
                icon = Icons.Rounded.Person,
                title = stringResource(R.string.about_maintainer),
                subtitle = MAINTAINER_URL.removePrefix("https://"),
                onClick = { open(MAINTAINER_URL) },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.Code,
                title = stringResource(R.string.about_source),
                subtitle = SOURCE_URL.removePrefix("https://"),
                onClick = { open(SOURCE_URL) },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.Description,
                title = stringResource(R.string.about_license),
                onClick = { open(LICENSE_URL) },
            )
        }

        GroupedCard(title = "Credits") {
            SettingsItemRow(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.about_upstream),
                subtitle = UPSTREAM_URL.removePrefix("https://"),
                onClick = { open(UPSTREAM_URL) },
            )
            SettingsDivider()
            SettingsItemRow(
                icon = Icons.Rounded.History,
                title = stringResource(R.string.about_credit),
                subtitle = CREDIT_URL.removePrefix("https://"),
                onClick = { open(CREDIT_URL) },
            )
        }
    }
}
