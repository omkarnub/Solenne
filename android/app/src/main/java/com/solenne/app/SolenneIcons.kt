package com.solenne.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object SolenneIcons {
    // Authentic iOS SF Symbol: play.fill (full-weight Apple Music rounded triangle)
    val Play: ImageVector by lazy {
        ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(6.2f, 4.35f)
                curveTo(6.2f, 3.22f, 7.42f, 2.52f, 8.40f, 3.10f)
                lineTo(20.45f, 10.75f)
                curveTo(21.35f, 11.32f, 21.35f, 12.68f, 20.45f, 13.25f)
                lineTo(8.40f, 20.90f)
                curveTo(7.42f, 21.48f, 6.2f, 20.78f, 6.2f, 19.65f)
                close()
            }
        }.build()
    }

    // Authentic iOS SF Symbol: pause.fill (bold rounded Apple Music vertical bars)
    val Pause: ImageVector by lazy {
        ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                // Left bar (x: 4.8..9.6, y: 3.6..20.4, r: 1.5)
                moveTo(6.3f, 3.6f)
                horizontalLineTo(8.1f)
                curveTo(8.93f, 3.6f, 9.6f, 4.27f, 9.6f, 5.1f)
                verticalLineTo(18.9f)
                curveTo(9.6f, 19.73f, 8.93f, 20.4f, 8.1f, 20.4f)
                horizontalLineTo(6.3f)
                curveTo(5.47f, 20.4f, 4.8f, 19.73f, 4.8f, 18.9f)
                verticalLineTo(5.1f)
                curveTo(4.8f, 4.27f, 5.47f, 3.6f, 6.3f, 3.6f)
                close()

                // Right bar (x: 14.4..19.2, y: 3.6..20.4, r: 1.5)
                moveTo(15.9f, 3.6f)
                horizontalLineTo(17.7f)
                curveTo(18.53f, 3.6f, 19.2f, 4.27f, 19.2f, 5.1f)
                verticalLineTo(18.9f)
                curveTo(19.2f, 19.73f, 18.53f, 20.4f, 17.7f, 20.4f)
                horizontalLineTo(15.9f)
                curveTo(15.07f, 20.4f, 14.4f, 19.73f, 14.4f, 18.9f)
                verticalLineTo(5.1f)
                curveTo(14.4f, 4.27f, 15.07f, 3.6f, 15.9f, 3.6f)
                close()
            }
        }.build()
    }

    // Authentic iOS SF Symbol: forward.fill (double right-pointing rounded triangles)
    val SkipNext: ImageVector by lazy {
        ImageVector.Builder("SkipNext", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                // Left triangle
                moveTo(2.4f, 6.75f)
                curveTo(2.4f, 5.88f, 3.36f, 5.36f, 4.10f, 5.82f)
                lineTo(11.65f, 11.06f)
                curveTo(12.28f, 11.50f, 12.28f, 12.50f, 11.65f, 12.94f)
                lineTo(4.10f, 18.18f)
                curveTo(3.36f, 18.64f, 2.4f, 18.12f, 2.4f, 17.25f)
                close()

                // Right triangle
                moveTo(12.2f, 6.75f)
                curveTo(12.2f, 5.88f, 13.16f, 5.36f, 13.90f, 5.82f)
                lineTo(21.45f, 11.06f)
                curveTo(22.08f, 11.50f, 22.08f, 12.50f, 21.45f, 12.94f)
                lineTo(13.90f, 18.18f)
                curveTo(13.16f, 18.64f, 12.2f, 18.12f, 12.2f, 17.25f)
                close()
            }
        }.build()
    }

    // Authentic iOS SF Symbol: backward.fill (double left-pointing rounded triangles)
    val SkipPrevious: ImageVector by lazy {
        ImageVector.Builder("SkipPrevious", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                // Left triangle
                moveTo(11.8f, 6.75f)
                curveTo(11.8f, 5.88f, 10.84f, 5.36f, 10.10f, 5.82f)
                lineTo(2.55f, 11.06f)
                curveTo(1.92f, 11.50f, 1.92f, 12.50f, 2.55f, 12.94f)
                lineTo(10.10f, 18.18f)
                curveTo(10.84f, 18.64f, 11.8f, 18.12f, 11.8f, 17.25f)
                close()

                // Right triangle
                moveTo(21.6f, 6.75f)
                curveTo(21.6f, 5.88f, 20.64f, 5.36f, 19.90f, 5.82f)
                lineTo(12.35f, 11.06f)
                curveTo(11.72f, 11.50f, 11.72f, 12.50f, 12.35f, 12.94f)
                lineTo(19.90f, 18.18f)
                curveTo(20.64f, 18.64f, 21.6f, 18.12f, 21.6f, 17.25f)
                close()
            }
        }.build()
    }

    val Shuffle: ImageVector by lazy {
        ImageVector.Builder("Shuffle", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 16.5f)
                horizontalLineTo(6.2f)
                curveTo(8.1f, 16.5f, 9.4f, 15.6f, 10.8f, 13.7f)
                lineTo(13.2f, 10.3f)
                curveTo(14.6f, 8.4f, 15.9f, 7.5f, 17.8f, 7.5f)
                horizontalLineTo(20.2f)

                moveTo(17.7f, 5.0f)
                lineTo(20.5f, 7.5f)
                lineTo(17.7f, 10.0f)

                moveTo(3.5f, 7.5f)
                horizontalLineTo(6.2f)
                curveTo(7.7f, 7.5f, 8.8f, 8.1f, 9.8f, 9.4f)

                moveTo(14.2f, 14.6f)
                curveTo(15.2f, 15.9f, 16.3f, 16.5f, 17.8f, 16.5f)
                horizontalLineTo(20.2f)

                moveTo(17.7f, 14.0f)
                lineTo(20.5f, 16.5f)
                lineTo(17.7f, 19.0f)
            }
        }.build()
    }

    val Repeat: ImageVector by lazy {
        ImageVector.Builder("Repeat", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.0f, 11.5f)
                verticalLineTo(9.8f)
                curveTo(4.0f, 8.0f, 5.4f, 6.8f, 7.2f, 6.8f)
                horizontalLineTo(19.5f)
                moveTo(16.8f, 4.3f)
                lineTo(19.8f, 6.8f)
                lineTo(16.8f, 9.3f)

                moveTo(20.0f, 12.5f)
                verticalLineTo(14.2f)
                curveTo(20.0f, 16.0f, 18.6f, 17.2f, 16.8f, 17.2f)
                horizontalLineTo(4.5f)
                moveTo(7.2f, 14.7f)
                lineTo(4.2f, 17.2f)
                lineTo(7.2f, 19.7f)
            }
        }.build()
    }

    val RepeatOne: ImageVector by lazy {
        ImageVector.Builder("RepeatOne", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.0f, 11.5f)
                verticalLineTo(9.8f)
                curveTo(4.0f, 8.0f, 5.4f, 6.8f, 7.2f, 6.8f)
                horizontalLineTo(19.5f)
                moveTo(16.8f, 4.3f)
                lineTo(19.8f, 6.8f)
                lineTo(16.8f, 9.3f)

                moveTo(20.0f, 12.5f)
                verticalLineTo(14.2f)
                curveTo(20.0f, 16.0f, 18.6f, 17.2f, 16.8f, 17.2f)
                horizontalLineTo(4.5f)
                moveTo(7.2f, 14.7f)
                lineTo(4.2f, 17.2f)
                lineTo(7.2f, 19.7f)
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(12.8f, 15.0f)
                verticalLineTo(9.2f)
                horizontalLineTo(11.6f)
                lineTo(10.1f, 10.3f)
                verticalLineTo(11.4f)
                lineTo(11.4f, 10.6f)
                verticalLineTo(15.0f)
                close()
            }
        }.build()
    }

    val VolumeUp: ImageVector by lazy {
        ImageVector.Builder("VolumeUp", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(3f, 9f); verticalLineTo(15f); horizontalLineTo(7f); lineTo(12f, 20f)
                verticalLineTo(4f); lineTo(7f, 9f); close()
                moveTo(16.5f, 12f); curveTo(16.5f, 10.23f, 15.48f, 8.71f, 14f, 7.97f)
                verticalLineTo(16.02f); curveTo(15.48f, 15.29f, 16.5f, 13.77f, 16.5f, 12f); close()
                moveTo(14f, 3.23f); verticalLineTo(5.29f); curveTo(16.89f, 6.15f, 19f, 8.83f, 19f, 12f)
                curveTo(19f, 15.17f, 16.89f, 17.85f, 14f, 18.71f); verticalLineTo(20.77f)
                curveTo(18.01f, 19.86f, 21f, 16.28f, 21f, 12f); curveTo(21f, 7.72f, 18.01f, 4.14f, 14f, 3.23f); close()
            }
        }.build()
    }

    val VolumeOff: ImageVector by lazy {
        ImageVector.Builder("VolumeOff", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(16.5f, 12f); curveTo(16.5f, 10.23f, 15.48f, 8.71f, 14f, 7.97f)
                verticalLineTo(10.18f); lineTo(16.45f, 12.63f); close()
                moveTo(4.27f, 3f); lineTo(3f, 4.27f); lineTo(7.73f, 9f); horizontalLineTo(3f)
                verticalLineTo(15f); horizontalLineTo(7f); lineTo(12f, 20f); verticalLineTo(13.27f)
                lineTo(16.25f, 17.52f); curveTo(15.58f, 18.04f, 14.83f, 18.45f, 14f, 18.7f)
                verticalLineTo(20.77f); curveTo(15.38f, 20.45f, 16.63f, 19.81f, 17.69f, 18.95f)
                lineTo(19.73f, 21f); lineTo(21f, 19.73f); lineTo(12f, 10.73f); close()
                moveTo(12f, 4f); lineTo(9.91f, 6.09f); lineTo(12f, 8.18f); close()
            }
        }.build()
    }

    val Lyrics: ImageVector by lazy {
        ImageVector.Builder("Lyrics", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(4f, 6f); horizontalLineTo(20f); verticalLineTo(8f); horizontalLineTo(4f); close()
                moveTo(4f, 11f); horizontalLineTo(16f); verticalLineTo(13f); horizontalLineTo(4f); close()
                moveTo(4f, 16f); horizontalLineTo(12f); verticalLineTo(18f); horizontalLineTo(4f); close()
            }
        }.build()
    }

    val LayoutGrid: ImageVector by lazy {
        ImageVector.Builder("LayoutGrid", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(3f, 5f); horizontalLineTo(10f); verticalLineTo(19f); horizontalLineTo(3f); close()
                moveTo(13f, 5f); horizontalLineTo(21f); verticalLineTo(11f); horizontalLineTo(13f); close()
                moveTo(13f, 13f); horizontalLineTo(21f); verticalLineTo(19f); horizontalLineTo(13f); close()
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder("Settings", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(19.14f, 12.94f)
                curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
                curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.13f, 11.06f)
                lineTo(21.16f, 9.48f); lineTo(19.24f, 6.16f); lineTo(16.86f, 7.12f)
                curveTo(16.36f, 6.74f, 15.81f, 6.42f, 15.22f, 6.17f)
                lineTo(14.86f, 3.64f); horizontalLineTo(11.02f); lineTo(10.66f, 6.17f)
                curveTo(10.07f, 6.42f, 9.52f, 6.74f, 9.02f, 7.12f)
                lineTo(6.64f, 6.16f); lineTo(4.72f, 9.48f); lineTo(6.75f, 11.06f)
                curveTo(6.7f, 11.36f, 6.68f, 11.69f, 6.68f, 12f)
                curveTo(6.68f, 12.31f, 6.7f, 12.64f, 6.75f, 12.94f)
                lineTo(4.72f, 14.52f); lineTo(6.64f, 17.84f); lineTo(9.02f, 16.88f)
                curveTo(9.52f, 17.26f, 10.07f, 17.58f, 10.66f, 17.83f)
                lineTo(11.02f, 20.36f); horizontalLineTo(14.86f); lineTo(15.22f, 17.83f)
                curveTo(15.81f, 17.58f, 16.36f, 17.26f, 16.86f, 16.88f)
                lineTo(19.24f, 17.84f); lineTo(21.16f, 14.52f); close()
                moveTo(12.94f, 15.2f)
                curveTo(11.17f, 15.2f, 9.74f, 13.77f, 9.74f, 12f)
                curveTo(9.74f, 10.23f, 11.17f, 8.8f, 12.94f, 8.8f)
                curveTo(14.71f, 8.8f, 16.14f, 10.23f, 16.14f, 12f)
                curveTo(16.14f, 13.77f, 14.71f, 15.2f, 12.94f, 15.2f); close()
            }
        }.build()
    }
}
