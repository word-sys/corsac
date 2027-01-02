// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.ui

import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import io.github.word_sys.corsac.CorsacApplication
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogReaderTtsBinding
import io.github.word_sys.corsac.engine.CorsacSession
import io.github.word_sys.corsac.extensions.ReaderTtsController
import io.github.word_sys.corsac.storage.ReaderAppearance
import io.github.word_sys.corsac.ui.reader.ReaderAppearanceDialog
import io.github.word_sys.corsac.ui.settings.CorsacDrawableFactory
import io.github.word_sys.corsac.ui.settings.ShapeSlot
import io.github.word_sys.corsac.ui.settings.ThemeApplier
import io.github.word_sys.corsac.ui.settings.ThemeController

internal class BrowserReaderCoordinator(
    private val activity: AppCompatActivity,
    private val activeSessionProvider: () -> CorsacSession?,
    private val onShowSnackbar: (String) -> Unit,
) {
    fun toggleReaderMode() {
        val session = activeSessionProvider() ?: return
        CorsacApplication.from(activity).readerModeController.toggleReaderMode(session) {
            if (!activity.isDestroyed) {
                onShowSnackbar(activity.getString(R.string.reader_mode_unavailable))
            }
        }
    }

    fun reloadOrExitReader(session: CorsacSession) {
        val reader = CorsacApplication.from(activity).readerModeController
        if (!reader.exitReaderMode(session)) {
            session.reload()
        }
    }

    fun exitReaderModeIfActive(session: CorsacSession?): Boolean {
        if (session == null) return false
        return CorsacApplication.from(activity).readerModeController.exitReaderMode(session)
    }

    fun openReaderAppearanceDialog() {
        if (activity.isDestroyed || activity.isFinishing || activity.supportFragmentManager.isStateSaved) return
        if (activity.supportFragmentManager.findFragmentByTag(ReaderAppearanceDialog.TAG) != null) return
        ReaderAppearanceDialog.newInstance()
            .show(activity.supportFragmentManager, ReaderAppearanceDialog.TAG)
    }

    fun openReaderListenDialog() {
        if (activity.isDestroyed || activity.isFinishing) return
        val session = activeSessionProvider() ?: return
        val app = CorsacApplication.from(activity)
        val article = app.readerModeController.activeArticle(session.tabId) ?: run {
            onShowSnackbar(activity.getString(R.string.reader_tts_unavailable))
            return
        }
        val tts = app.readerTtsController
        if (tts.state.tabId != session.tabId || !tts.state.isActive) {
            if (!tts.start(session.tabId, article)) {
                onShowSnackbar(activity.getString(R.string.reader_tts_unavailable))
                return
            }
        }
        val ttsBinding = DialogReaderTtsBinding.inflate(activity.layoutInflater)
        val tokens = ThemeController.activeTokens(activity)
        val density = activity.resources.displayMetrics.density
        val strokePx = tokens.strokeWidthPx(density).coerceAtLeast(1)
        ttsBinding.root.setBackgroundColor(tokens.surfaceElevated)
        ttsBinding.readerTtsArticleTitle.setTextColor(tokens.textPrimary)
        ttsBinding.readerTtsStatus.setTextColor(tokens.textSecondary)
        ttsBinding.readerTtsSpeedLabel.setTextColor(tokens.textPrimary)
        ttsBinding.readerTtsSpeedValue.setTextColor(tokens.textPrimary)
        listOf(ttsBinding.readerTtsSpeedSlower, ttsBinding.readerTtsSpeedFaster).forEach { btn ->
            btn.setTextColor(tokens.textPrimary)
            btn.background = CorsacDrawableFactory.surface(
                context = activity,
                fillColor = tokens.surface,
                strokeColor = tokens.divider,
                shapeStyle = tokens.shapeStyle,
                slot = ShapeSlot.SMALL,
                strokeWidthPx = strokePx,
            )
        }
        ttsBinding.readerTtsBtnPlayPause.setTextColor(tokens.accent)
        ttsBinding.readerTtsBtnStop.setTextColor(tokens.textPrimary)

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.reader_tts_dialog_title)
            .setView(ttsBinding.root)
            .setPositiveButton(R.string.action_close, null)
            .create()
        ThemeApplier.applyDialogChrome(dialog, activity, tokens)

        fun render(uiState: ReaderTtsController.UiState) {
            ttsBinding.readerTtsArticleTitle.text =
                uiState.articleTitle.ifBlank { article.title.ifBlank { article.originalUrl } }
            ttsBinding.readerTtsSpeedValue.text =
                activity.getString(R.string.reader_tts_speed_value, uiState.speechRate)
            val canSlower = uiState.speechRate > ReaderTtsController.MIN_SPEECH_RATE
            val canFaster = uiState.speechRate < ReaderTtsController.MAX_SPEECH_RATE
            ttsBinding.readerTtsSpeedSlower.isEnabled = canSlower
            ttsBinding.readerTtsSpeedSlower.alpha = if (canSlower) 1f else 0.4f
            ttsBinding.readerTtsSpeedFaster.isEnabled = canFaster
            ttsBinding.readerTtsSpeedFaster.alpha = if (canFaster) 1f else 0.4f

            val chunkNum = (uiState.currentChunkIndex + 1).coerceAtLeast(1)
            val chunkTotal = uiState.totalChunks.coerceAtLeast(1)
            when (uiState.playbackState) {
                ReaderTtsController.PlaybackState.INITIALIZING -> {
                    ttsBinding.readerTtsStatus.setText(R.string.reader_tts_status_loading)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_pause)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.PLAYING -> {
                    ttsBinding.readerTtsStatus.text =
                        activity.getString(R.string.reader_tts_status_playing, chunkNum, chunkTotal)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_pause)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.PAUSED -> {
                    ttsBinding.readerTtsStatus.text =
                        activity.getString(R.string.reader_tts_status_paused, chunkNum, chunkTotal)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_play)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = true
                }
                ReaderTtsController.PlaybackState.ERROR -> {
                    ttsBinding.readerTtsStatus.setText(R.string.reader_tts_status_error)
                    ttsBinding.readerTtsBtnPlayPause.setText(R.string.reader_tts_action_play)
                    ttsBinding.readerTtsBtnPlayPause.isEnabled = false
                }
                ReaderTtsController.PlaybackState.IDLE -> {
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                }
            }
        }

        ttsBinding.readerTtsSpeedSlower.setOnClickListener {
            tts.stepSpeechRate(-ReaderTtsController.SPEECH_RATE_STEP)
        }
        ttsBinding.readerTtsSpeedFaster.setOnClickListener {
            tts.stepSpeechRate(ReaderTtsController.SPEECH_RATE_STEP)
        }
        ttsBinding.readerTtsBtnPlayPause.setOnClickListener {
            tts.togglePlayPause()
        }
        ttsBinding.readerTtsBtnStop.setOnClickListener {
            tts.stop()
            dialog.dismiss()
        }

        val listener: (ReaderTtsController.UiState) -> Unit = { updated ->
            if (!activity.isDestroyed && !activity.isFinishing) {
                render(updated)
            }
        }
        tts.onStateChanged = listener
        dialog.setOnDismissListener {
            if (tts.onStateChanged === listener) {
                tts.onStateChanged = null
            }
        }
        render(tts.state)
        dialog.show()
    }

    fun onReaderAppearanceChanged(appearance: ReaderAppearance) {
        activeSessionProvider()?.let { session ->
            CorsacApplication.from(activity).readerModeController.rerenderActiveReader(session)
        }
    }

    fun onDestroy(isFinishingOrQuitting: Boolean) {
        if (isFinishingOrQuitting) {
            CorsacApplication.from(activity).stopReaderTtsIfInitialized()
        }
    }
}
