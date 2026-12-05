package com.lexnicholls.cardinalcoop

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.lexnicholls.cardinalcoop.ui.map.MeetingPointMapScreen
import com.lexnicholls.cardinalcoop.ui.theme.CardinalCoopTheme
import com.lexnicholls.cardinalcoop.ui.viewmodel.MeetingPointViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MeetingPointViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CardinalCoopTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MeetingPointMapScreen(viewModel = viewModel)
                }
            }
        }
    }
}
