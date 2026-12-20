package com.bluechat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bluechat.app.ui.BlueChatApp
import com.bluechat.app.ui.theme.BlueChatTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BlueChatTheme {
                BlueChatApp()
            }
        }
    }
}
