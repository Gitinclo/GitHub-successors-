package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.core.Mesh3DData
import com.example.ui.theme.LocalKestrelColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@Composable
fun Mesh3DViewer(
    mesh: Mesh3DData,
    modifier: Modifier = Modifier
) {
    val kestrel = LocalKestrelColors.current
    val primaryTeal = MaterialTheme.colorScheme.primary
    val accentAmber = kestrel.amber
    val surfaceDeep = kestrel.surfaceDeep

    var rotY by remember(mesh.name) { mutableFloatStateOf(0.55f) }
    var rotX by remember(mesh.name) { mutableFloatStateOf(0.35f) }
    var zoom by remember(mesh.name) { mutableFloatStateOf(1.0f) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceDeep)
            .border(1.dp, primaryTeal.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "3D WIREFRAME • ${mesh.name}",
                style = MaterialTheme.typography.labelMedium,
                color = primaryTeal
            )
            Text(
                text = "${mesh.vertices.size}v / ${mesh.edges.size}e",
                style = MaterialTheme.typography.labelSmall,
                color = kestrel.textMuted
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF13222B), surfaceDeep)
                    )
                )
                .pointerInput(mesh.name) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        rotY += dragAmount.x * 0.012f
                        rotX = (rotX + dragAmount.y * 0.012f).coerceIn(-1.4f, 1.4f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val baseScale = min(size.width, size.height) * 0.36f * zoom
                val cosY = cos(rotY)
                val sinY = sin(rotY)
                val cosX = cos(rotX)
                val sinX = sin(rotX)

                // Subtle telemetry grid reticle
                val gridColor = primaryTeal.copy(alpha = 0.08f)
                drawLine(gridColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1f)
                drawLine(gridColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1f)

                val projected = mesh.vertices.map { v ->
                    // Rotate around Y then X
                    val x1 = v.x * cosY - v.z * sinY
                    val z1 = v.x * sinY + v.z * cosY
                    val y2 = v.y * cosX - z1 * sinX
                    val z2 = v.y * sinX + z1 * cosX
                    val perspective = 3.2f / (3.2f - z2.coerceIn(-2.0f, 2.2f))
                    Triple(
                        cx + x1 * baseScale * perspective,
                        cy - y2 * baseScale * perspective,
                        z2
                    )
                }

                mesh.edges.forEach { (aIdx, bIdx) ->
                    if (aIdx in projected.indices && bIdx in projected.indices) {
                        val a = projected[aIdx]
                        val b = projected[bIdx]
                        val depthAlpha = (((a.third + b.third) * 0.25f) + 0.65f).coerceIn(0.22f, 1.0f)
                        drawLine(
                            color = primaryTeal.copy(alpha = depthAlpha),
                            start = Offset(a.first, a.second),
                            end = Offset(b.first, b.second),
                            strokeWidth = if (depthAlpha > 0.7f) 2.2f else 1.2f
                        )
                    }
                }

                projected.take(160).forEach { (px, py, z) ->
                    val alpha = (z * 0.3f + 0.7f).coerceIn(0.25f, 1.0f)
                    drawCircle(
                        color = accentAmber.copy(alpha = alpha),
                        radius = 2.6f,
                        center = Offset(px, py)
                    )
                }
            }

            Text(
                text = "Drag to orbit 3D mesh",
                style = MaterialTheme.typography.labelSmall,
                color = kestrel.textMuted,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Zoom", style = MaterialTheme.typography.labelSmall, color = kestrel.textMuted)
            Slider(
                value = zoom,
                onValueChange = { zoom = it },
                valueRange = 0.6f..1.8f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = primaryTeal,
                    activeTrackColor = primaryTeal
                )
            )
            Text("${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = primaryTeal)
        }
    }
}
