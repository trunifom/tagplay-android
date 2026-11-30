package com.tagplay.ui.simple

object SimpleModeTestTags {
    const val PLAY_PAUSE_BUTTON = "kids_play_pause_button"
    const val PREV_BUTTON = "kids_prev_button"
    const val NEXT_BUTTON = "kids_next_button"
    const val STOP_BUTTON = "kids_stop_button"
    const val UNLOCK_BUTTON = "kids_unlock_button"
    const val LOCKED_BANNER = "kids_locked_buttons_banner"
    const val KIDS_ERROR_CARD = "kids_friendly_error_card"
    const val PARENTAL_DIALOG = "parental_gate_dialog"
    const val PARENTAL_INPUT = "parental_gate_input"
    const val PARENTAL_SUBMIT = "parental_gate_submit"
    const val PARENTAL_ERROR = "parental_gate_error"
    const val SLEEP_MOON = "kids_sleep_moon"
    const val NFC_PULSE_BADGE = "kids_nfc_pulse_badge"

    fun quickTile(id: String): String = "kids_tile_$id"
}
