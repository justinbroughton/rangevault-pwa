package com.rangevault.ui

import androidx.compose.ui.Modifier

/**
 * Enables Android UiAutomator / Appium `resource-id` exposure for all descendant `Modifier.testTag(...)`
 * nodes. On iOS, Compose Multiplatform exposes `Modifier.testTag(...)` as `accessibilityIdentifier`
 * automatically; on Web/Desktop this is a no-op.
 */
expect fun Modifier.enableTestTagsAsResourceId(): Modifier

/**
 * Stable cross-platform UI automation identifiers shared by Compose screens and `:e2eAppium` tests.
 * Keeping these independent of visible labels guarantees Appium tests work identically in English and Spanish.
 */
object TestTags {
    // Auth Screen
    const val AUTH_GOOGLE_BTN = "rv_auth_google_btn"
    const val AUTH_APPLE_BTN = "rv_auth_apple_btn"
    const val AUTH_DEMO_BTN = "rv_auth_demo_btn"
    const val AUTH_PRIVACY_BTN = "rv_auth_privacy_btn"
    const val AUTH_SUPPORT_BTN = "rv_auth_support_btn"

    // App Shell & Navigation
    const val TOP_SIGN_OUT_BTN = "rv_top_sign_out_btn"
    const val SIGN_OUT_CONFIRM_BTN = "rv_sign_out_confirm_btn"
    const val SIGN_OUT_CANCEL_BTN = "rv_sign_out_cancel_btn"
    const val TOP_THEME_BTN = "rv_top_theme_btn"
    const val FAB_LOG_SESSION = "rv_fab_log_session"
    const val NAV_DASHBOARD = "rv_nav_dashboard"
    const val NAV_LOG = "rv_nav_log"
    const val NAV_ANALYTICS = "rv_nav_analytics"
    const val NAV_RANGES = "rv_nav_ranges"
    const val NAV_FIREARMS = "rv_nav_firearms"
    const val NAV_DATA = "rv_nav_data"
    const val SETTINGS_CLOSE_BTN = "rv_settings_close_btn"

    // Dashboard & Session Detail
    const val DASH_DRY_FIRE_TIMER_BTN = "rv_dash_dry_fire_timer_btn"
    const val DASH_SEE_ALL_SESSIONS_BTN = "rv_dash_see_all_sessions_btn"
    const val DASH_IMPORT_CSV_BTN = "rv_dash_import_csv_btn"
    const val DASH_SESSIONS_HEADER = "rv_dash_sessions_header"
    const val DASH_YEAR_ALL = "rv_dash_year_all"
    const val DASH_SEARCH_INPUT = "rv_dash_search_input"
    const val DASH_SEARCH_CLEAR_BTN = "rv_dash_search_clear_btn"
    const val DASH_FILTER_SUMMARY = "rv_dash_filter_summary"
    const val DASH_LOAD_MORE_BTN = "rv_dash_load_more_btn"
    const val DASH_SHOW_ALL_BTN = "rv_dash_show_all_btn"
    const val DASH_LOAD_FULL_HISTORY_BTN = "rv_dash_load_full_history_btn"
    const val SESSION_DETAIL_EDIT_BTN = "rv_session_detail_edit_btn"
    const val SESSION_DETAIL_DELETE_BTN = "rv_session_detail_delete_btn"
    const val SESSION_DETAIL_CLOSE_BTN = "rv_session_detail_close_btn"

    fun dashYearChip(year: Int): String = "rv_dash_year_$year"
    fun dashMonthHeader(monthKey: String): String = "rv_dash_month_$monthKey"

