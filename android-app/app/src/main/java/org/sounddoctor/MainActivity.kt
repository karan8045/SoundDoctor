package org.sounddoctor

import android.os.Bundle
import androidx.activity.SystemBarStyle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.sounddoctor.ui.SoundDoctor

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<DoctorViewModel>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent { SoundDoctor(viewModel) }
    }
    override fun onPause() {
        viewModel.cancelRecording()
        viewModel.stopPlayback()
        super.onPause()
    }
}
