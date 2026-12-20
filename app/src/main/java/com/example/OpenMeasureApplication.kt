package com.example

import android.app.Application
import android.util.Log
import org.opencv.android.OpenCVLoader

class OpenMeasureApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        isOpenCvReady = try {
            OpenCVLoader.initLocal()
        } catch (t: Throwable) {
            Log.e(TAG, "Exception while initializing OpenCV", t)
            false
        }
        if (!isOpenCvReady) {
            Log.e(TAG, "Failed to initialize native OpenCV library")
        }
    }

    companion object {
        private const val TAG = "OpenMeasureAI"

        @Volatile
        var isOpenCvReady: Boolean = false
            private set
    }
}
