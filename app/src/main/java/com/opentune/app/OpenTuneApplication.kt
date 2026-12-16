package com.opentune.app

import android.app.Application
import com.opentune.app.domain.repository.LibraryRestore
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class OpenTuneApplication : Application() {

    @Inject
    lateinit var library: LibraryRestore

    override fun onCreate() {
        super.onCreate() // Hilt injects here.
        // Brings back a library restored by Android, then keeps its backup file up to date.
        library.start()
    }
}
