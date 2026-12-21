package io.github.surang.mentorloop

import android.app.Application
import io.github.surang.mentorloop.app.AppContainer
import io.github.surang.mentorloop.app.DefaultAppContainer

class MentorLoopApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
    }
}
