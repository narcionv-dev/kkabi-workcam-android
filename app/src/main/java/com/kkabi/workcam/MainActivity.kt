package com.kkabi.workcam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kkabi.workcam.ui.WorkCamApp
import com.kkabi.workcam.ui.theme.WorkCamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WorkCamTheme {
                WorkCamApp()
            }
        }
    }
}
