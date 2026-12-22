// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.graphics.Bitmap
import org.mozilla.geckoview.WebExtension

enum class ExtensionActionType {
    BROWSER_ACTION,
    PAGE_ACTION,
}

data class ActionOverride(
    val title: String? = null,
    val badgeText: String? = null,
    val badgeBackgroundColor: Int? = null,
    val badgeTextColor: Int? = null,
    val enabled: Boolean? = null,
    val iconBitmap: Bitmap? = null,
    val rawAction: WebExtension.Action? = null,
)

data class ExtensionActionState(
    val extensionId: String,
    val extensionName: String,
    val type: ExtensionActionType,
    val title: String,
    val badgeText: String? = null,
    val badgeBackgroundColor: Int? = null,
    val badgeTextColor: Int? = null,
    val enabled: Boolean = true,
    val iconBitmap: Bitmap? = null,
    val rawAction: WebExtension.Action? = null,
) {
    companion object {
        fun merge(
            defaultState: ExtensionActionState?,
            overrideState: ActionOverride?,
            extensionId: String,
            extensionName: String,
            type: ExtensionActionType,
        ): ExtensionActionState {
            val resolvedTitle = overrideState?.title ?: defaultState?.title ?: extensionName
            val resolvedBadge = if (overrideState?.badgeText != null) {
                overrideState.badgeText.takeIf { it.isNotEmpty() }
            } else {
                defaultState?.badgeText?.takeIf { it.isNotEmpty() }
            }
            val resolvedBg = overrideState?.badgeBackgroundColor ?: defaultState?.badgeBackgroundColor
            val resolvedFg = overrideState?.badgeTextColor ?: defaultState?.badgeTextColor
            val resolvedEnabled = overrideState?.enabled
                ?: defaultState?.enabled
                ?: (type == ExtensionActionType.BROWSER_ACTION)
            val resolvedIcon = overrideState?.iconBitmap ?: defaultState?.iconBitmap
            val resolvedRaw = overrideState?.rawAction ?: defaultState?.rawAction
            return ExtensionActionState(
                extensionId = extensionId,
                extensionName = extensionName,
                type = type,
                title = resolvedTitle,
                badgeText = resolvedBadge,
                badgeBackgroundColor = resolvedBg,
                badgeTextColor = resolvedFg,
                enabled = resolvedEnabled,
                iconBitmap = resolvedIcon,
                rawAction = resolvedRaw,
            )
        }

        fun fromGeckoAction(
            extension: WebExtension,
            type: ExtensionActionType,
            action: WebExtension.Action,
            iconBitmap: Bitmap? = null,
        ): ExtensionActionState {
            val extName = extension.metaData.name?.takeIf { it.isNotBlank() } ?: extension.id
            val defaultEnabled = type == ExtensionActionType.BROWSER_ACTION
            return ExtensionActionState(
                extensionId = extension.id,
                extensionName = extName,
                type = type,
                title = action.title?.takeIf { it.isNotBlank() } ?: extName,
                badgeText = action.badgeText?.takeIf { it.isNotEmpty() },
                badgeBackgroundColor = action.badgeBackgroundColor,
                badgeTextColor = action.badgeTextColor,
                enabled = action.enabled ?: defaultEnabled,
                iconBitmap = iconBitmap,
                rawAction = action,
            )
        }
    }
}
