package com.perol.asdpl.pixivez.ui.common.dialog

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.ui.common.dp

open class MaterialDialogs(
    context: Context,
) : MaterialAlertDialogBuilder(context) {
    private val showListeners = mutableListOf<(AlertDialog) -> Unit>()

    fun onShow(func: (AlertDialog) -> Unit) {
        showListeners.add(func)
    }

    override fun show(): AlertDialog {
        val dialog = create()
        dialog.show()
        showListeners.forEach {
            it(dialog)
        }
        return dialog
    }

    inline fun create(block: MaterialDialogs.() -> Unit): AlertDialog {
        block()
        return create()
    }

    inline fun show(block: MaterialDialogs.() -> Unit): AlertDialog {
        block()
        return show()
    }

    fun show(
        owner: LifecycleOwner,
        onDismiss: () -> Unit = {},
        block: MaterialDialogs.() -> Unit,
    ): AlertDialog {
        block()
        lateinit var dialog: AlertDialog
        val observer =
            object : DefaultLifecycleObserver {
                override fun onPause(owner: LifecycleOwner) = dialog.dismiss()

                override fun onDestroy(owner: LifecycleOwner) = dialog.dismiss()
            }
        setOnDismissListener {
            owner.lifecycle.removeObserver(observer)
            onDismiss()
        }
        dialog = show()
        owner.lifecycle.addObserver(observer)
        return dialog
    }

    fun confirmButton(
        textId: Int = android.R.string.ok,
        listener: DialogInterface.OnClickListener? = null,
    ): MaterialAlertDialogBuilder = setPositiveButton(textId, listener)

    fun cancelButton(
        textId: Int = android.R.string.cancel,
        listener: DialogInterface.OnClickListener? = null,
    ): MaterialAlertDialogBuilder = setNegativeButton(textId, listener)
}

fun MaterialDialogs.setInput(
    showIME: Boolean = false,
    config: TextInputLayout.() -> Unit,
) {
    setView(R.layout.dialog_item_edit_text)
    onShow {
        val layout = getInputLayout(it)
        layout.config()
        if (showIME) {
            val edit = layout.editText!!
            edit.requestFocus()
            WindowCompat.getInsetsController(it.window!!, edit).show(WindowInsetsCompat.Type.ime())
        }
    }
}

fun MaterialDialogs.getInputLayout(dialog: DialogInterface): TextInputLayout =
    (dialog as AlertDialog).findViewById(R.id.text_input_layout)!!

fun MaterialDialogs.getInputField(dialog: DialogInterface): TextInputEditText = (dialog as AlertDialog).findViewById(R.id.edit_text)!!

fun MaterialDialogs.setScrollableView(
    content: View,
    horizontalPadding: Boolean = false,
) {
    setView(
        ScrollView(context).apply {
            if (horizontalPadding) setPaddingRelative(24.dp, 0, 24.dp, 0)
            addView(content)
        },
    )
}
