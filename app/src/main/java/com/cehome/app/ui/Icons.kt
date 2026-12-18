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

val ListViewIcon: ImageVector by lazy {
    pathIcon("ViewList", "M3,5h4v4H3zM9,5h12v4H9zM3,10h4v4H3zM9,10h12v4H9zM3,15h4v4H3zM9,15h12v4H9z")
}

val GridViewIcon: ImageVector by lazy {
    pathIcon("GridView", "M3,3h8v8H3zM13,3h8v8h-8zM3,13h8v8H3zM13,13h8v8h-8z")
}

val DownloadIcon: ImageVector by lazy {
    pathIcon("Download", "M19,9h-4V3H9v6H5l7,7 7,-7zM5,18v2h14v-2H5z")
}

val PowerIcon: ImageVector by lazy {
    pathIcon(
        "PowerSettingsNew",
        "M13,3h-2v10h2V3zM17.83,5.17l-1.42,1.42C17.99,7.86 19,9.81 19,12c0,3.87-3.13,7-7,7s-7,-3.13-7,-7c0,-2.19 1.01,-4.14 2.58,-5.42" +
            "L6.17,5.17C4.23,6.82 3,9.26 3,12c0,4.97 4.03,9 9,9s9,-4.03 9,-9C21,9.26 19.77,6.82 17.83,5.17z",
    )
}

val MusicIcon: ImageVector by lazy {
    pathIcon("MusicNote", "M12,3v10.55c-0.59,-0.34-1.27,-0.55-2,-0.55c-2.21,0-4,1.79-4,4s1.79,4 4,4s4,-1.79 4,-4V7h4V3H12z")
}

val RoutineIcon: ImageVector by lazy {
    pathIcon(
        "AutoMode",
        "M19.03,3.56c-1.67,-1.39-3.74,-2.3-6.03,-2.51v2.01c1.73,0.19 3.31,0.88 4.61,1.92L19.03,3.56zM11,3.06V1.05" +
            "c-2.29,0.2-4.36,1.12-6.03,2.51l1.42,1.42C7.69,3.94 9.27,3.25 11,3.06zM4.98,6.39L3.56,4.97C2.17,6.64 1.26,8.71 1.05,11h2.01" +
            "C3.25,9.27 3.94,7.69 4.98,6.39zM20.94,11h2.01c-0.21,-2.29-1.12,-4.36-2.51,-6.03l-1.42,1.42C20.06,7.69 20.75,9.27 20.94,11z" +
            "M7,12l3.44,1.56L12,17l1.56,-3.44L17,12l-3.44,-1.56L12,7l-1.56,3.44L7,12zM12,21c-3.11,0-5.85,-1.59-7.46,-4H7v-2H1v6h2v-2.7" +
            "c1.99,2.84 5.27,4.7 9,4.7c4.87,0 9,-3.17 10.44,-7.56l-1.96,-0.45C19.25,18.48 15.92,21 12,21z",
    )
}

val PlayIcon: ImageVector by lazy { pathIcon("PlayArrow", "M8,5v14l11,-7z") }
val PauseIcon: ImageVector by lazy { pathIcon("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z") }
val NextIcon: ImageVector by lazy { pathIcon("SkipNext", "M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z") }
val PreviousIcon: ImageVector by lazy { pathIcon("SkipPrevious", "M6,6h2v12H6zM9.5,12l8.5,6V6z") }
val PhoneIcon: ImageVector by lazy { pathIcon("Smartphone", "M17,1.01L7,1c-1.1,0-2,0.9-2,2v18c0,1.1 0.9,2 2,2h10c1.1,0 2,-0.9 2,-2V3c0,-1.1-0.9,-1.99-2,-1.99zM17,19H7V5h10v14z") }
val PlaceIcon: ImageVector by lazy { pathIcon("Place", "M12,2C8.13,2 5,5.13 5,9c0,5.25 7,13 7,13s7,-7.75 7,-13c0,-3.87-3.13,-7-7,-7zM12,11.5c-1.38,0-2.5,-1.12-2.5,-2.5s1.12,-2.5 2.5,-2.5 2.5,1.12 2.5,2.5-1.12,2.5-2.5,2.5z") }

val CeilingIcon: ImageVector by lazy { pathIcon("Ceiling", "M11,3h2v7h-2zM3,16c0,-4 4,-6 9,-6s9,2 9,6zM9.5,17h5c0,1.6 -1.1,2.8 -2.5,2.8s-2.5,-1.2 -2.5,-2.8z") }
val FloorLampIcon: ImageVector by lazy { pathIcon("FloorLamp", "M8,2h8l2,7H6zM11,9h2v11h-2zM7,20h10v2H7z") }
val TableLampIcon: ImageVector by lazy { pathIcon("TableLamp", "M8,4h8l3,9H5zM11,13h2v6h-2zM8,19h8v2H8z") }
val StripIcon: ImageVector by lazy { pathIcon("Strip", "M3,4h18v4H3zM3,16h18v4H3zM19,8v3L5,16v-3z") }
val LightGroupIcon: ImageVector by lazy { pathIcon("LightGroup", "M7,4a4.8,4.8 0 0,0 -2.5,8.9V15h5v-2.1A4.8,4.8 0 0,0 7,4zM4.5,16.5h5v2h-5zM17,4a4.8,4.8 0 0,0 -2.5,8.9V15h5v-2.1A4.8,4.8 0 0,0 17,4zM14.5,16.5h5v2h-5z") }
val DevicesIcon: ImageVector by lazy { pathIcon("Dashboard", "M3,3h18v7H3zM3,13h8v8H3zM13,13h8v8h-8z") }

