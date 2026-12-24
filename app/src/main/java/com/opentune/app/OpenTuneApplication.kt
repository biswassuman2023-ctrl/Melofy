package com.opentune.app

import android.app.Application
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.LibraryRestore
import com.opentune.app.domain.repository.LibrarySync
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class OpenTuneApplication : Application() {

    @Inject
    lateinit var library: LibraryRestore

    @Inject
    lateinit var downloads: DownloadsRepository

    @Inject
    lateinit var sync: LibrarySync

    override fun onCreate() {
        super.onCreate() // Hilt injects here.
        // Brings back a library restored by Android, then keeps its backup file up to date.
        library.start()
        // Goes on with songs that were still to be fetched to keep; usually there are none.
        downloads.start()
        // Keeps the library and the user's account the same; does nothing while nobody is signed in.
        sync.start()
    }
}
