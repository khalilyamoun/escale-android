package com.kyamoun.escale.ui.quality

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.theme.EscaleTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config as RoboConfig
import org.robolectric.annotation.GraphicsMode

/** The status legend and each detail line, to check the marks and wording. Run with -Pscreenshots. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w411dp-h1100dp-night-xhdpi", sdk = [36])
class StatusScreenshots {
    @get:Rule val compose = createComposeRule()

    @Test fun legendAndDetails() {
        val now = 2 * 60 * 60_000L
        val route = LinkRoute(true, LinkNetwork.Wifi)
        val examples = listOf(
            StatusReading(ServiceStatus.Up, StatusReason.Answering, medianMs = 142.0),
            StatusReading(ServiceStatus.Slow, StatusReason.SlowReplies, medianMs = 1430.0),
            StatusReading(ServiceStatus.Slow, StatusReason.Unstable, answered = 7, window = 10),
            StatusReading(ServiceStatus.Down, StatusReason.NoReply, Probe(now, route, error = ProbeError.Timeout)),
            StatusReading(ServiceStatus.Down, StatusReason.ServerError, Probe(now, route, 30, 502)),
            StatusReading(ServiceStatus.Unknown, StatusReason.Confirming),
            StatusReading(ServiceStatus.Unknown, StatusReason.Stale, checkedAt = now - 2 * 60 * 60_000L),
            StatusReading(ServiceStatus.NeedsVpn, StatusReason.VpnOff),
        )
        compose.setContent {
            EscaleTheme(Appearance()) {
                Surface {
                    Column(Modifier.fillMaxWidth()) {
                        Box(Modifier.height(520.dp)) { QualitySettingsScreen(QualitySettings()) {} }
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            for (reading in examples) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StatusMark(reading.status, size = 10)
                                Column {
                                    Text(statusName(reading.status), style = MaterialTheme.typography.titleSmall)
                                    Text(statusDetail(reading, now), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/widget-shots/status-legend.png")
    }
}
