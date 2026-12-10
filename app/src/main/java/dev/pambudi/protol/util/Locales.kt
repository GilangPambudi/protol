package dev.pambudi.protol.util

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

object Locales {
    fun wrap(base: Context, tag: String): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun forNotifications(base: Context, tag: String): Context {
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun apply(context: Context, tag: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val lm = context.getSystemService(LocaleManager::class.java) ?: return false
            val wanted = LocaleList.forLanguageTags(tag)
            if (lm.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
                lm.applicationLocales = wanted
            }
            return false
        }
        return true
    }
}
