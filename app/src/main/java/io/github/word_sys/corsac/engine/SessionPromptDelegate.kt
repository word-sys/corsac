// SPDX-License-Identifier: MPL-2.0
package io.github.word_sys.corsac.engine

import android.app.Activity
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import io.github.word_sys.corsac.R
import io.github.word_sys.corsac.databinding.DialogPromptAuthBinding
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AlertPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.AuthPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BasePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.BeforeUnloadPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ButtonPrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.ChoicePrompt
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptInstanceDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse
import org.mozilla.geckoview.GeckoSession.PromptDelegate.TextPrompt

class SessionPromptDelegate(
    private val activityProvider: () -> Activity?,
) : GeckoSession.PromptDelegate {

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: AlertPrompt,
    ): GeckoResult<PromptResponse> {
        val activity = activeActivity() ?: return GeckoResult.fromValue(prompt.dismiss())
        val result = GeckoResult<PromptResponse>()
        val dialog = AlertDialog.Builder(activity)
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
        val dialog = AlertDialog.Builder(activity)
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
        val editText = EditText(activity).apply {
            setText(prompt.defaultValue.orEmpty())
            setSelection(text.length)
        }
        val horizontalPadding = (24 * activity.resources.displayMetrics.density).toInt()
        val verticalPadding = (8 * activity.resources.displayMetrics.density).toInt()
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
        val dialog = AlertDialog.Builder(activity)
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

        val dialog = AlertDialog.Builder(activity)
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

        val builder = AlertDialog.Builder(activity)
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
        val dialog = AlertDialog.Builder(activity)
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
        dialog: AlertDialog,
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
}
