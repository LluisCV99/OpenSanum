package org.opensanum.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.opensanum.designsystem.components.OpenSanumEditorialHeader
import org.opensanum.designsystem.components.OpenSanumGroupedCard
import org.opensanum.designsystem.theme.OpenSanumTheme

class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val prefs = (application as OpenSanumApplication).container.preferences
            OpenSanumTheme(themeMode = prefs.themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        OpenSanumEditorialHeader(
                            title = stringResource(R.string.health_connect_title),
                            subtitle = stringResource(R.string.privacy_offline_badge),
                        )

                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            OpenSanumGroupedCard {
                                Text(
                                    text = stringResource(R.string.health_privacy),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(18.dp),
                                )
                            }

                            Button(
                                onClick = ::finish,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                            ) {
                                Text(stringResource(android.R.string.ok))
                            }
                        }
                    }
                }
            }
        }
    }
}
