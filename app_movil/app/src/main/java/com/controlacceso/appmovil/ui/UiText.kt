package com.controlacceso.appmovil.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Text the UI shows without hard-coding it (#21). [Resource] points to `strings.xml`, so the app
 * shows English by default and Spanish when the device is in Spanish. [Plain] is only for text
 * that already comes from outside the app (server or Android messages).
 */
sealed interface UiText {
    data class Resource(@StringRes val resId: Int, val args: List<Any> = emptyList()) : UiText
    data class Plain(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Plain -> text
        is Resource -> if (args.isEmpty()) {
            context.getString(resId)
        } else {
            context.getString(resId, *args.toTypedArray())
        }
    }

    companion object {
        fun of(@StringRes resId: Int, vararg args: Any): UiText = Resource(resId, args.toList())
    }
}

/** Resolves the text with the current Compose locale. */
@Composable
fun UiText.asString(): String = resolve(LocalContext.current)
