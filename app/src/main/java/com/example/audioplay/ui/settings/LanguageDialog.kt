package com.example.audioplay.ui.settings

import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.audioplay.R
import com.example.audioplay.ui.common.ChoiceDialog
import java.text.Collator
import java.util.Locale

/**
 * The app's own language, Android 13+'s per-app language: one the app has
 * translations for, or none, to follow the phone's. Android keeps the choice
 * (and shows it in its own App languages settings) and redraws the app in it.
 * Earlier Android versions have no per-app language: the app follows the
 * phone's there.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
object AppLanguage {
    /**
     * The languages the app has, English included: the build lists one per
     * values-xx folder (generateLocaleConfig), so a new translation shows
     * here by itself.
     */
    fun available(context: Context): List<Locale> {
        val list = LocaleConfig(context).supportedLocales ?: return emptyList()
        val collator = Collator.getInstance()
        return List(list.size()) { list[it] }.sortedWith(compareBy(collator) { nativeName(it) })
    }

    /** The chosen language, or null when the app follows the phone's. */
    fun get(context: Context): Locale? =
        context.getSystemService(LocaleManager::class.java).applicationLocales.takeUnless { it.isEmpty }?.get(0)

    /** Choose [locale], or null to follow the phone's language again. */
    fun set(context: Context, locale: Locale?) {
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            locale?.let { LocaleList(it) } ?: LocaleList.getEmptyLocaleList()
    }

    /**
     * Which of [available] [chosen] is: the same language and region, else
     * the same language (chosen elsewhere, e.g. "es-MX" in Android's
     * settings, it may be more specific than the app's "es").
     */
    fun match(chosen: Locale?, available: List<Locale>): Locale? = chosen?.let { c ->
        available.firstOrNull { it.toLanguageTag() == c.toLanguageTag() } ?: available.firstOrNull { it.language == c.language }
    }

    /** A language's name in itself ("Español", "हिन्दी"): how people look for theirs. */
    fun nativeName(locale: Locale): String = locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}

/**
 * Picks the app's language: "System default" (the phone's), then each
 * language the app has, by its own name. Choosing applies it at once.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun LanguageDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val languages = remember(context) { AppLanguage.available(context) }
    val chosen = remember(context, languages) { AppLanguage.match(AppLanguage.get(context), languages) }
    ChoiceDialog(
        title = stringResource(R.string.settings_language_title),
        options = listOf<Locale?>(null) + languages,
        selected = chosen,
        label = { it?.let(AppLanguage::nativeName) ?: stringResource(R.string.settings_language_system) },
        onSelect = { AppLanguage.set(context, it) },
        onDismiss = onDismiss,
    )
}
