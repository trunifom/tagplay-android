package com.tagplay.ui.advanced

/**
 * Navigation tabs available in the Advanced / Pro Mode interface.
 */
enum class AdvancedTab {
    START,
    LIBRARY,
    INSPECTOR,
    SETTINGS,
}

/**
 * Stable semantic test tags used by Compose UI tests across Advanced Mode screens and dialogs.
 */
object AdvancedModeTestTags {
    const val TAB_START = "adv_tab_start"
    const val TAB_LIBRARY = "adv_tab_library"
    const val TAB_INSPECTOR = "adv_tab_inspector"
    const val TAB_SETTINGS = "adv_tab_settings"
    const val SWITCH_TO_KIDS_BUTTON = "adv_switch_kids_btn"
    const val ERROR_BANNER = "adv_error_banner"
    const val MINI_CONTROLLER = "adv_mini_controller"
    const val OPEN_PLAYER = "adv_open_player"
    const val LIBRARY_SEARCH_INPUT = "adv_library_search_input"
    const val LIBRARY_LIST = "adv_library_list"
    const val INSPECTOR_LIST = "adv_inspector_list"
    const val RELINK_BANNER = "adv_relink_banner"
    const val TAG_INSPECTOR_CARD = "adv_tag_inspector_card"
    const val TONIE_HELP_CARD = "adv_tonie_help_card"
    const val SETTINGS_RESET_ALL = "adv_settings_reset_all"
    const val SETTINGS_OVERRIDDEN_BADGE = "adv_settings_overridden_badge"
    const val SETTINGS_SET_PIN_BUTTON = "adv_settings_set_pin_btn"
    const val SETTINGS_PIN_DIALOG = "adv_settings_pin_dialog"
    const val SETTINGS_PIN_INPUT = "adv_settings_pin_input"
    const val SETTINGS_PIN_SAVE = "adv_settings_pin_save"
    const val SETTINGS_LIST = "adv_settings_list"
    const val ADD_MAPPING_BUTTON = "adv_add_mapping_btn"
    const val ASSIGN_DIALOG = "adv_assign_dialog"
    const val ASSIGN_TAG_KEY_INPUT = "adv_assign_tag_key_input"
    const val ASSIGN_LABEL_INPUT = "adv_assign_label_input"
    const val ASSIGN_YOUTUBE_URL_INPUT = "adv_assign_youtube_url_input"
    const val ASSIGN_FETCH_OEMBED_BUTTON = "adv_assign_fetch_oembed_btn"
    const val ASSIGN_WEBHOOK_URL_INPUT = "adv_assign_webhook_url_input"
    const val ASSIGN_OEMBED_HINT = "adv_assign_oembed_hint"
    const val ASSIGN_ERROR_TEXT = "adv_assign_error_text"
    const val ASSIGN_SAVE_BUTTON = "adv_assign_save_btn"
    const val RELINK_DIALOG = "adv_relink_dialog"
    const val DIAG_VIEW_BUTTON = "adv_diag_view_btn"
    const val DIAG_DIALOG = "adv_diag_dialog"
    const val DIAG_CLEAR_BUTTON = "adv_diag_clear_btn"
    const val DIAG_EXPORT_BUTTON = "adv_diag_export_btn"
    const val QUICK_STATS_ROW = "adv_quick_stats_row"

    fun simulatorPreset(id: String): String = "adv_sim_$id"

    fun mappingRow(id: String): String = "adv_mapping_$id"

    const val INSPECTOR_ASSIGN_BUTTON = "adv_inspector_assign_btn"

    fun editMappingButton(id: String): String = "adv_edit_mapping_$id"

    fun toggleMappingSwitch(id: String): String = "adv_toggle_mapping_$id"

    fun librarySortChip(sortKey: String): String = "adv_lib_sort_$sortKey"

    fun historyEntry(id: Long): String = "adv_history_$id"

    fun relinkCandidatesButton(id: String): String = "adv_relink_candidates_$id"

    fun relinkCandidateRow(index: Int): String = "adv_relink_cand_row_$index"

    fun relinkCandidateSelect(index: Int): String = "adv_relink_cand_select_$index"

    fun diagFilterChip(levelKey: String): String = "adv_diag_filter_$levelKey"

    fun assignTypeChip(typeName: String): String = "adv_assign_type_$typeName"

    fun assignAccentChip(colorKey: String): String = "adv_assign_accent_$colorKey"

    fun settingResetButton(dotPath: String): String = "adv_setting_reset_$dotPath"

    fun settingChip(
        dotPath: String,
        optionKey: String,
    ): String = "adv_chip_${dotPath}_$optionKey"
}
