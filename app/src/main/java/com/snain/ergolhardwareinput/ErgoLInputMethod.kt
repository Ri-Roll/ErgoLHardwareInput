package com.snain.ergolhardwareinput

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo

/** Hardware-only IME. No logging, storage, network or text history. */
class ErgoLInputMethod : InputMethodService() {
    private val composer = ErgoLComposer()
    private val consumedKeys = mutableSetOf<Pair<Int, Int>>()
    private val shortcutKeys = mutableMapOf<Pair<Int, Int>, Int>()

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        composer.reset()
        consumedKeys.clear()
        shortcutKeys.clear()
    }

    override fun onFinishInput() {
        composer.reset()
        consumedKeys.clear()
        shortcutKeys.clear()
        super.onFinishInput()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.device?.isVirtual != false) return super.onKeyDown(keyCode, event)
        if (KeyEvent.isModifierKey(keyCode)) return super.onKeyDown(keyCode, event)

        val key = event.deviceId to keyCode
        fun consume(): Boolean {
            consumedKeys.add(key)
            return true
        }

        // Ctrl shortcuts: send the Ergo-L letter of the physical key.
        if (event.isCtrlPressed && !event.isMetaPressed) {
            val letter = fromScanCode(event.scanCode)
                ?.let { ErgoLKeymap.resolve(it, false, false).first }
                ?.singleOrNull()
            if (letter != null && letter in 'a'..'z') {
                val target = KeyEvent.KEYCODE_A + (letter - 'a')
                val connection = currentInputConnection
                if (connection != null) {
                    composer.reset()
                    connection.sendKeyEvent(withKeyCode(event, target))
                    shortcutKeys[key] = target
                    return true
                }
            }
        }

        if (event.isCtrlPressed || event.isMetaPressed || event.isSymPressed ||
            (event.metaState and KeyEvent.META_ALT_LEFT_ON != 0)) {
            composer.reset()
            return super.onKeyDown(keyCode, event)
        }

        if (keyCode == KeyEvent.KEYCODE_DEL && composer.cancel()) return consume()

        val connection = currentInputConnection
        if (connection == null) {
            composer.reset()
            return super.onKeyDown(keyCode, event)
        }

        val altGr = event.metaState and KeyEvent.META_ALT_RIGHT_ON != 0
        // Physical key position, whatever layout Android applies (AZERTY, etc.).
        val physical = fromScanCode(event.scanCode) ?: keyCode
        val base = ErgoLKeymap.resolve(physical, false, false).first
        val alphabetic = base?.singleOrNull()?.isLetter() == true
        val shift = if (!altGr && alphabetic && event.isCapsLockOn)
            !event.isShiftPressed else event.isShiftPressed
        val (value, isDead) = ErgoLKeymap.resolve(physical, shift, altGr)

        if (value == null) {
            composer.reset()
            return super.onKeyDown(keyCode, event)
        }

        // Holding a dead key must not cycle through composition states.
        if (isDead && event.repeatCount > 0) return consume()
        val output = composer.accept(value, isDead)
        if (output != null && !connection.commitText(output, 1)) {
            composer.reset()
            return consume() // Never leak the untranslated QWERTY key on failure.
        }
        return consume()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val target = shortcutKeys.remove(event.deviceId to keyCode)
        if (target != null) {
            currentInputConnection?.sendKeyEvent(withKeyCode(event, target))
            return true
        }
        if (consumedKeys.remove(event.deviceId to keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun withKeyCode(event: KeyEvent, code: Int) = KeyEvent(
        event.downTime, event.eventTime, event.action, code, event.repeatCount,
        event.metaState, event.deviceId, 0, event.flags, event.source)

    /** Linux scan code to the key code of the same position on a US QWERTY board. */
    private fun fromScanCode(scan: Int): Int? = when (scan) {
        in 2..10 -> KeyEvent.KEYCODE_1 + (scan - 2)
        11 -> KeyEvent.KEYCODE_0
        12 -> KeyEvent.KEYCODE_MINUS
        13 -> KeyEvent.KEYCODE_EQUALS
        in 16..27 -> ROW_TOP[scan - 16]
        in 30..41 -> ROW_HOME[scan - 30]
        43 -> KeyEvent.KEYCODE_BACKSLASH
        in 44..53 -> ROW_BOTTOM[scan - 44]
        57 -> KeyEvent.KEYCODE_SPACE
        else -> null
    }

    private companion object {
        val ROW_TOP = intArrayOf(
            KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_U,
            KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET)
        val ROW_HOME = intArrayOf(
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_J,
            KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L, KeyEvent.KEYCODE_SEMICOLON, KeyEvent.KEYCODE_APOSTROPHE, KeyEvent.KEYCODE_GRAVE)
        val ROW_BOTTOM = intArrayOf(
            KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_M,
            KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_SLASH)
    }
}
