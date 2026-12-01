package com.vickyplay.app

import android.app.Application
import com.vickyplay.app.data.DjStore
import com.vickyplay.app.data.FavouriteStore
import com.vickyplay.app.data.Prefs
import com.vickyplay.app.extractor.Extractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamExtractor

class VickyPlayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.applyTheme(this)
        FavouriteStore.init(this)
        DjStore.init(this)
        NewPipe.init(Extractor.downloader)
        YoutubeStreamExtractor.setPoTokenProvider(Extractor.poTokenProvider)
    }

    companion object {
        lateinit var instance: VickyPlayApp
            private set
    }
}
