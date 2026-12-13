package com.nicosaif.pigeon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.ui.PigeonNavHost
import com.nicosaif.pigeon.ui.theme.PigeonTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var sessionStore: SessionStore

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PigeonTheme {
                PigeonNavHost(sessionStore)
            }
        }
    }
}