    // Analytics
    const val ANALYTICS_HEADER = "rv_analytics_header"
    const val ANALYTICS_MODE_TARGETS = "rv_analytics_mode_targets"
    const val ANALYTICS_MODE_DRY_FIRE = "rv_analytics_mode_dry_fire"
    const val ANALYTICS_METRIC_MOA = "rv_analytics_metric_moa"
    const val ANALYTICS_METRIC_INCHES = "rv_analytics_metric_inches"
    const val ANALYTICS_METRIC_SCORE = "rv_analytics_metric_score"
    const val ANALYTICS_KPI_STRIP = "rv_analytics_kpi_strip"
    const val ANALYTICS_POI_CARD = "rv_analytics_poi_card"
    const val ANALYTICS_BUCKET_TOGGLE = "rv_analytics_bucket_toggle"
    const val ANALYTICS_LOAD_MORE_BTN = "rv_analytics_load_more_btn"
    const val ANALYTICS_LOAD_FULL_HISTORY_BTN = "rv_analytics_load_full_history_btn"
    const val ANALYTICS_DRY_FIRE_KPI_STRIP = "rv_analytics_dry_fire_kpi_strip"
    const val ANALYTICS_DRY_FIRE_CHART = "rv_analytics_dry_fire_chart"
    const val ANALYTICS_DRY_FIRE_BUCKET_TOGGLE = "rv_analytics_dry_fire_bucket_toggle"
    const val ANALYTICS_DRY_FIRE_LOAD_MORE_BTN = "rv_analytics_dry_fire_load_more_btn"
    const val ANALYTICS_DRY_FIRE_FIRST_STRING_CARD = "rv_analytics_df_first_string_card"
    const val ANALYTICS_DRY_FIRE_EXPANDED_REPS = "rv_analytics_df_expanded_reps"

    fun analyticsYearChip(year: Int): String = "rv_analytics_year_$year"
    fun analyticsDryFireDrillChip(drillName: String): String =
        "rv_analytics_df_drill_${drillName.filter { it.isLetterOrDigit() }.take(28)}"

    // Snackbar / Undo Toast
    const val SNACKBAR_MESSAGE = "rv_snackbar_message"
    const val SNACKBAR_ACTION_BTN = "rv_snackbar_action_btn"

    // Firearms
    const val FIREARM_ADD_BTN = "rv_firearm_add_btn"
    const val FIREARM_NICKNAME_INPUT = "rv_firearm_nickname_input"
    const val FIREARM_CALIBER_INPUT = "rv_firearm_caliber_input"
    const val FIREARM_BORROWED_SWITCH = "rv_firearm_borrowed_switch"
    const val FIREARM_DEFAULT_SWITCH = "rv_firearm_default_switch"
    const val FIREARM_SAVE_BTN = "rv_firearm_save_btn"
    const val FIREARM_CANCEL_BTN = "rv_firearm_cancel_btn"
    const val FIREARM_MAINT_RECORD_BTN = "rv_firearm_maint_record_btn"
    const val FIREARM_MAINT_PRODUCTS_INPUT = "rv_firearm_maint_products_input"
    const val FIREARM_MAINT_NOTES_INPUT = "rv_firearm_maint_notes_input"
    const val FIREARM_MAINT_DATE_BTN = "rv_firearm_maint_date_btn"
    const val FIREARM_MAINT_CANCEL_BTN = "rv_firearm_maint_cancel_btn"
    const val FIREARM_MAINT_DONE_BTN = "rv_firearm_maint_done_btn"
    const val FIREARM_MAINT_DELETE_CONFIRM_BTN = "rv_firearm_maint_delete_confirm_btn"
    const val FIREARM_MAINT_DUP_EDIT_BTN = "rv_firearm_maint_dup_edit_btn"
    const val FIREARM_MAINT_DUP_ADD_ANYWAY_BTN = "rv_firearm_maint_dup_add_anyway_btn"

    fun firearmMaintEditButton(index: Int): String = "rv_firearm_maint_edit_$index"
    fun firearmMaintDeleteButton(index: Int): String = "rv_firearm_maint_delete_$index"

    fun firearmMaintButton(firearmName: String): String =
        "rv_firearm_maint_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    fun firearmSetDefaultButton(firearmName: String): String =
        "rv_firearm_default_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    fun firearmTypeBadge(firearmName: String): String =
        "rv_firearm_type_badge_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    // Ranges
    const val RANGE_ADD_BTN = "rv_range_add_btn"
    const val RANGE_NAME_INPUT = "rv_range_name_input"
    const val RANGE_NOTES_INPUT = "rv_range_notes_input"
    const val RANGE_FEE_INPUT = "rv_range_fee_input"
    const val RANGE_SAVE_BTN = "rv_range_save_btn"
    const val RANGE_CANCEL_BTN = "rv_range_cancel_btn"

