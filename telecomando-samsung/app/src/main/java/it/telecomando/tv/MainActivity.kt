package it.telecomando.tv

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.telecomando.tv.ui.App

class MainActivity : ComponentActivity() {
    private val model: RemoteViewModel by viewModels {
        viewModelFactory { initializer { RemoteViewModel(application) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            App(state, model)
        }
    }

    override fun onStart() {
        super.onStart()
        model.onStart()
    }

    override fun onStop() {
        model.onStop()
        super.onStop()
    }

    /** The phone's volume buttons drive the TV while the remote is connected. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val key = volumeKey(keyCode) ?: return super.onKeyDown(keyCode, event)
        model.key(key)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        volumeKey(keyCode) != null || super.onKeyUp(keyCode, event)

    private fun volumeKey(keyCode: Int): String? = when {
        model.state.value.choosing || model.state.value.status != Status.CONNECTED -> null
        keyCode == KeyEvent.KEYCODE_VOLUME_UP -> "KEY_VOLUP"
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN -> "KEY_VOLDOWN"
        else -> null
    }
}