val AttentionIcon: ImageVector by lazy { pathIcon("Attention", "M12,2L1,21h22L12,2zM13,18h-2v-2h2v2zM13,14h-2v-4h2v4z") }
val SoundIcon: ImageVector by lazy { pathIcon("VolumeUp", "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z") }
val SilentIcon: ImageVector by lazy { pathIcon("VolumeOff", "M3,9v6h4l5,5V4L7,9H3zM21,9.4L19.6,8L17.5,10.1L15.4,8L14,9.4L16.1,11.5L14,13.6L15.4,15L17.5,12.9L19.6,15L21,13.6L18.9,11.5z") }
val SubwooferIcon: ImageVector by lazy { pathIcon("Subwoofer", "M5,3h14a2,2 0 0,1 2,2v14a2,2 0 0,1 -2,2H5a2,2 0 0,1 -2,-2V5a2,2 0 0,1 2,-2zM12,6a6,6 0 1,0 0,12a6,6 0 1,0 0,-12zM12,9a3,3 0 1,1 0,6a3,3 0 1,1 0,-6z") }
val SofaIcon: ImageVector by lazy { pathIcon("Sofa", "M21,10c-1.1,0 -2,0.9 -2,2v3H5v-3c0,-1.1 -0.9,-2 -2,-2s-2,0.9 -2,2v5c0,1.1 0.9,2 2,2h18c1.1,0 2,-0.9 2,-2v-5C23,10.9 22.1,10 21,10zM18,5H6C4.9,5 4,5.9 4,7v2.15c1.16,0.41 2,1.51 2,2.82V14h12v-2.03c0,-1.3 0.84,-2.4 2,-2.82V7C20,5.9 19.1,5 18,5z") }

val EqualizerIcon: ImageVector by lazy {
    pathIcon("Equalizer", "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6H13zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2H21zM15,9h2V7h4V5h-4V3h-2V9z")
}

// --- Routines ---
val ClockIcon: ImageVector by lazy { pathIcon("Schedule", "M11.99,2C6.47,2 2,6.48 2,12s4.47,10 9.99,10C17.52,22 22,17.52 22,12S17.52,2 11.99,2zM12,20c-4.42,0-8,-3.58-8,-8s3.58,-8 8,-8 8,3.58 8,8-3.58,8-8,8zM12.5,7H11v6l5.25,3.15 0.75,-1.23-4.5,-2.67z") }
val SunIcon: ImageVector by lazy { pathIcon("WbSunny", "M6.76,4.84l-1.8,-1.79 -1.41,1.41 1.79,1.79 1.42,-1.41zM4,10.5H1v2h3v-2zM13,0.55h-2V3.5h2V0.55zM20.45,4.46l-1.41,-1.41 -1.79,1.79 1.41,1.41 1.79,-1.79zM17.24,18.16l1.79,1.8 1.41,-1.41 -1.8,-1.79 -1.4,1.4zM20,10.5v2h3v-2h-3zM12,5.5c-3.31,0 -6,2.69 -6,6s2.69,6 6,6 6,-2.69 6,-6 -2.69,-6 -6,-6zM11,22.45h2V19.5h-2v2.95zM3.55,18.54l1.41,1.41 1.79,-1.8 -1.41,-1.41 -1.79,1.8z") }
val MoonIcon: ImageVector by lazy { pathIcon("Bedtime", "M12.34,2.02C6.59,1.82 2,6.42 2,12c0,5.52 4.48,10 10,10c3.71,0 6.93,-2.02 8.66,-5.02C13.15,16.73 8.57,8.55 12.34,2.02z") }
val WaitIcon: ImageVector by lazy { pathIcon("HourglassEmpty", "M6,2v6h0.01L6,8.01 10,12l-4,4 0.01,0.01H6V22h12v-5.99h-0.01L18,16l-4,-4 4,-3.99 -0.01,-0.01H18V2H6zM16,16.5V20H8v-3.5l4,-4 4,4zM12,11.5l-4,-4V4h8v3.5l-4,4z") }
val BellIcon: ImageVector by lazy { pathIcon("Notifications", "M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.89,2 2,2zM18,16v-5c0,-3.07 -1.64,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.63,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z") }
