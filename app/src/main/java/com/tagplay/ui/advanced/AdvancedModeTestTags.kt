package com.tagplay.ui.advanced

enum class AdvancedTab {
    START,
    LIBRARY,
    INSPECTOR,
    SETTINGS,
}

object AdvancedModeTestTags {
    const val TAB_START = "adv_tab_start"
    const val TAB_LIBRARY = "adv_tab_library"
    const val TAB_INSPECTOR = "adv_tab_inspector"
    const val TAB_SETTINGS = "adv_tab_settings"
    const val SWITCH_TO_KIDS_BUTTON = "adv_switch_kids_btn"
    const val ERROR_BANNER = "adv_error_banner"
    const val MINI_CONTROLLER = "adv_mini_controller"
    const val LIBRARY_SEARCH_INPUT = "adv_library_search_input"
    const val RELINK_BANNER = "adv_relink_banner"
    const val TAG_INSPECTOR_CARD = "adv_tag_inspector_card"
    const val TONIE_HELP_CARD = "adv_tonie_help_card"
    const val SETTINGS_RESET_ALL = "adv_settings_reset_all"
    const val SETTINGS_OVERRIDDEN_BADGE = "adv_settings_overridden_badge"

    fun simulatorPreset(id: String): String = "adv_sim_$id"

    fun mappingRow(id: String): String = "adv_mapping_$id"
}
