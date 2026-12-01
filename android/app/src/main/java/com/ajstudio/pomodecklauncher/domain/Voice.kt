package com.ajstudio.pomodecklauncher.domain

/** Speaking replies aloud is off until the person turns it on, and is kept in the phone's own meta table. Live voice is never saved: it is off at every start. */
object VoiceSwitch {
    const val KEY_SPEAK = "voice.speak"
    fun speakOn(meta: (String) -> String?) = meta(KEY_SPEAK) == "1"
}

/** What the Live voice is told. Pomo's persona and nothing else: no usage, no memories, no goal. */
object LivePrompt {
    const val SUFFIX = "\nYou are talking out loud now. Keep each answer to one or two short spoken sentences.\n"
    val TEXT: String = Persona.TEXT + SUFFIX
}

/** Words for the switches and for what can go wrong. Plain, no product names. */
object VoiceCopy {
    const val SPEAK_TITLE = "Speak replies"
    const val SPEAK_ON = "Pomo reads its replies aloud with this phone's own voice. Everything stays on the phone."
    const val SPEAK_OFF = "Off. Pomo is silent. Turning it on uses this phone's own voice and nothing leaves the phone."

    const val LIVE_TITLE = "Live voice"
    const val LIVE_ON = "You are talking with Pomo. Your voice goes to the cloud while this is on. Pomo is told only who it is, never your usage, notes or goal."
    const val LIVE_OFF = "Off. Turning it on asks for the microphone, and your voice goes to the cloud while you talk. Pomo is told only who it is, never your usage, notes or goal."
    const val LIVE_NEEDS_MIC = "I can only listen if the microphone is allowed. You can change that in the phone's app settings."
    const val LIVE_CANT = "I can't start the live voice right now. The typed ask box still works."
    const val LIVE_DENIED = "The cloud turned this copy of the app away, so live voice can't start. Chat has the same problem until that is fixed."
    const val LIVE_OFFLINE = "I can't reach the internet, so live voice can't start."
    const val LIVE_NOT_SET_UP = "Live voice isn't switched on in this copy yet."

    const val CHECKINS_TITLE = "Quiet check-ins"
    const val CHECKINS_LINE = "A few times a day Pomo looks at your usage on this phone and may leave one line for when you open home. Nothing is written or sent while you are away. When you open home, an AI model on this phone words the line from your real usage. A phone without one shows plain facts. No cloud, and no notification unless you turned those on."
    const val CHECKINS_OFF = "Off. Pomo will not look in on its own."
    const val CHECKINS_NEEDS_ACCESS = "Needs screen time access. Without it check-ins do nothing."
    const val CHIP_LINE = "The small chip on an answer shows where it really came from: on phone or cloud."
}