    // Session Logger
    const val SESSION_CLOSE_BTN = "rv_session_close_btn"
    const val SESSION_SAVE_BTN = "rv_session_save_btn"
    const val SESSION_DELETE_BTN = "rv_session_delete_btn"
    const val SESSION_TYPE_LIVE_FIRE = "rv_session_type_live_fire"
    const val SESSION_TYPE_DRY_FIRE = "rv_session_type_dry_fire"
    const val SESSION_TYPE_CLASS = "rv_session_type_class"
    const val SESSION_TYPE_MATCH = "rv_session_type_match"
    const val SESSION_DATE_INPUT = "rv_session_date_input"
    const val SESSION_DURATION_INPUT = "rv_session_duration_input"
    const val SESSION_ROUNDS_INPUT = "rv_session_rounds_input"
    const val SESSION_ROUNDS_CHIP_50 = "rv_session_rounds_chip_50"
    const val SESSION_ATTACH_PHOTO_BTN = "rv_session_attach_photo_btn"
    const val SESSION_PASTE_PHOTO_BTN = "rv_session_paste_photo_btn"
    const val SESSION_NOTES_INPUT = "rv_session_notes_input"
    const val SESSION_RANGE_FEE_INPUT = "rv_session_range_fee_input"
    const val SESSION_DRY_FIRE_TIMER_BTN = "rv_session_dry_fire_timer_btn"
    const val SESSION_UNSAVED_SAVE_BTN = "rv_session_unsaved_save_btn"
    const val SESSION_UNSAVED_DISCARD_BTN = "rv_session_unsaved_discard_btn"
    const val SESSION_UNSAVED_KEEP_BTN = "rv_session_unsaved_keep_btn"
    const val SESSION_FIREARMS_HEADER = "rv_session_firearms_header"
    const val SESSION_ADD_FIREARM_BTN = "rv_session_add_firearm_btn"
    const val SESSION_ADD_RENTED_FIREARM_BTN = "rv_session_add_rented_firearm_btn"
    const val SESSION_ADD_OWNED_FIREARM_BTN = "rv_session_add_owned_firearm_btn"

    fun sessionAddFirearmOption(firearmName: String): String =
        "rv_session_add_firearm_opt_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    fun sessionEntrySwitchBtn(firearmName: String): String =
        "rv_session_entry_switch_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    fun sessionEntrySwitchOption(firearmName: String): String =
        "rv_session_entry_switch_opt_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    // Target Analyzer Dialog
    const val TARGET_CLOSE_BTN = "rv_target_close_btn"
    const val TARGET_SAVE_BTN = "rv_target_save_btn"
    const val TARGET_CANVAS = "rv_target_canvas"
    const val TARGET_MODE_MARK = "rv_target_mode_mark"
    const val TARGET_MODE_RING = "rv_target_mode_ring"
    const val TARGET_MODE_RULER = "rv_target_mode_ruler"
    const val TARGET_REDETECT_BTN = "rv_target_redetect_btn"
    const val TARGET_RULER_DONE_BTN = "rv_target_ruler_done_btn"
    const val TARGET_PRESET_BTN = "rv_target_preset_btn"
    const val TARGET_DISTANCE_INPUT = "rv_target_distance_input"

