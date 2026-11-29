package com.example.domain

import kotlin.math.pow

enum class TuningCategory(val label: String) {
    STANDARD("Standard & Drop"),
    DOWNTUNED("Downtuned"),
    OPEN("Open & Modal"),
    EXTENDED("7-String")
}

data class GuitarTuning(
    val id: String,
    val name: String,
    val shortName: String,
    val category: TuningCategory,
    /** Open string MIDI pitches ordered from lowest-pitched string (index 0) to highest-pitched string. */
    val openStringMidi: List<Int>,
    /** String labels ordered from lowest-pitched string to highest-pitched string. */
    val stringLabels: List<String>,
    val description: String,
    val genreHint: String
) {
    val stringCount: Int get() = openStringMidi.size
    val lowestMidi: Int get() = openStringMidi.minOrNull() ?: 40
    val highestOpenMidi: Int get() = openStringMidi.maxOrNull() ?: 64

    fun formattedStringsLowToHigh(): String = stringLabels.joinToString(" ")
    fun formattedStringsHighToLow(): List<String> = stringLabels.reversed()
}

object GuitarTunings {
    val STANDARD_E = GuitarTuning(
        id = "standard",
        name = "Standard (E A D G B E)",
        shortName = "Standard E",
        category = TuningCategory.STANDARD,
        openStringMidi = listOf(40, 45, 50, 55, 59, 64),
        stringLabels = listOf("E", "A", "D", "G", "B", "e"),
        description = "Classic 6-string standard tuning (E2–E4).",
        genreHint = "Rock, Pop, Blues, Jazz"
    )

    val DROP_D = GuitarTuning(
        id = "drop_d",
        name = "Drop D (D A D G B E)",
        shortName = "Drop D",
        category = TuningCategory.STANDARD,
        openStringMidi = listOf(38, 45, 50, 55, 59, 64),
        stringLabels = listOf("D", "A", "D", "G", "B", "e"),
        description = "Low 6th string dropped a whole step to D2 for one-finger power chords.",
        genreHint = "Alt Rock, Grunge, Metal"
    )

    val HALF_STEP_DOWN = GuitarTuning(
        id = "eb_standard",
        name = "Half-Step Down (Eb Ab Db Gb Bb Eb)",
        shortName = "Eb Standard",
        category = TuningCategory.DOWNTUNED,
        openStringMidi = listOf(39, 44, 49, 54, 58, 63),
        stringLabels = listOf("Eb", "Ab", "Db", "Gb", "Bb", "eb"),
        description = "All strings tuned down one semitone.",
        genreHint = "Blues Rock, 90s Alt, Hendrix"
    )

    val D_STANDARD = GuitarTuning(
        id = "d_standard",
        name = "D Standard (D G C F A D)",
        shortName = "D Standard",
        category = TuningCategory.DOWNTUNED,
        openStringMidi = listOf(38, 43, 48, 53, 57, 62),
        stringLabels = listOf("D", "G", "C", "F", "A", "d"),
        description = "All strings tuned down one whole step.",
        genreHint = "Melodic Metal, Stoner, Folk"
    )

    val DROP_CSHARP = GuitarTuning(
        id = "drop_csharp",
        name = "Drop C# (C# G# C# F# A# D#)",
        shortName = "Drop C#",
        category = TuningCategory.DOWNTUNED,
        openStringMidi = listOf(37, 44, 49, 54, 58, 63),
        stringLabels = listOf("C#", "G#", "C#", "F#", "A#", "d#"),
        description = "Eb standard with the lowest string dropped to C#2.",
        genreHint = "Hard Rock, Post-Grunge"
    )

    val DROP_C = GuitarTuning(
        id = "drop_c",
        name = "Drop C (C G C F A D)",
        shortName = "Drop C",
        category = TuningCategory.DOWNTUNED,
        openStringMidi = listOf(36, 43, 48, 53, 57, 62),
        stringLabels = listOf("C", "G", "C", "F", "A", "d"),
        description = "D standard with the 6th string dropped to C2.",
        genreHint = "Metalcore, Djent, Heavy Rock"
    )

    val C_STANDARD = GuitarTuning(
        id = "c_standard",
        name = "C Standard (C F Bb Eb G C)",
        shortName = "C Standard",
        category = TuningCategory.DOWNTUNED,
        openStringMidi = listOf(36, 41, 46, 51, 55, 60),
        stringLabels = listOf("C", "F", "Bb", "Eb", "G", "c"),
        description = "All strings tuned down two whole steps.",
        genreHint = "Doom, Sludge, Stoner Rock"
    )

    val DADGAD = GuitarTuning(
        id = "dadgad",
        name = "DADGAD (D A D G A D)",
        shortName = "DADGAD",
        category = TuningCategory.OPEN,
        openStringMidi = listOf(38, 45, 50, 55, 57, 62),
        stringLabels = listOf("D", "A", "D", "G", "A", "d"),
        description = "Modal Dsus4 tuning famous for Celtic and acoustic fingerstyle.",
        genreHint = "Celtic, Fingerstyle, Ambient"
    )

