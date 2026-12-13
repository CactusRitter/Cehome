package com.cehome.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Builds a 24dp icon from Material SVG path data (for icons not in material-icons-core), as in Cenotes. */
private fun pathIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black)).build()

val LightIcon: ImageVector by lazy {
    pathIcon("Lightbulb", "M9,21c0,0.55 0.45,1 1,1h4c0.55,0 1,-0.45 1,-1v-1H9V21zM12,2C8.14,2 5,5.14 5,9c0,2.38 1.19,4.47 3,5.74V17c0,0.55 0.45,1 1,1h6c0.55,0 1,-0.45 1,-1v-2.26c1.81,-1.27 3,-3.36 3,-5.74C19,5.14 15.86,2 12,2z")
}

val PlugIcon: ImageVector by lazy {
    pathIcon("Power", "M16,7V3h-2v4h-4V3H8v4H7.99C6.89,7 6,7.89 6,8.98v5.52L9.5,18v3h5v-3l3.5,-3.5V9c0,-1.1 -0.9,-2 -2,-2z")
}

val SpeakerIcon: ImageVector by lazy {
    pathIcon(
        "Speaker",
        "M17,2H7c-1.1,0-2,0.9-2,2v16c0,1.1,0.9,1.99,2,1.99L17,22c1.1,0,2-0.9,2-2V4C19,2.9,18.1,2,17,2zM12,4c1.1,0,2,0.9,2,2s-0.9,2-2,2" +
            "c-1.11,0-2-0.9-2-2S10.89,4,12,4zM12,20c-2.76,0-5-2.24-5-5s2.24-5,5-5s5,2.24,5,5S14.76,20,12,20zM12,12c-1.66,0-3,1.34-3,3s1.34,3,3,3" +
            "s3-1.34,3-3S13.66,12,12,12z",
    )
}

val VolumeIcon: ImageVector by lazy {
    pathIcon(
        "VolumeUp",
        "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77-1.02,-3.29-2.5,-4.03v8.05C15.48,15.29 16.5,13.77 16.5,12zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71" +
            "s-2.11,5.85-5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77S18.01,4.14 14,3.23z",
    )
}

val LinkIcon: ImageVector by lazy {
    pathIcon(
        "Link",
        "M3.9,12c0,-1.71 1.39,-3.1 3.1,-3.1h4V7H7c-2.76,0-5,2.24-5,5s2.24,5,5,5h4v-1.9H7C5.29,15.1 3.9,13.71 3.9,12zM8,13h8v-2H8V13z" +
            "M17,7h-4v1.9h4c1.71,0 3.1,1.39 3.1,3.1s-1.39,3.1-3.1,3.1h-4V17h4c2.76,0 5,-2.24 5,-5S19.76,7 17,7z",
    )
}

val PaletteIcon: ImageVector by lazy {
    pathIcon(
        "Palette",
        "M12,3c-4.97,0-9,4.03-9,9s4.03,9,9,9c0.83,0,1.5-0.67,1.5-1.5c0-0.39-0.15-0.74-0.39-1.01" +
            "c-0.23-0.26-0.38-0.61-0.38-0.99c0-0.83,0.67-1.5,1.5-1.5H16c2.76,0,5-2.24,5-5C21,6.58,16.97,3,12,3z" +
            "M6.5,12C5.67,12,5,11.33,5,10.5S5.67,9,6.5,9S8,9.67,8,10.5S7.33,12,6.5,12z" +
            "M9.5,8C8.67,8,8,7.33,8,6.5S8.67,5,9.5,5S11,5.67,11,6.5S10.33,8,9.5,8z" +
            "M14.5,8C13.67,8,13,7.33,13,6.5S13.67,5,14.5,5S16,5.67,16,6.5S15.33,8,14.5,8z" +
            "M17.5,12c-0.83,0-1.5-0.67-1.5-1.5S16.67,9,17.5,9S19,9.67,19,10.5S18.33,12,17.5,12z",
    )
}

val DownloadIcon: ImageVector by lazy {
    pathIcon("Download", "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
}
