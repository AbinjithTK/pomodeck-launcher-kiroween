package com.ajstudio.pomodecklauncher.domain

import kotlinx.coroutines.flow.MutableStateFlow

/** The seven looks in the new face file. [id] is the value of the `mood` number in ViewModel1. */
enum class FaceMood(val id: Int) { NEUTRAL(0), HAPPY(1), THINKING(2), LISTENING(3), SLEEPY(4), CONCERNED(5), SPOOKY(6) }

object FaceMoods {
    /** Which look to wear. Listening beats thinking, and thinking beats whatever the line itself asked for. */
    fun pick(mood: Mood?, asking: Boolean, listening: Boolean): FaceMood = when {
        listening -> FaceMood.LISTENING
        asking -> FaceMood.THINKING
        else -> when (mood) {
            Mood.HAPPY -> FaceMood.HAPPY
            Mood.SLEEPY -> FaceMood.SLEEPY
            Mood.SPOOKY -> FaceMood.SPOOKY
            Mood.CONCERNED -> FaceMood.CONCERNED
            Mood.CALM, Mood.TALK, null -> FaceMood.NEUTRAL
        }
    }

    /** The old file (pomo.riv) only has four clips, so several looks share one. */
    fun oldClip(m: FaceMood): String = when (m) {
        FaceMood.SLEEPY -> "sleep"
        FaceMood.SPOOKY, FaceMood.CONCERNED -> "wake"
        FaceMood.HAPPY -> "done"
        FaceMood.NEUTRAL, FaceMood.THINKING, FaceMood.LISTENING -> "work"
    }
}

/** Mouth shapes in the new face file: 0 AAH, 1 EEE, 2 FFF, 3 LLL, 4 MMM (rest), 5 OOO, 6 SSS, 7 THH. */
object Visemes {
    const val AAH = 0; const val EEE = 1; const val FFF = 2; const val LLL = 3
    const val MMM = 4; const val OOO = 5; const val SSS = 6; const val THH = 7
    const val REST = MMM

    private fun letter(c: Char): Int? = when (c) {
        'a' -> AAH
        'e', 'i', 'y' -> EEE
        'o', 'u', 'w', 'r', 'q' -> OOO
        'f', 'v' -> FFF
        'l', 'd', 't', 'n' -> LLL
        'm', 'b', 'p' -> MMM
        's', 'z', 'c', 'x', 'j', 'k', 'g', 'h' -> SSS
        else -> null
    }

    /** Mouth shapes for one word, in order. "th" is one THH, repeats are merged. Digits and symbols are skipped. */
    fun forWord(word: String): List<Int> {
        val w = word.lowercase()
        val out = ArrayList<Int>()
        var i = 0
        while (i < w.length) {
            val v = if (w[i] == 't' && i + 1 < w.length && w[i + 1] == 'h') { i++; THH } else letter(w[i])
            if (v != null && out.lastOrNull() != v) out.add(v)
            i++
        }
        return out
    }

    /**
     * The mouth shape for the character at [i] while [text] is being typed out: the shape of that letter,
     * "th" as one THH, and rest for a space or a mark. Called once per revealed character, so the mouth
     * follows the words as they appear.
     */
    fun at(text: String, i: Int): Int {
        if (i !in text.indices) return REST
        val c = text[i].lowercaseChar()
        if (c == 't' && text.getOrNull(i + 1)?.lowercaseChar() == 'h') return THH
        if (c == 'h' && i > 0 && text[i - 1].lowercaseChar() == 't') return THH
        return letter(c) ?: REST
    }

    /** Words in a chunk of text (a TTS range or a streamed transcript piece). */
    fun words(text: String): List<String> = text.split(Regex("[^A-Za-z0-9']+")).filter { it.isNotEmpty() }
}

/**
 * What the face is doing right now, shared by every face on screen (home bubble, search sheet).
 * [mouth] follows the contract: 4 is rest. [talking] is the file's own fallback loop, used only when nothing drives [mouth].
 */
object FaceSignal {
    val mouth = MutableStateFlow(Visemes.REST)
    val talking = MutableStateFlow(false)
    val listening = MutableStateFlow(false)
    /** What Pomo is doing while a Live voice tool runs ("Opening Clock"), or null. Shown in the listening pill. */
    val doing = MutableStateFlow<String?>(null)
    /** The phone's voice is reading a reply: it owns [mouth], so typed text does not drive it. */
    val voiceOn = MutableStateFlow(false)
    /** A reply is being shown. The original face has no mouth, so it only sways gently while this is true. */
    val speaking = MutableStateFlow(false)

    fun reset() { mouth.value = Visemes.REST; talking.value = false }
}
