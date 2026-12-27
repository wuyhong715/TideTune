package io.github.wuyhong715.tidetune

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.wuyhong715.tidetune.ui.TideApp
import io.github.wuyhong715.tidetune.work.AudioWorker

class MainActivity : ComponentActivity() {
    private val model by viewModels<TideModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { TideApp(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == AudioWorker.ACTION_QUEUE) model.dispatch(Action.Navigate(Section.TASKS))
    }

    override fun onResume() {
        super.onResume()
        model.dispatch(Action.Refresh)
    }
}
