package com.example.afrina

import android.app.Application
import com.afrina.core.runtime.AfrinaCoreRuntime
import com.afrina.core.sdk.AfrinaSdkFactory
import com.example.afrina.core.di.AfrinaContainer

class AfrinaApp : Application() {
    lateinit var container: AfrinaContainer
        private set

    val coreRuntime: AfrinaCoreRuntime
        get() = container.coreRuntime

    val afrinaSdkFactory: AfrinaSdkFactory
        get() = container.afrinaSdkFactory

    override fun onCreate() {
        super.onCreate()
        container = AfrinaContainer(this)
    }
}
