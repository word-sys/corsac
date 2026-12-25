// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.extensions

import android.app.Activity
import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogExtensionPromptBinding
import java.util.concurrent.atomic.AtomicBoolean
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import io.github.word_sys.corsac.ui.settings.ThemeController

class CorsacExtensionPromptDelegate(
    private val activityProvider: () -> Activity?,
) : WebExtensionController.PromptDelegate {

    override fun onInstallPromptRequest(
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
    ): GeckoResult<WebExtension.PermissionPromptResponse> {
        val activity = activeActivity()
            ?: return GeckoResult.fromValue(
                WebExtension.PermissionPromptResponse(false, false, false),
            )
        val result = GeckoResult<WebExtension.PermissionPromptResponse>()
        val completed = AtomicBoolean(false)
        val hasDataCollection = dataCollectionPermissions.any {
            PermissionLabels.formatDataCollectionPermission(it) != null
        }

        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) {
                if (completed.compareAndSet(false, true)) {
                    result.complete(WebExtension.PermissionPromptResponse(false, false, false))
                }
                return@runOnUiThread
            }
            val binding = buildDialogView(
                activity = activity,
                extension = extension,
                permissions = permissions,
                origins = origins,
                dataCollectionPermissions = dataCollectionPermissions,
            )
            binding.extPromptAllowPrivate.visibility = View.VISIBLE
            binding.extPromptAllowPrivate.isChecked = false
            binding.extPromptAllowDataCollection.visibility =
                if (hasDataCollection) View.VISIBLE else View.GONE
            binding.extPromptAllowDataCollection.isChecked = hasDataCollection

            AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(R.string.ext_prompt_install_title)
                .setView(binding.root)
                .setPositiveButton(R.string.ext_prompt_install_action) { _, _ ->
                    if (completed.compareAndSet(false, true)) {
                        val allowData = if (hasDataCollection) {
                            binding.extPromptAllowDataCollection.isChecked
                        } else {
                            false
                        }
                        result.complete(
                            WebExtension.PermissionPromptResponse(
                                true,
                                binding.extPromptAllowPrivate.isChecked,
                                allowData,
                            ),
                        )
                    }
                }
                .setNegativeButton(R.string.action_cancel) { _, _ ->
                    if (completed.compareAndSet(false, true)) {
                        result.complete(WebExtension.PermissionPromptResponse(false, false, false))
                    }
                }
                .setOnCancelListener {
                    if (completed.compareAndSet(false, true)) {
                        result.complete(WebExtension.PermissionPromptResponse(false, false, false))
                    }
                }
                .setOnDismissListener {
                    if (completed.compareAndSet(false, true)) {
                        result.complete(WebExtension.PermissionPromptResponse(false, false, false))
                    }
                }
                .show()
        }
        return result
    }

    override fun onUpdatePrompt(
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
    ): GeckoResult<AllowOrDeny> = showAllowDenyPrompt(
        titleRes = R.string.ext_prompt_update_title,
        positiveRes = R.string.ext_prompt_update_action,
        extension = extension,
        permissions = permissions,
        origins = origins,
        dataCollectionPermissions = dataCollectionPermissions,
    )

    override fun onOptionalPrompt(
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
    ): GeckoResult<AllowOrDeny> = showAllowDenyPrompt(
        titleRes = R.string.ext_prompt_optional_title,
        positiveRes = R.string.ext_prompt_allow_action,
        extension = extension,
        permissions = permissions,
        origins = origins,
        dataCollectionPermissions = dataCollectionPermissions,
    )

    private fun showAllowDenyPrompt(
        titleRes: Int,
        positiveRes: Int,
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
    ): GeckoResult<AllowOrDeny> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(AllowOrDeny.DENY)
        val result = GeckoResult<AllowOrDeny>()
        val completed = AtomicBoolean(false)

        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) {
                if (completed.compareAndSet(false, true)) {
                    result.complete(AllowOrDeny.DENY)
                }
                return@runOnUiThread
            }
            val binding = buildDialogView(
                activity = activity,
                extension = extension,
                permissions = permissions,
                origins = origins,
                dataCollectionPermissions = dataCollectionPermissions,
            )

            AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
                .setTitle(titleRes)
                .setView(binding.root)
                .setPositiveButton(positiveRes) { _, _ ->
                    if (completed.compareAndSet(false, true)) {
                        result.complete(AllowOrDeny.ALLOW)
                    }
                }
                .setNegativeButton(R.string.action_cancel) { _, _ ->
                    if (completed.compareAndSet(false, true)) {
                        result.complete(AllowOrDeny.DENY)
                    }
                }
                .setOnCancelListener {
                    if (completed.compareAndSet(false, true)) {
                        result.complete(AllowOrDeny.DENY)
                    }
                }
                .setOnDismissListener {
                    if (completed.compareAndSet(false, true)) {
                        result.complete(AllowOrDeny.DENY)
                    }
                }
                .show()
        }
        return result
    }

    private fun buildDialogView(
        activity: Activity,
        extension: WebExtension,
        permissions: Array<String>,
        origins: Array<String>,
        dataCollectionPermissions: Array<String>,
    ): DialogExtensionPromptBinding {
        val binding = DialogExtensionPromptBinding.inflate(LayoutInflater.from(activity))
        val meta = extension.metaData
        val name = meta.name?.takeIf { it.isNotBlank() } ?: extension.id
        val version = meta.version?.takeIf { it.isNotBlank() }.orEmpty()
        val creator = meta.creatorName?.takeIf { it.isNotBlank() }.orEmpty()

        binding.extPromptName.text = name
        val metaText = when {
            version.isNotEmpty() && creator.isNotEmpty() ->
                activity.getString(R.string.ext_prompt_version_by, version, creator)
            version.isNotEmpty() ->
                activity.getString(R.string.ext_prompt_version, version)
            else -> creator
        }
        binding.extPromptMeta.text = metaText
        binding.extPromptMeta.visibility = if (metaText.isEmpty()) View.GONE else View.VISIBLE

        val primaryColor = ThemeController.resolveThemeColor(activity, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)
        ImageViewCompat.setImageTintList(
            binding.extPromptIcon,
            ColorStateList.valueOf(primaryColor),
        )
        val iconPx = (40 * activity.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        meta.icon?.getBitmap(iconPx)?.accept(
            { bitmap ->
                if (bitmap != null && !activity.isFinishing && !activity.isDestroyed) {
                    ImageViewCompat.setImageTintList(binding.extPromptIcon, null)
                    binding.extPromptIcon.setImageBitmap(bitmap)
                }
            },
            null,
        )

        val labels = PermissionLabels.formatPermissions(
            permissions = permissions,
            origins = origins,
            dataCollectionPermissions = dataCollectionPermissions,
        )
        if (labels.isEmpty()) {
            binding.extPromptSubtitle.setText(R.string.ext_prompt_no_permissions)
            binding.extPromptPermissionsList.visibility = View.GONE
        } else {
            binding.extPromptSubtitle.setText(R.string.ext_prompt_permissions_header)
            binding.extPromptPermissionsList.visibility = View.VISIBLE
            val bottomGapPx = (4 * activity.resources.displayMetrics.density).toInt()
            for (label in labels) {
                val row = TextView(activity).apply {
                    text = "• $label"
                    textSize = 13f
                    setTextColor(primaryColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        bottomMargin = bottomGapPx
                    }
                }
                binding.extPromptPermissionsList.addView(row)
            }
        }
        return binding
    }

    private fun activeActivity(): Activity? =
        activityProvider()?.takeUnless { it.isFinishing || it.isDestroyed }
}
