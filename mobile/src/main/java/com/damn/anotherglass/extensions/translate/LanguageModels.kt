package com.damn.anotherglass.extensions.translate

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.damn.anotherglass.logging.ALog
import com.damn.xray.core.Logger
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * The languages that are stored on the phone, about 30 MB each. English is a part of the
 * translator: every translation goes through it. Main thread only.
 */
object LanguageModels {

    private const val TAG = "LanguageModels"
    private val log = ALog(Logger.get(TAG))

    // outlives the screen and the connection, a download takes a while
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager by lazy { RemoteModelManager.getInstance() }

    /** null until it is known */
    private val _downloaded = MutableStateFlow<Set<String>?>(null)
    val downloaded: StateFlow<Set<String>?> = _downloaded

    private val _downloading = MutableStateFlow<Set<String>>(emptySet())
    val downloading: StateFlow<Set<String>> = _downloading

    suspend fun refresh(): Set<String> {
        val languages = manager.getDownloadedModels(TranslateRemoteModel::class.java).await()
            .map { it.language }.toSet() + Languages.ENGLISH
        _downloaded.value = languages
        return languages
    }

    /** Also gets what is needed to read the language. */
    fun download(context: Context, language: String, onFailed: () -> Unit = {}) {
        if (language in _downloading.value) return
        _downloading.update { it + language }
        scope.launch {
            try {
                log.i(TAG, "Downloading $language")
                TextReader.install(context.applicationContext, Languages.script(language))
                if (language != Languages.ENGLISH)
                    manager.download(model(language), DownloadConditions.Builder().build()).await()
                log.i(TAG, "Downloaded $language")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.e(TAG, "Can't download $language", e)
                onFailed()
            } finally {
                _downloading.update { it - language }
            }
            refreshQuietly()
        }
    }

    fun delete(language: String) {
        scope.launch {
            try {
                manager.deleteDownloadedModel(model(language)).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.e(TAG, "Can't delete $language", e)
            }
            refreshQuietly()
        }
    }

    private suspend fun refreshQuietly() {
        try {
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.e(TAG, "Can't list the languages", e)
        }
    }

    private fun model(language: String) = TranslateRemoteModel.Builder(language).build()

    /** Nobody was asked about the size of a download that starts on its own. */
    fun isFreeToDownload(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                // Android holds downloads back in a WiFi without internet
                && network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
