package com.mysteriouszero.mind.editor.language.runtime

import com.mysteriouszero.mind.editor.language.api.LanguageProvider
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory registry mapping `languageId` values to [LanguageProvider] instances.
 */
class LanguageRegistry(
    initialProviders: Iterable<LanguageProvider> = emptyList(),
) {
    private val providers = ConcurrentHashMap<String, LanguageProvider>()

    init {
        initialProviders.forEach(::register)
    }

    fun register(provider: LanguageProvider) {
        providers[provider.languageId] = provider
    }

    fun unregister(languageId: String): LanguageProvider? = providers.remove(languageId)

    fun resolve(languageId: String?): LanguageProvider? =
        languageId?.let { providers[it] }

    fun registeredLanguageIds(): Set<String> = providers.keys.toSet()
}
