package com.aiappbuilder.mobile

import android.app.Application
import com.aiappbuilder.mobile.di.AppContainer

/** Application class: prepares the dependency container and starts loading imported projects early. */
class AiAppBuilderApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
        // Touching the repository starts loading (and cleaning leftovers of interrupted imports) in the background.
        AppContainer.projectRepository
    }
}