    // Dry-Fire Par Timer
    const val DRY_FIRE_CLOSE_BTN = "rv_dry_fire_close_btn"
    const val DRY_FIRE_START_BTN = "rv_dry_fire_start_btn"
    const val DRY_FIRE_STOP_REP_BTN = "rv_dry_fire_stop_rep_btn"
    const val DRY_FIRE_SKIP_REST_BTN = "rv_dry_fire_skip_rest_btn"
    const val DRY_FIRE_END_BTN = "rv_dry_fire_end_btn"
    const val DRY_FIRE_MIC_SWITCH = "rv_dry_fire_mic_switch"
    const val DRY_FIRE_MODE_MIC_CLICK = "rv_dry_fire_mode_mic_click"
    const val DRY_FIRE_MIC_TUNING_TOGGLE = "rv_dry_fire_mic_tuning_toggle"
    const val DRY_FIRE_FIREARM_SELECTOR = "rv_dry_fire_firearm_selector"
    const val DRY_FIRE_MODE_STANDARD = "rv_dry_fire_mode_standard"
    const val DRY_FIRE_MODE_QUIET = "rv_dry_fire_mode_quiet"
    const val DRY_FIRE_MODE_AUTO_LABEL = "rv_dry_fire_mode_auto_label"
    const val DRY_FIRE_LOCKOUT_CHIP_25 = "rv_dry_fire_lockout_25"
    const val DRY_FIRE_LOCKOUT_CHIP_35 = "rv_dry_fire_lockout_35"
    const val DRY_FIRE_LOCKOUT_CHIP_45 = "rv_dry_fire_lockout_45"
    const val DRY_FIRE_LOCKOUT_CHIP_60 = "rv_dry_fire_lockout_60"
    const val DRY_FIRE_LOCKOUT_CHIP_80 = "rv_dry_fire_lockout_80"
    const val DRY_FIRE_SAFETY_BANNER = "rv_dry_fire_safety_banner"
    const val DRY_FIRE_DIAGNOSTIC_TEXT = "rv_dry_fire_diagnostic_text"
    const val DRY_FIRE_REPORT_BTN = "rv_dry_fire_report_btn"
    const val DRY_FIRE_REPORT_START_GUIDED_BTN = "rv_dry_fire_report_start_guided_btn"
    const val DRY_FIRE_REPORT_BEGIN_STEP_BTN = "rv_dry_fire_report_begin_step_btn"
    const val DRY_FIRE_REPORT_SKIP_HOLSTER_BTN = "rv_dry_fire_report_skip_holster_btn"
    const val DRY_FIRE_REPORT_SKIP_SAFETY_BTN = "rv_dry_fire_report_skip_safety_btn"
    const val DRY_FIRE_REPORT_SEND_BTN = "rv_dry_fire_report_send_btn"
    const val DRY_FIRE_DETECTOR_MODE_ROW = "rv_dry_fire_detector_mode_row"
    const val DRY_FIRE_SAFETY_CONFIRM_BTN = "rv_dry_fire_safety_confirm_btn"
    const val DRY_FIRE_SAFETY_CANCEL_BTN = "rv_dry_fire_safety_cancel_btn"
    const val DRY_FIRE_SAVE_STRING_BTN = "rv_dry_fire_save_string_btn"
    const val DRY_FIRE_DISCARD_STRING_BTN = "rv_dry_fire_discard_string_btn"
    const val DRY_FIRE_SAVED_STRINGS_CARD = "rv_dry_fire_saved_strings_card"
    const val DRY_FIRE_SAVE_SESSION_BTN = "rv_dry_fire_save_session_btn"
    const val DRY_FIRE_CLOSE_SAVE_BTN = "rv_dry_fire_close_save_btn"
    const val DRY_FIRE_CLOSE_DISCARD_BTN = "rv_dry_fire_close_discard_btn"
    const val DRY_FIRE_CLOSE_STAY_BTN = "rv_dry_fire_close_stay_btn"

    fun dryFireFirearmOption(firearmName: String): String =
        "rv_dry_fire_firearm_opt_${firearmName.filter { it.isLetterOrDigit() }.take(32)}"

    fun dryFireRepChip(index: Int): String = "rv_dry_fire_rep_chip_$index"
    fun dryFireSavedStringRemove(index: Int): String = "rv_dry_fire_saved_remove_$index"
    fun dryFireDrillPreset(index: Int): String = "rv_dry_fire_preset_$index"

    // Language Override (Dev Tools), Units & Handedness Selectors
    const val DEV_LANGUAGE_DROPDOWN = "rv_dev_lang_dropdown"
    fun devLanguageOption(code: String): String = "rv_dev_lang_$code"
    const val UNITS_AUTO = "rv_units_auto"
    const val UNITS_IMPERIAL = "rv_units_imperial"
    const val UNITS_METRIC = "rv_units_metric"
    const val HAND_RIGHT = "rv_hand_right"
    const val HAND_LEFT = "rv_hand_left"

