package com.gurnoor.orbit.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role

/** Tap + optional long-press, with the theme ripple. */
fun Modifier.combinedClickableCompat(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, role: Role? = null): Modifier =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick, role = role)
