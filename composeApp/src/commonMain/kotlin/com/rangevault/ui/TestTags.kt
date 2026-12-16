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
    const val TOP_THEME_BTN = "rv_top_theme_btn"
    const val FAB_LOG_SESSION = "rv_fab_log_session"
    const val NAV_DASHBOARD = "rv_nav_dashboard"
    const val NAV_ANALYTICS = "rv_nav_analytics"
    const val NAV_RANGES = "rv_nav_ranges"
    const val NAV_FIREARMS = "rv_nav_firearms"
    const val NAV_DATA = "rv_nav_data"

    // Dashboard
    const val DASH_DRY_FIRE_TIMER_BTN = "rv_dash_dry_fire_timer_btn"

    // Firearms
    const val FIREARM_ADD_BTN = "rv_firearm_add_btn"
    const val FIREARM_NICKNAME_INPUT = "rv_firearm_nickname_input"
    const val FIREARM_CALIBER_INPUT = "rv_firearm_caliber_input"
    const val FIREARM_BORROWED_SWITCH = "rv_firearm_borrowed_switch"
    const val FIREARM_SAVE_BTN = "rv_firearm_save_btn"
    const val FIREARM_CANCEL_BTN = "rv_firearm_cancel_btn"

    // Ranges
    const val RANGE_ADD_BTN = "rv_range_add_btn"
    const val RANGE_NAME_INPUT = "rv_range_name_input"
    const val RANGE_NOTES_INPUT = "rv_range_notes_input"
    const val RANGE_SAVE_BTN = "rv_range_save_btn"
    const val RANGE_CANCEL_BTN = "rv_range_cancel_btn"

    // Session Logger
    const val SESSION_CLOSE_BTN = "rv_session_close_btn"
    const val SESSION_SAVE_BTN = "rv_session_save_btn"
    const val SESSION_TYPE_LIVE_FIRE = "rv_session_type_live_fire"
    const val SESSION_TYPE_DRY_FIRE = "rv_session_type_dry_fire"
    const val SESSION_TYPE_CLASS = "rv_session_type_class"
    const val SESSION_TYPE_MATCH = "rv_session_type_match"
    const val SESSION_DATE_INPUT = "rv_session_date_input"
    const val SESSION_DURATION_INPUT = "rv_session_duration_input"
    const val SESSION_NOTES_INPUT = "rv_session_notes_input"
    const val SESSION_DRY_FIRE_TIMER_BTN = "rv_session_dry_fire_timer_btn"
    const val SESSION_UNSAVED_SAVE_BTN = "rv_session_unsaved_save_btn"
    const val SESSION_UNSAVED_DISCARD_BTN = "rv_session_unsaved_discard_btn"
    const val SESSION_UNSAVED_KEEP_BTN = "rv_session_unsaved_keep_btn"

    // Dry-Fire Par Timer
    const val DRY_FIRE_CLOSE_BTN = "rv_dry_fire_close_btn"
    const val DRY_FIRE_START_BTN = "rv_dry_fire_start_btn"
    const val DRY_FIRE_STOP_REP_BTN = "rv_dry_fire_stop_rep_btn"
    const val DRY_FIRE_END_BTN = "rv_dry_fire_end_btn"
    const val DRY_FIRE_MIC_SWITCH = "rv_dry_fire_mic_switch"
    const val DRY_FIRE_SAFETY_CONFIRM_BTN = "rv_dry_fire_safety_confirm_btn"
    const val DRY_FIRE_SAFETY_CANCEL_BTN = "rv_dry_fire_safety_cancel_btn"
    const val DRY_FIRE_SAVE_SESSION_BTN = "rv_dry_fire_save_session_btn"

    // Language & Handedness Selectors
    const val LANG_AUTO = "rv_lang_auto"
    const val LANG_EN = "rv_lang_en"
    const val LANG_ES = "rv_lang_es"
    const val HAND_RIGHT = "rv_hand_right"
    const val HAND_LEFT = "rv_hand_left"

    // Data / Account / Privacy
    const val DATA_PRIVACY_BTN = "rv_data_privacy_btn"
    const val DATA_SUPPORT_BTN = "rv_data_support_btn"
    const val DATA_DELETE_ACCOUNT_BTN = "rv_data_delete_account_btn"
    const val DELETE_CONFIRM_CHECKBOX = "rv_delete_confirm_checkbox"
    const val DELETE_CONFIRM_INPUT = "rv_delete_confirm_input"
    const val DELETE_CONFIRM_BTN = "rv_delete_confirm_btn"
    const val DELETE_CANCEL_BTN = "rv_delete_cancel_btn"
}
