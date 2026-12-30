package com.dimensity.view.input

data class PcKey(
    val label: String,
    val scancode: Int,
    val extended: Boolean = false,
    val weight: Float = 1f,
    val isModifier: Boolean = false
)

data class ShortcutItem(
    val label: String,
    val hint: String,
    val keys: List<Pair<Int, Boolean>> = emptyList(),
    val mediaVk: Int? = null
)

object Sc {
    const val ESC = 0x01
    const val K1 = 0x02; const val K2 = 0x03; const val K3 = 0x04; const val K4 = 0x05; const val K5 = 0x06
    const val K6 = 0x07; const val K7 = 0x08; const val K8 = 0x09; const val K9 = 0x0A; const val K0 = 0x0B
    const val MINUS = 0x0C; const val EQUALS = 0x0D; const val BACKSPACE = 0x0E; const val TAB = 0x0F
    const val Q = 0x10; const val W = 0x11; const val E = 0x12; const val R = 0x13; const val T = 0x14
    const val Y = 0x15; const val U = 0x16; const val I = 0x17; const val O = 0x18; const val P = 0x19
    const val LBRACKET = 0x1A; const val RBRACKET = 0x1B; const val ENTER = 0x1C; const val LCTRL = 0x1D
    const val A = 0x1E; const val S = 0x1F; const val D = 0x20; const val F = 0x21; const val G = 0x22
    const val H = 0x23; const val J = 0x24; const val K = 0x25; const val L = 0x26; const val SEMI = 0x27
    const val QUOTE = 0x28; const val GRAVE = 0x29; const val LSHIFT = 0x2A; const val BACKSLASH = 0x2B
    const val Z = 0x2C; const val X = 0x2D; const val C = 0x2E; const val V = 0x2F; const val B = 0x30
    const val N = 0x31; const val M = 0x32; const val COMMA = 0x33; const val DOT = 0x34; const val SLASH = 0x35
    const val RSHIFT = 0x36; const val LALT = 0x38; const val SPACE = 0x39; const val CAPS = 0x3A
    const val F1 = 0x3B; const val F2 = 0x3C; const val F3 = 0x3D; const val F4 = 0x3E; const val F5 = 0x3F
    const val F6 = 0x40; const val F7 = 0x41; const val F8 = 0x42; const val F9 = 0x43; const val F10 = 0x44
    const val F11 = 0x57; const val F12 = 0x58
    // Extended (E0)
    const val PRTSC = 0x37; const val HOME = 0x47; const val UP = 0x48; const val PGUP = 0x49
    const val LEFT = 0x4B; const val RIGHT = 0x4D; const val END = 0x4F; const val DOWN = 0x50
    const val PGDN = 0x51; const val INSERT = 0x52; const val DELETE = 0x53
    const val LWIN = 0x5B; const val RALT = 0x38
    // Media VK codes
    const val VK_VOLUME_MUTE = 0xAD
    const val VK_VOLUME_DOWN = 0xAE
    const val VK_VOLUME_UP = 0xAF
    const val VK_MEDIA_NEXT = 0xB0
    const val VK_MEDIA_PREV = 0xB1
    const val VK_MEDIA_PLAY_PAUSE = 0xB3
}

val KEYBOARD_FN_ROW = listOf(
    PcKey("Esc", Sc.ESC),
    PcKey("F1", Sc.F1), PcKey("F2", Sc.F2), PcKey("F3", Sc.F3), PcKey("F4", Sc.F4),
    PcKey("F5", Sc.F5), PcKey("F6", Sc.F6), PcKey("F7", Sc.F7), PcKey("F8", Sc.F8),
    PcKey("F9", Sc.F9), PcKey("F10", Sc.F10), PcKey("F11", Sc.F11), PcKey("F12", Sc.F12),
    PcKey("Imp", Sc.PRTSC, true), PcKey("Ins", Sc.INSERT, true), PcKey("Sup", Sc.DELETE, true),
    PcKey("Ini", Sc.HOME, true), PcKey("Fin", Sc.END, true),
    PcKey("ReP", Sc.PGUP, true), PcKey("AvP", Sc.PGDN, true)
)

