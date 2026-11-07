package com.gurnoor.orbit.ui

import androidx.compose.runtime.Composable
import com.gurnoor.orbit.DeepLink
import com.gurnoor.orbit.data.AppContainer

@Composable
fun OrbitRoot(
    container: AppContainer,
    onboardingDone: Boolean,
    deepLink: DeepLink?,
    onDeepLinkHandled: () -> Unit,
) {
    ComponentGallery()
}
