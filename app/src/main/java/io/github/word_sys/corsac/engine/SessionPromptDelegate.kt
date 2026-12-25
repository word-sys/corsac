// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogPromptAuthBinding
import java.io.File
import java.io.IOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ColorPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptInstanceDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt
import io.github.word_sys.corsac.ui.settings.ThemeController

class SessionPromptDelegate(
    private val activityProvider: () -> Activity?,
) : GeckoSession.PromptDelegate {

    var filePickerLauncher: ((Intent, (Int, Intent?) -> Unit) -> Boolean)? = null

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: AlertPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title)
            .setMessage(prompt.message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeIfPending(prompt, result) { prompt.dismiss() }
            }
            .create()
        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    override fun onButtonPrompt(
        session: GeckoSession,
        prompt: ButtonPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title)
            .setMessage(prompt.message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeIfPending(prompt, result) {
                    prompt.confirm(ButtonPrompt.Type.POSITIVE)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeIfPending(prompt, result) {
                    prompt.confirm(ButtonPrompt.Type.NEGATIVE)
                }
            }
            .create()
        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    override fun onTextPrompt(
        session: GeckoSession,
        prompt: TextPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val density = activity.resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (8 * density).toInt()
        val editText = EditText(activity).apply {
            setText(prompt.defaultValue.orEmpty())
            setSelection(text.length)
            background = ContextCompat.getDrawable(activity, R.drawable.bg_url_box_selector)
            setTextColor(ThemeController.resolveThemeColor(activity, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary))
            setHintTextColor(ThemeController.resolveThemeColor(activity, R.attr.corsacChromeTextSecondary, R.color.chrome_text_secondary))
            setPadding(padH, padV, padH, padV)
        }
        val horizontalPadding = (24 * density).toInt()
        val verticalPadding = (8 * density).toInt()
        val container = FrameLayout(activity).apply {
            setPadding(horizontalPadding, verticalPadding, horizontalPadding, 0)
            addView(
                editText,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title)
            .setMessage(prompt.message)
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeIfPending(prompt, result) {
                    prompt.confirm(editText.text.toString())
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeIfPending(prompt, result) { prompt.dismiss() }
            }
            .create()
        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: AuthPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val authBinding = DialogPromptAuthBinding.inflate(LayoutInflater.from(activity))
        val onlyPassword =
            (prompt.authOptions.flags and AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0

        if (!prompt.message.isNullOrBlank()) {
            authBinding.authMessage.text = prompt.message
            authBinding.authMessage.visibility = View.VISIBLE
        }
        if (onlyPassword) {
            authBinding.authUsername.visibility = View.GONE
        } else {
            authBinding.authUsername.setText(prompt.authOptions.username.orEmpty())
        }
        authBinding.authPassword.setText(prompt.authOptions.password.orEmpty())

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() } ?: activity.getString(R.string.prompt_auth_title))
            .setView(authBinding.root)
            .setPositiveButton(R.string.prompt_auth_sign_in) { _, _ ->
                completeIfPending(prompt, result) {
                    val password = authBinding.authPassword.text.toString()
                    if (onlyPassword) {
                        prompt.confirm(password)
                    } else {
                        prompt.confirm(authBinding.authUsername.text.toString(), password)
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeIfPending(prompt, result) { prompt.dismiss() }
            }
            .create()
        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    override fun onChoicePrompt(
        session: GeckoSession,
        prompt: ChoicePrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val rows = mutableListOf<ChoiceRow>()
        flattenChoices(prompt.choices, rows, indented = false)

        val isMultiple = prompt.type == ChoicePrompt.Type.MULTIPLE
        val isSingle = prompt.type == ChoicePrompt.Type.SINGLE
        val selectedIds = mutableSetOf<String>()
        rows.forEach { row ->
            if (!row.isGroupHeader && !row.choice.separator && row.choice.selected) {
                selectedIds.add(row.choice.id)
            }
        }

        val itemLayout = when {
            isMultiple -> android.R.layout.simple_list_item_multiple_choice
            isSingle -> android.R.layout.simple_list_item_single_choice
            else -> android.R.layout.simple_list_item_1
        }
        val indentPx = (24 * activity.resources.displayMetrics.density).toInt()
        val adapter = object : ArrayAdapter<ChoiceRow>(activity, itemLayout, rows) {
            override fun areAllItemsEnabled(): Boolean = false

            override fun isEnabled(position: Int): Boolean {
                val row = rows[position]
                return !row.isGroupHeader && !row.choice.separator && !row.choice.disabled
            }

            override fun getViewTypeCount(): Int = 2

            override fun getItemViewType(position: Int): Int =
                if (rows[position].isGroupHeader || rows[position].choice.separator) 0 else 1

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = rows[position]
                val isHeaderOrSeparator = row.isGroupHeader || row.choice.separator
                val layoutRes = if (isHeaderOrSeparator) {
                    android.R.layout.simple_list_item_1
                } else {
                    itemLayout
                }
                val view = convertView
                    ?: LayoutInflater.from(activity).inflate(layoutRes, parent, false)
                val textView = view.findViewById<TextView>(android.R.id.text1)
                textView.text = if (row.choice.separator) "" else row.choice.label
                textView.isEnabled = isEnabled(position)
                textView.setTypeface(
                    null,
                    if (row.isGroupHeader) Typeface.BOLD else Typeface.NORMAL,
                )
                val baseStart = if (row.isIndented) indentPx else textView.paddingEnd
                textView.setPaddingRelative(
                    baseStart,
                    textView.paddingTop,
                    textView.paddingEnd,
                    textView.paddingBottom,
                )
                if (view is CheckedTextView && !isHeaderOrSeparator) {
                    view.isChecked = row.choice.id in selectedIds
                }
                return view
            }
        }

        val listView = ListView(activity).apply {
            this.adapter = adapter
            choiceMode = when {
                isMultiple -> ListView.CHOICE_MODE_MULTIPLE
                isSingle -> ListView.CHOICE_MODE_SINGLE
                else -> ListView.CHOICE_MODE_NONE
            }
            if (isSingle || isMultiple) {
                rows.forEachIndexed { index, row ->
                    if (!row.isGroupHeader && !row.choice.separator && row.choice.id in selectedIds) {
                        setItemChecked(index, true)
                    }
                }
            }
        }

        val builder = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title ?: prompt.message)
            .setView(listView)
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeIfPending(prompt, result) { prompt.dismiss() }
            }

        if (isMultiple) {
            builder.setPositiveButton(android.R.string.ok) { _, _ ->
                completeIfPending(prompt, result) {
                    prompt.confirm(selectedIds.toTypedArray())
                }
            }
        }

        val dialog = builder.create()
        listView.setOnItemClickListener { _, _, position, _ ->
            val row = rows[position]
            if (!adapter.isEnabled(position)) return@setOnItemClickListener
            if (isMultiple) {
                if (row.choice.id in selectedIds) {
                    selectedIds.remove(row.choice.id)
                    listView.setItemChecked(position, false)
                } else {
                    selectedIds.add(row.choice.id)
                    listView.setItemChecked(position, true)
                }
                adapter.notifyDataSetChanged()
            } else {
                completeIfPending(prompt, result) { prompt.confirm(row.choice) }
                dialog.dismiss()
            }
        }

        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: BeforeUnloadPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity()
            ?: return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.DENY))
        val result = GeckoResult<PromptResponse>()
        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(R.string.prompt_before_unload_title)
            .setMessage(R.string.prompt_before_unload_message)
            .setPositiveButton(R.string.prompt_before_unload_leave) { _, _ ->
                completeIfPending(prompt, result) { prompt.confirm(AllowOrDeny.ALLOW) }
            }
            .setNegativeButton(R.string.prompt_before_unload_stay) { _, _ ->
                completeIfPending(prompt, result) { prompt.confirm(AllowOrDeny.DENY) }
            }
            .create()
        bindDialog(prompt, dialog, result) { prompt.confirm(AllowOrDeny.DENY) }
        dialog.show()
        return result
    }

    override fun onFilePrompt(
        session: GeckoSession,
        prompt: FilePrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val launcher = filePickerLauncher ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val normalizedMimes = normalizeMimeTypes(prompt.mimeTypes)

        val baseIntent = if (prompt.type == FilePrompt.Type.FOLDER) {
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        } else {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                when {
                    normalizedMimes.isEmpty() -> type = "*/*"
                    normalizedMimes.size == 1 -> type = normalizedMimes[0]
                    else -> {
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, normalizedMimes.toTypedArray())
                    }
                }
                if (prompt.type == FilePrompt.Type.MULTIPLE) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
        }

        var captureFile: File? = null
        var captureUri: Uri? = null
        val cameraIntent = if (
            prompt.type != FilePrompt.Type.FOLDER &&
            allowsImages(normalizedMimes) &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            createImageCaptureIntent(activity)?.let { (file, uri, intent) ->
                captureFile = file
                captureUri = uri
                intent
            }
        } else {
            null
        }

        val launchIntent = when {
            cameraIntent != null && prompt.capture != FilePrompt.Capture.NONE -> cameraIntent
            cameraIntent != null -> Intent.createChooser(
                baseIntent,
                prompt.title?.takeIf { it.isNotBlank() }
                    ?: activity.getString(R.string.prompt_file_chooser_title),
            ).apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))
            }
            else -> baseIntent
        }

        val launched = launcher(launchIntent) { resultCode, data ->
            val uris = if (resultCode == Activity.RESULT_OK) {
                extractSelectedUris(data, captureFile, captureUri)
            } else {
                emptyList()
            }
            if (uris.isEmpty() || uris.firstOrNull() != captureUri) {
                captureFile?.delete()
            }
            if (uris.isEmpty()) {
                completeIfPending(prompt, result) { prompt.dismiss() }
            } else if (prompt.type == FilePrompt.Type.MULTIPLE) {
                completeIfPending(prompt, result) {
                    prompt.confirm(activity, uris.toTypedArray())
                }
            } else {
                completeIfPending(prompt, result) {
                    prompt.confirm(activity, uris.first())
                }
            }
        }

        if (!launched) {
            captureFile?.delete()
            return GeckoResult.fromValue(prompt.dismiss())
        }
        return result
    }

    override fun onDateTimePrompt(
        session: GeckoSession,
        prompt: DateTimePrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val initial = parseDateTime(prompt.defaultValue, prompt.type) ?: Calendar.getInstance()
        val minMillis = parseDateTime(prompt.minValue, prompt.type)?.timeInMillis
        val maxMillis = parseDateTime(prompt.maxValue, prompt.type)?.timeInMillis

        when (prompt.type) {
            DateTimePrompt.Type.TIME -> {
                showTimePicker(activity, prompt, result, initial) { hour, minute ->
                    String.format(Locale.ROOT, "%02d:%02d", hour, minute)
                }
            }
            DateTimePrompt.Type.DATETIME_LOCAL -> {
                var transitioning = false
                val dateDialog = DatePickerDialog(
                    activity,
                    R.style.ThemeOverlay_Corsac_SharpDialog,
                    { _, year, month, day ->
                        transitioning = true
                        showTimePicker(activity, prompt, result, initial) { hour, minute ->
                            String.format(
                                Locale.ROOT,
                                "%04d-%02d-%02dT%02d:%02d",
                                year,
                                month + 1,
                                day,
                                hour,
                                minute,
                            )
                        }
                    },
                    initial.get(Calendar.YEAR),
                    initial.get(Calendar.MONTH),
                    initial.get(Calendar.DAY_OF_MONTH),
                )
                applyDateBounds(dateDialog, minMillis, maxMillis)
                prompt.setDelegate(
                    object : PromptInstanceDelegate {
                        override fun onPromptDismiss(prompt: BasePrompt) {
                            if (dateDialog.isShowing) dateDialog.dismiss()
                        }
                    },
                )
                dateDialog.setOnDismissListener {
                    if (!transitioning && !prompt.isComplete) {
                        result.complete(prompt.dismiss())
                    }
                }
                dateDialog.show()
            }
            else -> {
                val dateDialog = DatePickerDialog(
                    activity,
                    R.style.ThemeOverlay_Corsac_SharpDialog,
                    { _, year, month, day ->
                        val formatted = when (prompt.type) {
                            DateTimePrompt.Type.MONTH -> String.format(
                                Locale.ROOT,
                                "%04d-%02d",
                                year,
                                month + 1,
                            )
                            DateTimePrompt.Type.WEEK -> formatIsoWeek(year, month, day)
                            else -> String.format(
                                Locale.ROOT,
                                "%04d-%02d-%02d",
                                year,
                                month + 1,
                                day,
                            )
                        }
                        completeIfPending(prompt, result) { prompt.confirm(formatted) }
                    },
                    initial.get(Calendar.YEAR),
                    initial.get(Calendar.MONTH),
                    initial.get(Calendar.DAY_OF_MONTH),
                )
                applyDateBounds(dateDialog, minMillis, maxMillis)
                bindDialog(prompt, dateDialog, result)
                dateDialog.show()
            }
        }
        return result
    }

    override fun onColorPrompt(
        session: GeckoSession,
        prompt: ColorPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val density = activity.resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val hairlinePx = activity.resources.getDimensionPixelSize(R.dimen.chrome_hairline)
        val dividerColor = ThemeController.resolveThemeColor(activity, R.attr.corsacChromeDivider, R.color.chrome_divider)
        val accentFallback = ThemeController.resolveThemeColor(activity, R.attr.corsacChromeAccent, R.color.chrome_accent)
        var currentColor = parseColorOrDefault(prompt.defaultValue, accentFallback)

        fun sharpSwatchBackground(fillColor: Int): GradientDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            setStroke(hairlinePx, dividerColor)
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
        }

        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val preview = View(activity).apply {
            background = sharpSwatchBackground(currentColor)
            layoutParams = LinearLayout.LayoutParams((48 * density).toInt(), (36 * density).toInt())
        }
        val hexLabel = TextView(activity).apply {
            text = formatHexColor(currentColor)
            setTextColor(ThemeController.resolveThemeColor(activity, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary))
            textSize = 16f
            setPadding((12 * density).toInt(), 0, 0, 0)
        }
        headerRow.addView(preview)
        headerRow.addView(hexLabel)
        root.addView(headerRow)

        val redBar = SeekBar(activity).apply { max = 255 }
        val greenBar = SeekBar(activity).apply { max = 255 }
        val blueBar = SeekBar(activity).apply { max = 255 }

        var updatingFromPreset = false
        fun syncUi(color: Int) {
            currentColor = color or (0xFF shl 24)
            preview.background = sharpSwatchBackground(currentColor)
            hexLabel.text = formatHexColor(currentColor)
            updatingFromPreset = true
            redBar.progress = Color.red(currentColor)
            greenBar.progress = Color.green(currentColor)
            blueBar.progress = Color.blue(currentColor)
            updatingFromPreset = false
        }

        val presetColors = prompt.predefinedValues
            ?.mapNotNull { parseColorOrNull(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_COLOR_SWATCHES
        val swatchSize = (28 * density).toInt()
        val swatchMargin = (4 * density).toInt()
        val perRow = 6
        presetColors.chunked(perRow).forEach { rowColors ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (8 * density).toInt(), 0, 0)
            }
            rowColors.forEach { swatchColor ->
                val swatch = View(activity).apply {
                    background = sharpSwatchBackground(swatchColor)
                    layoutParams = LinearLayout.LayoutParams(swatchSize, swatchSize).apply {
                        marginEnd = swatchMargin
                    }
                    setOnClickListener { syncUi(swatchColor) }
                }
                row.addView(swatch)
            }
            root.addView(row)
        }

        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (updatingFromPreset) return
                currentColor = Color.rgb(redBar.progress, greenBar.progress, blueBar.progress)
                preview.background = sharpSwatchBackground(currentColor)
                hexLabel.text = formatHexColor(currentColor)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }

        listOf("R" to redBar, "G" to greenBar, "B" to blueBar).forEach { (label, bar) ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (8 * density).toInt(), 0, 0)
            }
            val channelText = TextView(activity).apply {
                text = label
                setTextColor(ThemeController.resolveThemeColor(activity, R.attr.corsacChromeTextPrimary, R.color.chrome_text_primary))
                layoutParams = LinearLayout.LayoutParams((24 * density).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            bar.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            bar.setOnSeekBarChangeListener(seekListener)
            row.addView(channelText)
            row.addView(bar)
            root.addView(row)
        }
        syncUi(currentColor)

        val dialog = AlertDialog.Builder(activity, R.style.ThemeOverlay_Corsac_SharpDialog)
            .setTitle(prompt.title?.takeIf { it.isNotBlank() } ?: activity.getString(R.string.prompt_color_title))
            .setView(root)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                completeIfPending(prompt, result) {
                    prompt.confirm(formatHexColor(currentColor).lowercase(Locale.ROOT))
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                completeIfPending(prompt, result) { prompt.dismiss() }
            }
            .create()
        bindDialog(prompt, dialog, result)
        dialog.show()
        return result
    }

    private fun showTimePicker(
        activity: Activity,
        prompt: DateTimePrompt,
        result: GeckoResult<PromptResponse>,
        initial: Calendar,
        formatValue: (Int, Int) -> String,
    ) {
        val timeDialog = TimePickerDialog(
            activity,
            R.style.ThemeOverlay_Corsac_SharpDialog,
            { _, hourOfDay, minute ->
                completeIfPending(prompt, result) {
                    prompt.confirm(formatValue(hourOfDay, minute))
                }
            },
            initial.get(Calendar.HOUR_OF_DAY),
            initial.get(Calendar.MINUTE),
            DateFormat.is24HourFormat(activity),
        )
        bindDialog(prompt, timeDialog, result)
        timeDialog.show()
    }

    private fun applyDateBounds(dialog: DatePickerDialog, minMillis: Long?, maxMillis: Long?) {
        if (minMillis != null) dialog.datePicker.minDate = minMillis
        if (maxMillis != null) dialog.datePicker.maxDate = maxMillis
    }

    private fun parseDateTime(raw: String?, type: Int): Calendar? {
        if (raw.isNullOrBlank()) return null
        val patterns = when (type) {
            DateTimePrompt.Type.TIME -> listOf("HH:mm", "HH:mm:ss")
            DateTimePrompt.Type.MONTH -> listOf("yyyy-MM")
            DateTimePrompt.Type.DATETIME_LOCAL -> listOf("yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd'T'HH:mm:ss")
            DateTimePrompt.Type.WEEK -> listOf("yyyy-'W'ww")
            else -> listOf("yyyy-MM-dd")
        }
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }
                val date = format.parse(raw) ?: continue
                return Calendar.getInstance().apply { time = date }
            } catch (_: ParseException) {
            }
        }
        return null
    }

    // Calendar.getWeekYear() requires API 24+; shift to Thursday to compute ISO week-year on API 23.
    private fun formatIsoWeek(year: Int, month: Int, day: Int): String {
        val cal = Calendar.getInstance(Locale.ROOT).apply {
            clear()
            firstDayOfWeek = Calendar.MONDAY
            minimalDaysInFirstWeek = 4
            set(year, month, day)
        }
        val isoWeek = cal.get(Calendar.WEEK_OF_YEAR)
        val dayOfWeekIso = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1
        cal.add(Calendar.DAY_OF_MONTH, 4 - dayOfWeekIso)
        val isoYear = cal.get(Calendar.YEAR)
        return String.format(Locale.ROOT, "%04d-W%02d", isoYear, isoWeek)
    }

    private fun normalizeMimeTypes(rawTypes: Array<out String>?): List<String> {
        if (rawTypes.isNullOrEmpty()) return emptyList()
        val mimeMap = MimeTypeMap.getSingleton()
        val out = LinkedHashSet<String>()
        rawTypes.forEach { entry ->
            val trimmed = entry.trim().lowercase(Locale.ROOT)
            when {
                trimmed.isEmpty() -> Unit
                trimmed.startsWith(".") -> {
                    mimeMap.getMimeTypeFromExtension(trimmed.removePrefix("."))?.let(out::add)
                }
                trimmed.contains("/") -> out.add(trimmed)
            }
        }
        return out.toList()
    }

    private fun allowsImages(mimeTypes: List<String>): Boolean =
        mimeTypes.isEmpty() || mimeTypes.any { it == "*/*" || it.startsWith("image/") }

    private fun createImageCaptureIntent(activity: Activity): Triple<File, Uri, Intent>? {
        val captureDir = File(activity.cacheDir, "captures").apply { mkdirs() }
        val file = try {
            File.createTempFile("capture_", ".jpg", captureDir)
        } catch (_: IOException) {
            return null
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        if (intent.resolveActivity(activity.packageManager) == null) {
            file.delete()
            return null
        }
        return Triple(file, uri, intent)
    }

    private fun extractSelectedUris(data: Intent?, captureFile: File?, captureUri: Uri?): List<Uri> {
        val clipData = data?.clipData
        if (clipData != null && clipData.itemCount > 0) {
            val uris = mutableListOf<Uri>()
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i).uri?.let(uris::add)
            }
            if (uris.isNotEmpty()) return uris
        }
        data?.data?.let { return listOf(it) }
        if (captureUri != null && captureFile != null && captureFile.length() > 0L) {
            return listOf(captureUri)
        }
        return emptyList()
    }

    private fun parseColorOrDefault(raw: String?, fallback: Int): Int =
        parseColorOrNull(raw) ?: fallback

    private fun parseColorOrNull(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return try {
            Color.parseColor(raw.trim())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun formatHexColor(color: Int): String =
        String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)

    private fun flattenChoices(
        choices: Array<out ChoicePrompt.Choice>,
        out: MutableList<ChoiceRow>,
        indented: Boolean,
    ) {
        for (choice in choices) {
            val children = choice.items
            if (children != null) {
                out.add(ChoiceRow(choice = choice, isGroupHeader = true, isIndented = false))
                flattenChoices(children, out, indented = true)
            } else {
                out.add(ChoiceRow(choice = choice, isGroupHeader = false, isIndented = indented))
            }
        }
    }

    private fun bindDialog(
        prompt: BasePrompt,
        dialog: Dialog,
        result: GeckoResult<PromptResponse>,
        onDismissFallback: () -> PromptResponse = { prompt.dismiss() },
    ) {
        prompt.setDelegate(
            object : PromptInstanceDelegate {
                override fun onPromptDismiss(prompt: BasePrompt) {
                    if (dialog.isShowing) {
                        dialog.dismiss()
                    }
                }
            },
        )
        dialog.setOnDismissListener {
            if (!prompt.isComplete) {
                result.complete(onDismissFallback())
            }
        }
    }

    private fun completeIfPending(
        prompt: BasePrompt,
        result: GeckoResult<PromptResponse>,
        response: () -> PromptResponse,
    ) {
        if (!prompt.isComplete) {
            result.complete(response())
        }
    }

    private fun activeActivity(): Activity? {
        val activity = activityProvider() ?: return null
        return if (activity.isFinishing || activity.isDestroyed) null else activity
    }

    private data class ChoiceRow(
        val choice: ChoicePrompt.Choice,
        val isGroupHeader: Boolean,
        val isIndented: Boolean,
    )

    companion object {
        private val DEFAULT_COLOR_SWATCHES = listOf(
            Color.rgb(0x00, 0x00, 0x00),
            Color.rgb(0x5F, 0x5A, 0x54),
            Color.rgb(0xFF, 0xFF, 0xFF),
            Color.rgb(0xC6, 0x28, 0x28),
            Color.rgb(0xD9, 0x77, 0x24),
            Color.rgb(0xF9, 0xA8, 0x25),
            Color.rgb(0x2E, 0x7D, 0x32),
            Color.rgb(0x00, 0x83, 0x8F),
            Color.rgb(0x15, 0x65, 0xC0),
            Color.rgb(0x6A, 0x1B, 0x9A),
            Color.rgb(0xAD, 0x14, 0x57),
            Color.rgb(0x5D, 0x40, 0x37),
        )
    }
}