val KEYBOARD_MAIN_ROWS = listOf(
    listOf(
        PcKey("`", Sc.GRAVE), PcKey("1", Sc.K1), PcKey("2", Sc.K2), PcKey("3", Sc.K3), PcKey("4", Sc.K4),
        PcKey("5", Sc.K5), PcKey("6", Sc.K6), PcKey("7", Sc.K7), PcKey("8", Sc.K8), PcKey("9", Sc.K9),
        PcKey("0", Sc.K0), PcKey("-", Sc.MINUS), PcKey("=", Sc.EQUALS), PcKey("⌫", Sc.BACKSPACE, weight = 1.6f)
    ),
    listOf(
        PcKey("Tab", Sc.TAB, weight = 1.4f), PcKey("Q", Sc.Q), PcKey("W", Sc.W), PcKey("E", Sc.E),
        PcKey("R", Sc.R), PcKey("T", Sc.T), PcKey("Y", Sc.Y), PcKey("U", Sc.U), PcKey("I", Sc.I),
        PcKey("O", Sc.O), PcKey("P", Sc.P), PcKey("[", Sc.LBRACKET), PcKey("]", Sc.RBRACKET), PcKey("\\", Sc.BACKSLASH)
    ),
    listOf(
        PcKey("Mayús", Sc.CAPS, weight = 1.6f), PcKey("A", Sc.A), PcKey("S", Sc.S), PcKey("D", Sc.D),
        PcKey("F", Sc.F), PcKey("G", Sc.G), PcKey("H", Sc.H), PcKey("J", Sc.J), PcKey("K", Sc.K),
        PcKey("L", Sc.L), PcKey(";", Sc.SEMI), PcKey("'", Sc.QUOTE), PcKey("Intro", Sc.ENTER, weight = 1.8f)
    ),
    listOf(
        PcKey("Shift", Sc.LSHIFT, weight = 1.8f, isModifier = true), PcKey("Z", Sc.Z), PcKey("X", Sc.X),
        PcKey("C", Sc.C), PcKey("V", Sc.V), PcKey("B", Sc.B), PcKey("N", Sc.N), PcKey("M", Sc.M),
        PcKey(",", Sc.COMMA), PcKey(".", Sc.DOT), PcKey("/", Sc.SLASH),
        PcKey("↑", Sc.UP, true), PcKey("Sup", Sc.DELETE, true, weight = 1.2f)
    ),
    listOf(
        PcKey("Ctrl", Sc.LCTRL, weight = 1.3f, isModifier = true),
        PcKey("Win", Sc.LWIN, true, weight = 1.2f, isModifier = true),
        PcKey("Alt", Sc.LALT, weight = 1.2f, isModifier = true),
        PcKey("Espacio", Sc.SPACE, weight = 4.6f),
        PcKey("AltGr", Sc.RALT, true, weight = 1.2f, isModifier = true),
        PcKey("←", Sc.LEFT, true), PcKey("↓", Sc.DOWN, true), PcKey("→", Sc.RIGHT, true)
    )
)

