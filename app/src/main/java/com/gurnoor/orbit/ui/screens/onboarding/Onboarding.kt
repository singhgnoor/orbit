package com.gurnoor.orbit.ui.screens.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.gurnoor.orbit.R
import com.gurnoor.orbit.ui.OrbitScreen
import com.gurnoor.orbit.ui.components.CalmLink
import com.gurnoor.orbit.ui.components.Kicker
import com.gurnoor.orbit.ui.components.OrbitButton
import com.gurnoor.orbit.ui.components.OrbitCard
import com.gurnoor.orbit.ui.components.OrbitIcons
import com.gurnoor.orbit.ui.components.OrbitTextField
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * First run: one calm screen. Name, then a plain explanation of the evening nudge before the
 * system permission prompt (Android 13+ needs POST_NOTIFICATIONS at runtime).
 */
@Composable
fun OnboardingScreen(onFinish: (name: String) -> Unit, onRestore: (() -> Unit)? = null) {
    var name by rememberSaveable { mutableStateOf("") }
    // The system dialog only appears after the user chose "Allow" here.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onFinish(name) }

    OrbitScreen(
        bottom = {
            OrbitButton(
                stringResource(R.string.onboard_allow),
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else onFinish(name)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            CalmLink(stringResource(R.string.onboard_skip), onClick = { onFinish(name) }, modifier = Modifier.fillMaxWidth())
            if (onRestore != null) CalmLink(stringResource(R.string.onboard_restore), onClick = onRestore, modifier = Modifier.fillMaxWidth())
        },
    ) {
        item(key = "mark") {
            Image(
                painterResource(R.drawable.ic_launcher_foreground), null,
                modifier = Modifier.size(OrbitTheme.sizes.revealOrbit).offset(x = -OrbitTheme.spacing.xxl),
            )
        }
        item(key = "title") {
            Kicker(stringResource(R.string.onboard_kicker))
            Spacer(Modifier.height(OrbitTheme.spacing.xxs))
            Text(stringResource(R.string.onboard_title), style = OrbitTheme.type.titleLg, color = OrbitTheme.colors.textPrimary)
            Spacer(Modifier.height(OrbitTheme.spacing.sm))
            Text(stringResource(R.string.onboard_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
        }
        item(key = "name") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboard_name_q), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                OrbitTextField(name, { name = it }, stringResource(R.string.onboard_name_hint), focusBorder = true)
            }
        }
        item(key = "notif") {
            OrbitCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(OrbitIcons.Moon, null, tint = OrbitTheme.colors.textPowder, modifier = Modifier.size(OrbitTheme.sizes.icon))
                    Spacer(Modifier.width(OrbitTheme.spacing.sm))
                    Text(stringResource(R.string.onboard_notif_title), style = OrbitTheme.type.bodyEmphasis, color = OrbitTheme.colors.textPrimary)
                }
                Spacer(Modifier.height(OrbitTheme.spacing.sm))
                Text(stringResource(R.string.onboard_notif_body), style = OrbitTheme.type.bodyMd, color = OrbitTheme.colors.textSecondary)
            }
        }
        item { Spacer(Modifier.padding(OrbitTheme.spacing.xs)) }
    }
}

@Preview(widthDp = 412, heightDp = 917, showBackground = true)
@Composable
private fun OnboardingPreview() = OrbitTheme { OnboardingScreen(onFinish = {}) }
