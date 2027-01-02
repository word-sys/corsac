// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui.downloads

import android.content.Context
import android.content.res.ColorStateList
import android.net.Uri
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.ItemDownloadBinding
import io.github.word_sys.corsac.storage.entity.DownloadEntity
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeController
import java.util.Locale

class DownloadsAdapter(
    private val onItemClick: (DownloadEntity) -> Unit,
    private val onItemOptionsClick: (DownloadEntity) -> Unit,
    private val onPauseClick: ((DownloadEntity) -> Unit)? = null,
    private val onResumeClick: ((DownloadEntity) -> Unit)? = null,
    private val onCancelClick: ((DownloadEntity) -> Unit)? = null,
    private val onRetryClick: ((DownloadEntity) -> Unit)? = null,
    private val speedProvider: (Long) -> Long = { 0L },
) : ListAdapter<DownloadEntity, DownloadsAdapter.ViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemDownloadBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_PROGRESS }) {
            holder.bindProgressOnly(getItem(position))
            return
        }
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemDownloadBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bindProgressOnly(entity: DownloadEntity) {
            val ctx = binding.root.context
            binding.downloadItemMeta.text = formatMetadata(ctx, entity)
            val isRunningOrPending = entity.status == DownloadEntity.STATUS_PENDING ||
                entity.status == DownloadEntity.STATUS_RUNNING
            val isPaused = entity.status == DownloadEntity.STATUS_PAUSED
            val showProgress = isRunningOrPending || isPaused
            if (showProgress) {
                binding.downloadItemProgress.visibility = View.VISIBLE
                if (entity.totalBytes > 0L) {
                    binding.downloadItemProgress.isIndeterminate = false
                    val percent = ((entity.downloadedBytes * 100L) / entity.totalBytes)
                        .toInt()
                        .coerceIn(0, 100)
                    binding.downloadItemProgress.progress = percent
                } else {
                    binding.downloadItemProgress.isIndeterminate = !isPaused
                }
            } else {
                binding.downloadItemProgress.visibility = View.GONE
            }
        }

        fun bind(entity: DownloadEntity) {
            val ctx = binding.root.context
            val tokens = ThemeController.activeTokens(ctx)
            val hairlinePx = ctx.resources.getDimensionPixelSize(R.dimen.chrome_hairline).coerceAtLeast(1)
            val strokePx = if (tokens.showBorders) hairlinePx else 0

            binding.downloadItemFilename.text = entity.filename
            binding.downloadItemFilename.setTextColor(tokens.textPrimary)
            binding.downloadItemMeta.setTextColor(tokens.textSecondary)

            val iconRes = resolveMimeIcon(entity.mimeType, entity.filename)
            binding.downloadItemIcon.setImageResource(iconRes)
            binding.downloadItemIcon.background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = tokens.surface,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
            ImageViewCompat.setImageTintList(
                binding.downloadItemIcon,
                ColorStateList.valueOf(tokens.textPrimary),
            )
            ImageViewCompat.setImageTintList(
                binding.downloadBtnMore,
                ColorStateList.valueOf(tokens.textSecondary),
            )

            val (statusRes, statusColor) = when (entity.status) {
                DownloadEntity.STATUS_COMPLETED ->
                    R.string.downloads_status_completed to ContextCompat.getColor(ctx, R.color.chrome_security_secure)
                DownloadEntity.STATUS_RUNNING ->
                    R.string.downloads_status_running to tokens.accent
                DownloadEntity.STATUS_PAUSED ->
                    R.string.downloads_status_paused to tokens.accent
                DownloadEntity.STATUS_PENDING ->
                    R.string.downloads_status_pending to tokens.accent
                DownloadEntity.STATUS_FAILED ->
                    R.string.downloads_status_failed to ContextCompat.getColor(ctx, R.color.chrome_security_insecure)
                else ->
                    R.string.downloads_status_cancelled to tokens.textSecondary
            }
            binding.downloadItemStatus.setText(statusRes)
            binding.downloadItemStatus.setTextColor(statusColor)
            binding.downloadItemStatus.background = CorsacDrawableFactory.surface(
                context = ctx,
                fillColor = tokens.surfaceElevated,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = hairlinePx,
            )

            bindProgressOnly(entity)

            val isRunningOrPending = entity.status == DownloadEntity.STATUS_PENDING ||
                entity.status == DownloadEntity.STATUS_RUNNING
            val isPaused = entity.status == DownloadEntity.STATUS_PAUSED
            val showProgress = isRunningOrPending || isPaused
            val canRetry = (entity.status == DownloadEntity.STATUS_FAILED ||
                entity.status == DownloadEntity.STATUS_CANCELLED) &&
                isRetryableUrl(entity.url)

            val buttonBg = {
                CorsacDrawableFactory.interactiveSurface(
                    context = ctx,
                    fillColor = tokens.surfaceElevated,
                    strokeColor = tokens.divider,
                    rippleColor = tokens.touchHighlight,
                    shapeStyle = tokens.shapeStyle,
                    slot = ShapeSlot.SMALL,
                    strokeWidthPx = hairlinePx,
                )
            }
            if (showProgress) {
                binding.downloadActiveControls.visibility = View.VISIBLE
                binding.downloadBtnRetry.visibility = View.GONE
                binding.downloadBtnRetry.setOnClickListener(null)
                binding.downloadBtnCancel.visibility = View.VISIBLE
                val canPauseResume = entity.systemDownloadId <= 0L
                if (canPauseResume) {
                    binding.downloadBtnPauseResume.visibility = View.VISIBLE
                    binding.downloadBtnControlsSpacer.visibility = View.VISIBLE
                    binding.downloadBtnPauseResume.background = buttonBg()
                    binding.downloadBtnPauseResume.setTextColor(tokens.textPrimary)
                    if (isPaused) {
                        binding.downloadBtnPauseResume.setText(R.string.downloads_action_resume)
                        binding.downloadBtnPauseResume.setOnClickListener { onResumeClick?.invoke(entity) }
                    } else {
                        binding.downloadBtnPauseResume.setText(R.string.downloads_action_pause)
                        binding.downloadBtnPauseResume.setOnClickListener { onPauseClick?.invoke(entity) }
                    }
                } else {
                    binding.downloadBtnPauseResume.visibility = View.GONE
                    binding.downloadBtnControlsSpacer.visibility = View.GONE
                    binding.downloadBtnPauseResume.setOnClickListener(null)
                }
                binding.downloadBtnCancel.background = buttonBg()
                binding.downloadBtnCancel.setTextColor(tokens.textPrimary)
                binding.downloadBtnCancel.setOnClickListener { onCancelClick?.invoke(entity) }
            } else if (canRetry) {
                binding.downloadActiveControls.visibility = View.VISIBLE
                binding.downloadBtnPauseResume.visibility = View.GONE
                binding.downloadBtnPauseResume.setOnClickListener(null)
                binding.downloadBtnControlsSpacer.visibility = View.GONE
                binding.downloadBtnCancel.visibility = View.GONE
                binding.downloadBtnCancel.setOnClickListener(null)
                binding.downloadBtnRetry.visibility = View.VISIBLE
                binding.downloadBtnRetry.background = buttonBg()
                binding.downloadBtnRetry.setTextColor(tokens.accent)
                binding.downloadBtnRetry.setOnClickListener { onRetryClick?.invoke(entity) }
            } else {
                binding.downloadActiveControls.visibility = View.GONE
                binding.downloadBtnPauseResume.setOnClickListener(null)
                binding.downloadBtnCancel.setOnClickListener(null)
                binding.downloadBtnRetry.setOnClickListener(null)
            }

            binding.root.setOnClickListener { onItemClick(entity) }
            binding.root.setOnLongClickListener {
                onItemOptionsClick(entity)
                true
            }
            binding.downloadBtnMore.setOnClickListener { onItemOptionsClick(entity) }
        }
    }

    private fun resolveMimeIcon(mimeType: String?, filename: String): Int {
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            mime.startsWith("image/") || ext in IMAGE_EXTS -> R.drawable.ic_file_image
            mime.startsWith("video/") || mime.startsWith("audio/") || ext in MEDIA_EXTS ->
                R.drawable.ic_file_media
            mime in ARCHIVE_MIMES || ext in ARCHIVE_EXTS -> R.drawable.ic_file_archive
            else -> R.drawable.ic_file_generic
        }
    }

    private fun formatMetadata(context: Context, entity: DownloadEntity): String {
        val isActive = entity.status == DownloadEntity.STATUS_PENDING ||
            entity.status == DownloadEntity.STATUS_RUNNING
        val isPaused = entity.status == DownloadEntity.STATUS_PAUSED
        val sizeText = when {
            (isActive || isPaused) && entity.downloadedBytes > 0L && entity.totalBytes > 0L -> {
                val dl = Formatter.formatShortFileSize(context, entity.downloadedBytes)
                val total = Formatter.formatShortFileSize(context, entity.totalBytes)
                val pct = ((entity.downloadedBytes * 100L) / entity.totalBytes).toInt().coerceIn(0, 100)
                "$pct% · $dl / $total"
            }
            entity.totalBytes > 0L -> Formatter.formatShortFileSize(context, entity.totalBytes)
            entity.downloadedBytes > 0L -> Formatter.formatShortFileSize(context, entity.downloadedBytes)
            else -> ""
        }
        val speedBps = if (isActive) speedProvider(entity.id) else 0L
        val speedText = if (speedBps > 0L) {
            context.getString(
                R.string.download_notification_speed,
                Formatter.formatShortFileSize(context, speedBps),
            )
        } else {
            null
        }
        val host = runCatching { Uri.parse(entity.url).host }.getOrNull()?.takeIf { it.isNotBlank() }
        return listOfNotNull(
            sizeText.takeIf { it.isNotEmpty() },
            speedText,
            host,
        ).joinToString(" · ").ifEmpty { entity.url }
    }

    private object DiffCallback : DiffUtil.ItemCallback<DownloadEntity>() {
        override fun areItemsTheSame(oldItem: DownloadEntity, newItem: DownloadEntity): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DownloadEntity, newItem: DownloadEntity): Boolean =
            oldItem == newItem

        override fun getChangePayload(oldItem: DownloadEntity, newItem: DownloadEntity): Any? =
            if (oldItem.status == newItem.status &&
                oldItem.filename == newItem.filename &&
                oldItem.mimeType == newItem.mimeType &&
                oldItem.url == newItem.url &&
                oldItem.systemDownloadId == newItem.systemDownloadId &&
                oldItem.contentUri == newItem.contentUri &&
                (oldItem.downloadedBytes != newItem.downloadedBytes ||
                    oldItem.totalBytes != newItem.totalBytes)
            ) {
                PAYLOAD_PROGRESS
            } else {
                null
            }
    }

    companion object {
        internal const val PAYLOAD_PROGRESS = "payload_progress"

        internal fun diffChangePayloadForTesting(
            oldItem: DownloadEntity,
            newItem: DownloadEntity,
        ): Any? = DiffCallback.getChangePayload(oldItem, newItem)

        internal fun isRetryableUrl(url: String): Boolean {
            val lower = url.trim().lowercase(Locale.ROOT)
            return lower.startsWith("http://") || lower.startsWith("https://")
        }

        private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico", "avif")
        private val MEDIA_EXTS = setOf("mp4", "webm", "mkv", "mov", "avi", "mp3", "ogg", "opus", "flac", "wav", "m4a")
        private val ARCHIVE_EXTS = setOf("zip", "tar", "gz", "bz2", "xz", "7z", "rar", "zst")
        private val ARCHIVE_MIMES = setOf(
            "application/zip",
            "application/x-tar",
            "application/gzip",
            "application/x-bzip2",
            "application/x-xz",
            "application/x-7z-compressed",
            "application/vnd.rar",
            "application/x-rar-compressed",
        )
    }
}
