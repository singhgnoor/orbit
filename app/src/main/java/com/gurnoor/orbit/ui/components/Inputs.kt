package com.gurnoor.orbit.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.gurnoor.orbit.ui.theme.OrbitTheme

/**
 * Plain input on a card-raised (or white) fill with a placeholder.
 * [singleLine] + [onDone] makes Enter submit (used for capture fields).
 */
@Composable
fun OrbitTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = OrbitTheme.type.bodyMd,
    fill: Color = OrbitTheme.colors.bgCardRaised,
    singleLine: Boolean = true,
    minLines: Int = 1,
    leadingIcon: ImageVector? = null,
    imeAction: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
    focusBorder: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    /** Password: no capitalisation, no suggestions, a password keyboard. */
    secret: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = OrbitTheme.shapes.md
    val border = if (focusBorder && focused) OrbitTheme.colors.accentPowder else Color.Transparent
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        textStyle = style.copy(color = OrbitTheme.colors.textPrimary),
        singleLine = singleLine,
        minLines = minLines,
        cursorBrush = SolidColor(OrbitTheme.colors.textPowder),
        visualTransformation = visualTransformation,
        keyboardOptions = if (secret) {
            KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, imeAction = imeAction)
        } else {
            KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = imeAction)
        },
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }, onSend = { onDone?.invoke() }),
        decorationBox = { inner ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = OrbitTheme.sizes.touchTarget)
                    .clip(shape)
                    .background(fill)
                    .border(BorderStroke(OrbitTheme.sizes.selectedBorder, border), shape)
                    .padding(horizontal = OrbitTheme.spacing.md, vertical = OrbitTheme.spacing.sm),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leadingIcon != null) {
                    Icon(leadingIcon, null, tint = OrbitTheme.colors.textMuted, modifier = Modifier.size(OrbitTheme.sizes.icon))
                    Spacer(Modifier.width(OrbitTheme.spacing.sm))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = OrbitTheme.colors.textMuted)
                    inner()
                }
            }
        },
    )
}

/** Bottom sheet in Orbit's language: white, xl top corners, small hairline handle. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbitSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = OrbitTheme.colors.bgCard,
        contentColor = OrbitTheme.colors.textPrimary,
        scrimColor = OrbitTheme.colors.scrim,
        tonalElevation = OrbitTheme.spacing.xxs * 0,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = OrbitTheme.spacing.xl, topEnd = OrbitTheme.spacing.xl,
        ),
        dragHandle = {
            Box(
                Modifier.padding(top = OrbitTheme.spacing.sm)
                    .size(OrbitTheme.sizes.sheetHandleWidth, OrbitTheme.sizes.sheetHandleHeight)
                    .clip(OrbitTheme.shapes.pill)
                    .background(OrbitTheme.colors.lineHairline),
            )
        },
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = OrbitTheme.spacing.screen)
                .padding(top = OrbitTheme.spacing.md, bottom = OrbitTheme.spacing.xl),
            content = content,
        )
        Spacer(Modifier.height(OrbitTheme.spacing.xxs))
    }
}
