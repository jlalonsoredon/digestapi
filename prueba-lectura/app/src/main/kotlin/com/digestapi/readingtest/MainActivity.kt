package com.digestapi.readingtest

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.digestapi.readingtest.readers.MlKitReader
import com.digestapi.readingtest.readers.PaddleReader
import com.digestapi.readingtest.readers.TesseractReader
import com.digestapi.readingtest.storage.LabelStore
import com.digestapi.readingtest.ui.AppModel
import com.digestapi.readingtest.ui.ReadingTestApp
import java.io.File

private const val LABEL_COUNT = 20

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> {
        val app = applicationContext
        viewModelFactory {
            initializer {
                AppModel(LabelStore(File(app.filesDir, "prueba-lectura")), LABEL_COUNT) {
                    listOf(PaddleReader(app), TesseractReader(app), MlKitReader())
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ReadingTestApp(model) }
    }
}