    // Data / Account / Privacy & Demo Benchmark
    const val DATA_PRIVACY_BTN = "rv_data_privacy_btn"
    const val DATA_SUPPORT_BTN = "rv_data_support_btn"
    const val DATA_DELETE_ACCOUNT_BTN = "rv_data_delete_account_btn"
    const val DELETE_CONFIRM_CHECKBOX = "rv_delete_confirm_checkbox"
    const val DELETE_CONFIRM_INPUT = "rv_delete_confirm_input"
    const val DELETE_CONFIRM_BTN = "rv_delete_confirm_btn"
    const val DELETE_CANCEL_BTN = "rv_delete_cancel_btn"
    const val DATA_SEED_200_SESSIONS_BTN = "rv_data_seed_200_sessions_btn"
    const val DATA_EXIT_SANDBOX_BTN = "rv_data_exit_sandbox_btn"
    const val DATA_PRO_IMPORT_BTN = "rv_data_pro_import_btn"
    const val DATA_CSV_SELECT_BTN = "rv_data_csv_select_btn"
    const val DATA_VIEW_PRO_BTN = "rv_data_view_pro_btn"
    const val DATA_SIMULATE_FREE_SWITCH = "rv_data_simulate_free_switch"

    // RangeVault Pro Paywall & Gating
    const val PAYWALL_DIALOG = "rv_paywall_dialog"
    const val PAYWALL_CLOSE_BTN = "rv_paywall_close_btn"
    const val PAYWALL_PLAN_ANNUAL = "rv_paywall_plan_annual"
    const val PAYWALL_PLAN_MONTHLY = "rv_paywall_plan_monthly"
    const val PAYWALL_PLAN_LIFETIME = "rv_paywall_plan_lifetime"
    const val PAYWALL_PURCHASE_BTN = "rv_paywall_purchase_btn"
    const val PAYWALL_RESTORE_BTN = "rv_paywall_restore_btn"
    const val PAYWALL_PRIVACY_BTN = "rv_paywall_privacy_btn"
    const val PAYWALL_TERMS_BTN = "rv_paywall_terms_btn"
    const val ANALYTICS_PRO_LOCK_CARD = "rv_analytics_pro_lock_card"
    const val ANALYTICS_UNLOCK_PRO_BTN = "rv_analytics_unlock_pro_btn"
    const val RANGES_PRO_AUTOTRACK_BTN = "rv_ranges_pro_autotrack_btn"
    const val SESSION_FREE_TARGETS_BADGE = "rv_session_free_targets_badge"

    // Partner Shop & Preferred Gunsmith Co-Marketing
    const val PARTNER_CODE_INPUT = "rv_partner_code_input"
    const val PARTNER_CODE_APPLY_BTN = "rv_partner_code_apply_btn"
    const val PARTNER_WELCOME_DIALOG = "rv_partner_welcome_dialog"
    const val PARTNER_OPT_IN_SWITCH = "rv_partner_opt_in_switch"
    const val PARTNER_ACTIVATE_BTN = "rv_partner_activate_btn"
    const val PARTNER_CANCEL_BTN = "rv_partner_cancel_btn"
    const val PARTNER_PREFERRED_SHOP_CARD = "rv_partner_preferred_shop_card"
    const val PARTNER_REMOVE_SHOP_BTN = "rv_partner_remove_shop_btn"
    const val MAINT_PREFERRED_SHOP_CARD = "rv_maint_preferred_shop_card"
    const val DASH_MILESTONE_CARD = "rv_dash_milestone_card"
    const val DASH_MILESTONE_LOG_SERVICE_BTN = "rv_dash_milestone_log_service_btn"
    fun dashMilestoneLogServiceBtn(firearmId: String): String = "${DASH_MILESTONE_LOG_SERVICE_BTN}_$firearmId"
    const val DASH_MILESTONE_DISMISS_BTN = "rv_dash_milestone_dismiss_btn"
    const val DATA_DEMO_PARTNER_BTN = "rv_data_demo_partner_btn"

    // Firearm Type & Multi-Firearm Target/Analytics Filters
    fun firearmTypeChip(typeName: String): String = "rv_firearm_type_${typeName.lowercase()}"
    const val FIREARM_MFG_BTN = "rv_firearm_mfg_btn"
    const val FIREARM_MODEL_BTN = "rv_firearm_model_btn"
    fun sessionEntryAttachPhotoBtn(firearmId: String): String = "rv_session_attach_photo_$firearmId"
    fun sessionEntryPastePhotoBtn(firearmId: String): String = "rv_session_paste_photo_$firearmId"
    const val ANALYTICS_TYPE_ALL = "rv_analytics_type_all"
    fun analyticsTypeChip(typeName: String): String = "rv_analytics_type_${typeName.lowercase()}"
    const val ANALYTICS_FIREARM_ALL = "rv_analytics_firearm_all"
    fun analyticsFirearmChip(firearmId: String): String = "rv_analytics_firearm_$firearmId"
    const val ANALYTICS_BY_FIREARM_CARD = "rv_analytics_by_firearm_card"

