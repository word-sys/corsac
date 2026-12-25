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
import java.util.Locale
import io.github.word_sys.corsac.ui.settings.ThemeController

class DownloadsAdapter(
    private val onItemClick: (DownloadEntity) -> Unit,
    private val onItemOptionsClick: (DownloadEntity) -> Unit,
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

    inner class ViewHolder(
        private val binding: ItemDownloadBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(entity: DownloadEntity) {
            val ctx = binding.root.context
            binding.downloadItemFilename.text = entity.filename

            val iconRes = resolveMimeIcon(entity.mimeType, entity.filename)
            binding.downloadItemIcon.setImageResource(iconRes)
            ImageViewCompat.setImageTintList(
                binding.downloadItemIcon,
                ColorStateList.valueOf(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary)),
            )
            ImageViewCompat.setImageTintList(
                binding.downloadBtnMore,
                ColorStateList.valueOf(ThemeController.resolveThemeColor(ctx, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary)),
            )

            val (statusRes, statusColor) = when (entity.status) {
                DownloadEntity.STATUS_COMPLETED ->
                    R.string.downloads_status_completed to ContextCompat.getColor(ctx, R.color.chrome_security_secure)
                DownloadEntity.STATUS_RUNNING ->
                    R.string.downloads_status_running to ThemeController.resolveThemeColor(
                        ctx,
                        R.attr.corsacChromeAccent,
                        R.color.chrome_accent,
                    )
                DownloadEntity.STATUS_PENDING ->
                    R.string.downloads_status_pending to ThemeController.resolveThemeColor(
                        ctx,
                        R.attr.corsacChromeAccent,
                        R.color.chrome_accent,
                    )
                DownloadEntity.STATUS_FAILED ->
                    R.string.downloads_status_failed to ContextCompat.getColor(ctx, R.color.chrome_security_insecure)
                else ->
                    R.string.downloads_status_cancelled to ThemeController.resolveThemeColor(
                        ctx,
                        R.attr.corsacChromeTextSecondary,
                        R.color.chrome_text_secondary,
                    )
            }
            binding.downloadItemStatus.setText(statusRes)
            binding.downloadItemStatus.setTextColor(statusColor)

            binding.downloadItemMeta.text = formatMetadata(ctx, entity)

            val isActive = entity.status == DownloadEntity.STATUS_PENDING ||
                entity.status == DownloadEntity.STATUS_RUNNING
            if (isActive) {
                binding.downloadItemProgress.visibility = View.VISIBLE
                if (entity.totalBytes > 0L) {
                    binding.downloadItemProgress.isIndeterminate = false
                    val percent = ((entity.downloadedBytes * 100L) / entity.totalBytes)
                        .toInt()
                        .coerceIn(0, 100)
                    binding.downloadItemProgress.progress = percent
                } else {
                    binding.downloadItemProgress.isIndeterminate = true
                }
            } else {
                binding.downloadItemProgress.visibility = View.GONE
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
        val sizeText = when {
            isActive && entity.downloadedBytes > 0L && entity.totalBytes > 0L -> {
                val dl = Formatter.formatShortFileSize(context, entity.downloadedBytes)
                val total = Formatter.formatShortFileSize(context, entity.totalBytes)
                "$dl / $total"
            }
            entity.totalBytes > 0L -> Formatter.formatShortFileSize(context, entity.totalBytes)
            entity.downloadedBytes > 0L -> Formatter.formatShortFileSize(context, entity.downloadedBytes)
            else -> ""
        }
        val host = runCatching { Uri.parse(entity.url).host }.getOrNull()?.takeIf { it.isNotBlank() }
        return when {
            sizeText.isNotEmpty() && host != null -> "$sizeText · $host"
            sizeText.isNotEmpty() -> sizeText
            host != null -> host
            else -> entity.url
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<DownloadEntity>() {
        override fun areItemsTheSame(oldItem: DownloadEntity, newItem: DownloadEntity): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: DownloadEntity, newItem: DownloadEntity): Boolean =
            oldItem == newItem
    }

    companion object {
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
