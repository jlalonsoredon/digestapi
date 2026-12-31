package com.digestapi.capture

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.digestapi.capture.ui.CaptureApp
import com.digestapi.capture.ui.CaptureViewModel
import com.digestapi.capture.ui.theme.CaptureTheme

class MainActivity : ComponentActivity() {
    private val services by lazy { (application as CaptureApplication).services }
    private val model: CaptureViewModel by viewModels { viewModelFactory { initializer { CaptureViewModel(services) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CaptureTheme { CaptureApp(model, services) } }
    }
}
