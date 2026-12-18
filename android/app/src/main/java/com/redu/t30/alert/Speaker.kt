package com.redu.t30.alert

/** Minimal voice-output abstraction so [AlertEngine] stays JVM-testable. */
fun interface Speaker {
    fun speak(text: String)
}