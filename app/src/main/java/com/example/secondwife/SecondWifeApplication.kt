package com.example.secondwife

import android.app.Application
import com.example.secondwife.di.ServiceLocator

class SecondWifeApplication : Application() {
    
    override fun onCreate() {
        super.onCreate()
        
        // Set application context in ServiceLocator
        ServiceLocator.applicationContext = this
    }
}