package com.suci.vocab

import android.app.Application
import com.suci.vocab.audio.WordTtsManager
import com.suci.vocab.data.db.SuCiDatabase
import com.suci.vocab.data.db.WordbookSeeder
import com.suci.vocab.data.prefs.UserPreferences
import com.suci.vocab.data.repository.VocabRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SuCiApplication : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: SuCiDatabase
        private set
    lateinit var userPreferences: UserPreferences
        private set
    lateinit var repository: VocabRepository
        private set
    lateinit var ttsManager: WordTtsManager
        private set

    private val _isSeeded = MutableStateFlow(false)
    val isSeeded: StateFlow<Boolean> = _isSeeded.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = SuCiDatabase.getInstance(this)
        userPreferences = UserPreferences(this)
        repository = VocabRepository(this, database, userPreferences)
        ttsManager = WordTtsManager(this)

        applicationScope.launch {
            runCatching {
                WordbookSeeder(this@SuCiApplication, database).seedIfNeeded()
            }
            _isSeeded.value = true
        }

        applicationScope.launch {
            userPreferences.settingsFlow.collect { settings ->
                ttsManager.setAccent(settings.ttsAccent)
                ttsManager.setPreferOnlineAudio(settings.preferOnlineAudio)
            }
        }
    }

    override fun onTerminate() {
        ttsManager.shutdown()
        super.onTerminate()
    }
}