    // Ammo Inventory Tracker
    const val AMMO_MODE_FIREARMS = "rv_ammo_mode_firearms"
    const val AMMO_MODE_AMMO = "rv_ammo_mode_ammo"
    const val AMMO_ADD_BTN = "rv_ammo_add_btn"
    const val AMMO_SCAN_BTN = "rv_ammo_scan_btn"
    const val AMMO_SCAN_RECEIPT_BTN = "rv_ammo_scan_receipt_btn"
    const val AMMO_PDF_BTN = "rv_ammo_pdf_btn"
    const val AMMO_ADD_MODE_RECEIPT = "rv_ammo_add_mode_receipt"
    const val AMMO_ADD_MODE_BOX = "rv_ammo_add_mode_box"
    const val AMMO_PASTE_TOGGLE_BTN = "rv_ammo_paste_toggle_btn"
    const val AMMO_PASTE_INPUT = "rv_ammo_paste_input"
    const val AMMO_DETECT_BTN = "rv_ammo_detect_btn"
    const val AMMO_PER_BOX_INPUT = "rv_ammo_per_box_input"
    const val AMMO_BOX_MINUS_BTN = "rv_ammo_box_minus_btn"
    const val AMMO_BOX_PLUS_BTN = "rv_ammo_box_plus_btn"
    const val AMMO_BOXES_INPUT = "rv_ammo_boxes_input"
    const val AMMO_PAID_INPUT = "rv_ammo_paid_input"
    const val AMMO_NOTE_INPUT = "rv_ammo_note_input"
    const val AMMO_SAVE_BTN = "rv_ammo_save_btn"
    const val AMMO_CANCEL_BTN = "rv_ammo_cancel_btn"
    const val AMMO_LOW_BANNER_RESTOCK = "rv_ammo_low_banner_restock"
    const val AMMO_HOME_CARD = "rv_ammo_home_card"
    const val AMMO_HOME_RESTOCK_BTN = "rv_ammo_home_restock_btn"
    const val AMMO_HOME_DISMISS_BTN = "rv_ammo_home_dismiss_btn"
    const val AMMO_ROTATION_HOME_CARD = "rv_ammo_rotation_home_card"
    const val AMMO_ROTATION_HOME_DISMISS_BTN = "rv_ammo_rotation_home_dismiss_btn"
    const val AMMO_ALERT_SAVE_BTN = "rv_ammo_alert_save_btn"
    const val AMMO_ALERT_LOW_SWITCH = "rv_ammo_alert_low_switch"
    const val AMMO_ALERT_ROTATION_SWITCH = "rv_ammo_alert_rotation_switch"
    const val AMMO_SESSION_NONE_CHIP = "rv_ammo_session_none_chip"
    const val AMMO_AI_PARSE_BTN = "rv_ammo_ai_parse_btn"
    const val AMMO_AI_PREVIEW_BTN = "rv_ammo_ai_preview_btn"
    const val AMMO_AI_REPORT_BTN = "rv_ammo_ai_report_btn"

    fun ammoReceiptRow(index: Int): String = "rv_ammo_receipt_row_$index"
    fun ammoReceiptEditBtn(index: Int): String = "rv_ammo_receipt_edit_$index"
    fun ammoCaliberChip(cal: String): String = "rv_ammo_cal_${cal.filter { it.isLetterOrDigit() }.lowercase()}"
    fun ammoPackChip(size: Int): String = "rv_ammo_pack_$size"
    fun ammoBucketCard(id: String): String = "rv_ammo_bucket_$id"
    fun ammoBucketMinus50(id: String): String = "rv_ammo_minus50_$id"
    fun ammoBucketAdd(id: String): String = "rv_ammo_add_$id"
    fun ammoBucketAlertsBtn(id: String): String = "rv_ammo_alerts_$id"
    fun ammoBucketHistoryToggle(id: String): String = "rv_ammo_hist_$id"
    fun ammoSessionChip(id: String): String = "rv_ammo_session_$id"
}