    val OPEN_G = GuitarTuning(
        id = "open_g",
        name = "Open G (D G D G B D)",
        shortName = "Open G",
        category = TuningCategory.OPEN,
        openStringMidi = listOf(38, 43, 50, 55, 59, 62),
        stringLabels = listOf("D", "G", "D", "G", "B", "d"),
        description = "Resonant open G major chord when strummed unfretted.",
        genreHint = "Slide Blues, Delta, Classic Rock"
    )

    val OPEN_D = GuitarTuning(
        id = "open_d",
        name = "Open D (D A D F# A D)",
        shortName = "Open D",
        category = TuningCategory.OPEN,
        openStringMidi = listOf(38, 45, 50, 54, 57, 62),
        stringLabels = listOf("D", "A", "D", "F#", "A", "d"),
        description = "Rich D major open tuning favored for fingerpicking and slide.",
        genreHint = "Acoustic, Slide, Folk"
    )

    val OPEN_E = GuitarTuning(
        id = "open_e",
        name = "Open E (E B E G# B E)",
        shortName = "Open E",
        category = TuningCategory.OPEN,
        openStringMidi = listOf(40, 47, 52, 56, 59, 64),
        stringLabels = listOf("E", "B", "E", "G#", "B", "e"),
        description = "Bright open E major tuning.",
        genreHint = "Blues Slide, Southern Rock"
    )

    val OPEN_C = GuitarTuning(
        id = "open_c",
        name = "Open C (C G C G C E)",
        shortName = "Open C",
        category = TuningCategory.OPEN,
        openStringMidi = listOf(36, 43, 48, 55, 60, 64),
        stringLabels = listOf("C", "G", "C", "G", "C", "e"),
        description = "Wide-interval open C major tuning with deep C2 bass.",
        genreHint = "Acoustic Fingerstyle, Progressive"
    )

    val SEVEN_STRING_STANDARD = GuitarTuning(
        id = "seven_standard",
        name = "7-String Standard (B E A D G B E)",
        shortName = "7-Str Std",
        category = TuningCategory.EXTENDED,
        openStringMidi = listOf(35, 40, 45, 50, 55, 59, 64),
        stringLabels = listOf("B", "E", "A", "D", "G", "B", "e"),
        description = "Extended-range 7-string tuning down to B1.",
        genreHint = "Progressive Metal, Jazz"
    )

    val SEVEN_STRING_DROP_A = GuitarTuning(
        id = "seven_drop_a",
        name = "7-String Drop A (A E A D G B E)",
        shortName = "7-Str Drop A",
        category = TuningCategory.EXTENDED,
        openStringMidi = listOf(33, 40, 45, 50, 55, 59, 64),
        stringLabels = listOf("A", "E", "A", "D", "G", "B", "e"),
        description = "7-string tuning with lowest string dropped to A1.",
        genreHint = "Modern Metal, Djent"
    )

    val ALL: List<GuitarTuning> = listOf(
        STANDARD_E,
        DROP_D,
        HALF_STEP_DOWN,
        D_STANDARD,
        DROP_CSHARP,
        DROP_C,
        C_STANDARD,
        DADGAD,
        OPEN_G,
        OPEN_D,
        OPEN_E,
        OPEN_C,
        SEVEN_STRING_STANDARD,
        SEVEN_STRING_DROP_A
    )

    fun findById(id: String): GuitarTuning = ALL.firstOrNull { it.id == id } ?: STANDARD_E

    fun fromSaved(id: String, name: String, midi: List<Int>): GuitarTuning {
        ALL.firstOrNull { it.id == id }?.let { preset ->
            if (preset.openStringMidi == midi || midi.isEmpty()) return preset
        }
        val cleanMidi = if (midi.size in 4..8) midi else STANDARD_E.openStringMidi
        return GuitarTuning(
            id = id.ifBlank { "custom" },
            name = name.ifBlank { "Custom (${cleanMidi.joinToString(" ") { midiToNoteName(it, includeOctave = false) }})" },
            shortName = name.substringBefore(" (").ifBlank { "Custom" },
            category = if (cleanMidi.size >= 7) TuningCategory.EXTENDED else TuningCategory.STANDARD,
            openStringMidi = cleanMidi,
            stringLabels = cleanMidi.map { midiToNoteName(it, includeOctave = false) },
            description = "Custom or saved tuning profile.",
            genreHint = "Custom"
        )
    }

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    fun midiToNoteName(midi: Int, includeOctave: Boolean = true): String {
        val pc = ((midi % 12) + 12) % 12
        val octave = (midi / 12) - 1
        return if (includeOctave) "${NOTE_NAMES[pc]}$octave" else NOTE_NAMES[pc]
    }

    fun midiToHz(midi: Double): Double = 440.0 * 2.0.pow((midi - 69.0) / 12.0)

    fun hzToMidi(hz: Double): Double = 69.0 + 12.0 * kotlin.math.ln(hz / 440.0) / kotlin.math.ln(2.0)
}