val SHORTCUT_PROFILES: Map<String, List<ShortcutItem>> = linkedMapOf(
    "Escritorio" to listOf(
        ShortcutItem("Alt + Tab", "Cambiar ventana", listOf(Sc.LALT to false, Sc.TAB to false)),
        ShortcutItem("Win + D", "Escritorio", listOf(Sc.LWIN to true, Sc.D to false)),
        ShortcutItem("Win + Tab", "Vista tareas", listOf(Sc.LWIN to true, Sc.TAB to false)),
        ShortcutItem("Win + E", "Explorador", listOf(Sc.LWIN to true, Sc.E to false)),
        ShortcutItem("Ctrl+Shift+Esc", "Admin. tareas", listOf(Sc.LCTRL to false, Sc.LSHIFT to false, Sc.ESC to false)),
        ShortcutItem("Win+Shift+S", "Captura", listOf(Sc.LWIN to true, Sc.LSHIFT to false, Sc.S to false)),
        ShortcutItem("Alt + F4", "Cerrar app", listOf(Sc.LALT to false, Sc.F4 to false)),
        ShortcutItem("Win + L", "Bloquear PC", listOf(Sc.LWIN to true, Sc.L to false)),
        ShortcutItem("Copiar", "Ctrl + C", listOf(Sc.LCTRL to false, Sc.C to false)),
        ShortcutItem("Pegar", "Ctrl + V", listOf(Sc.LCTRL to false, Sc.V to false)),
        ShortcutItem("Cortar", "Ctrl + X", listOf(Sc.LCTRL to false, Sc.X to false)),
        ShortcutItem("Deshacer", "Ctrl + Z", listOf(Sc.LCTRL to false, Sc.Z to false)),
        ShortcutItem("Rehacer", "Ctrl + Y", listOf(Sc.LCTRL to false, Sc.Y to false)),
        ShortcutItem("Todo", "Ctrl + A", listOf(Sc.LCTRL to false, Sc.A to false)),
        ShortcutItem("Guardar", "Ctrl + S", listOf(Sc.LCTRL to false, Sc.S to false)),
        ShortcutItem("Buscar", "Ctrl + F", listOf(Sc.LCTRL to false, Sc.F to false))
    ),
    "Multimedia" to listOf(
        ShortcutItem("Vol -", "Bajar", mediaVk = Sc.VK_VOLUME_DOWN),
        ShortcutItem("Silenciar", "Mute", mediaVk = Sc.VK_VOLUME_MUTE),
        ShortcutItem("Vol +", "Subir", mediaVk = Sc.VK_VOLUME_UP),
        ShortcutItem("Anterior", "Pista", mediaVk = Sc.VK_MEDIA_PREV),
        ShortcutItem("Play / Pausa", "Media", mediaVk = Sc.VK_MEDIA_PLAY_PAUSE),
        ShortcutItem("Siguiente", "Pista", mediaVk = Sc.VK_MEDIA_NEXT),
        ShortcutItem("Pantalla comp.", "F11", listOf(Sc.F11 to false)),
        ShortcutItem("Video Full", "F", listOf(Sc.F to false)),
        ShortcutItem("Pausa Video", "K", listOf(Sc.K to false)),
        ShortcutItem("Rebobinar", "←", listOf(Sc.LEFT to true)),
        ShortcutItem("Adelantar", "→", listOf(Sc.RIGHT to true)),
        ShortcutItem("Esc", "Salir", listOf(Sc.ESC to false))
    ),
    "Gaming / Dev" to listOf(
        ShortcutItem("F5", "Recargar/Run", listOf(Sc.F5 to false)),
        ShortcutItem("F9", "Overlay", listOf(Sc.F9 to false)),
        ShortcutItem("F10", "Menú", listOf(Sc.F10 to false)),
        ShortcutItem("F12", "DevTools", listOf(Sc.F12 to false)),
        ShortcutItem("Alt + Enter", "Fullscreen", listOf(Sc.LALT to false, Sc.ENTER to false)),
        ShortcutItem("Win + G", "Game Bar", listOf(Sc.LWIN to true, Sc.G to false)),
        ShortcutItem("Alt + Z", "NVIDIA Overlay", listOf(Sc.LALT to false, Sc.Z to false)),
        ShortcutItem("Ctrl + W", "Cerrar pestaña", listOf(Sc.LCTRL to false, Sc.W to false)),
        ShortcutItem("Ctrl+Shift+T", "Reabrir pestaña", listOf(Sc.LCTRL to false, Sc.LSHIFT to false, Sc.T to false)),
        ShortcutItem("Ctrl + Tab", "Sig. pestaña", listOf(Sc.LCTRL to false, Sc.TAB to false)),
        ShortcutItem("Ctrl + `", "Terminal", listOf(Sc.LCTRL to false, Sc.GRAVE to false)),
        ShortcutItem("Ctrl + C", "Detener CLI", listOf(Sc.LCTRL to false, Sc.C to false))
    )
)
