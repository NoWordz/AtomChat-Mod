package com.atom.chat.ui;

import com.atom.lib.design.atomchat.UiTokens;

/** Host layout limits in the same drawing units as the existing component tokens. */
public final class LayoutTokens {
    private static final float TOAST_MAX_LOGICAL=560, SETTINGS_TILE_MAX_LOGICAL=200;
    private static final float JUMP_SIZE_LOGICAL=38, JUMP_EDGE_INSET_LOGICAL=12;
    private static final float CHIP_COMPACT_SLOT_LOGICAL=64, CHIP_COMPACT_INSET_LOGICAL=3, CHIP_COMPACT_FONT_LOGICAL=10;
    private static final float CHIP_LABEL_PADDING_LOGICAL=10;
    public static final float TOAST_MAX_WIDTH = UiTokens.s(TOAST_MAX_LOGICAL);
    public static final float SETTINGS_TILE_MAX = UiTokens.s(SETTINGS_TILE_MAX_LOGICAL);
    public static final float JUMP_SIZE = UiTokens.s(JUMP_SIZE_LOGICAL);
    public static final float JUMP_EDGE_INSET = UiTokens.s(JUMP_EDGE_INSET_LOGICAL);
    public static final float CHIP_COMPACT_SLOT = UiTokens.s(CHIP_COMPACT_SLOT_LOGICAL);
    public static final float CHIP_COMPACT_INSET = UiTokens.s(CHIP_COMPACT_INSET_LOGICAL);
    public static final float CHIP_COMPACT_FONT = UiTokens.s(CHIP_COMPACT_FONT_LOGICAL);
    public static final float CHIP_LABEL_PADDING = UiTokens.s(CHIP_LABEL_PADDING_LOGICAL);
    // HUD units follow Minecraft's GUI scale and deliberately bypass the panel's scale.
    public static final float HUD_ICON_GUI=13, HUD_FONT_GUI=8, HUD_MARGIN_GUI=6;
    public static final float HUD_MESSAGE_GAP_GUI = 6F;
    public static final float HUD_GAP_GUI=3.2F, HUD_SLIDE_GUI=16, HUD_SHADOW_PAD_GUI=8;
    public static final float HUD_SHADOW_BLUR_GUI=1.5F, HUD_SHADOW_DROP_GUI=.8F;
    public static final int HUD_SHADOW_COLOR=0xB3000000;
    private static final float BANNER_JUMP_MIN_ROOM_LOGICAL = 48;
    private static final float BANNER_JUMP_ICON_LOGICAL = 13;
    private static final float BANNER_JUMP_INSET_LOGICAL = 7;
    private static final float BANNER_JUMP_LANE_LOGICAL = 20;
    private static final float SHELL_KEY_PROJECTION_LOGICAL = 2.5F;
    private static final float SHELL_VOLUME_H_LOGICAL = 19F;
    private static final float SHELL_VOLUME_GAP_LOGICAL = 5F;
    private static final float SHELL_POWER_H_LOGICAL = 26F;
    private static final float FORM_FIELD_RING_LOGICAL = 1.5F;
    private static final float AUTH_FORM_WIDTH_LOGICAL = 300;
    private static final float AUTH_FORM_HEIGHT_LOGICAL = 240;
    private static final float AUTH_FORM_PADDING_LOGICAL = 16;
    private static final float AUTH_FORM_SAFE_W_LOGICAL = 328;
    private static final float AUTH_FORM_SAFE_H_LOGICAL = 264;
    private static final float AUTH_USER_FIELD_TOP_LOGICAL = 70;
    private static final float AUTH_PASSWORD_FIELD_TOP_LOGICAL = 129;
    private static final float AUTH_CARET_GAP_LOGICAL = 2;

    public static final float BANNER_JUMP_MIN_ROOM = UiTokens.s(BANNER_JUMP_MIN_ROOM_LOGICAL);
    public static final float BANNER_JUMP_ICON = UiTokens.s(BANNER_JUMP_ICON_LOGICAL);
    public static final float BANNER_JUMP_INSET = UiTokens.s(BANNER_JUMP_INSET_LOGICAL);
    public static final float BANNER_JUMP_LANE = UiTokens.s(BANNER_JUMP_LANE_LOGICAL);
    public static final float SHELL_KEY_PROJECTION = UiTokens.s(SHELL_KEY_PROJECTION_LOGICAL);
    public static final float SHELL_VOLUME_H = UiTokens.s(SHELL_VOLUME_H_LOGICAL);
    public static final float SHELL_VOLUME_GAP = UiTokens.s(SHELL_VOLUME_GAP_LOGICAL);
    public static final float SHELL_POWER_H = UiTokens.s(SHELL_POWER_H_LOGICAL);
    public static final float FORM_FIELD_RING = UiTokens.s(FORM_FIELD_RING_LOGICAL);
    public static final float AUTH_FORM_WIDTH = UiTokens.s(AUTH_FORM_WIDTH_LOGICAL);
    public static final float AUTH_FORM_HEIGHT = UiTokens.s(AUTH_FORM_HEIGHT_LOGICAL);
    public static final float AUTH_FORM_PADDING = UiTokens.s(AUTH_FORM_PADDING_LOGICAL);
    public static final float AUTH_FORM_SAFE_W = UiTokens.s(AUTH_FORM_SAFE_W_LOGICAL);
    public static final float AUTH_FORM_SAFE_H = UiTokens.s(AUTH_FORM_SAFE_H_LOGICAL);
    public static final float AUTH_USER_FIELD_TOP = UiTokens.s(AUTH_USER_FIELD_TOP_LOGICAL);
    public static final float AUTH_PASSWORD_FIELD_TOP = UiTokens.s(AUTH_PASSWORD_FIELD_TOP_LOGICAL);
    public static final float AUTH_CARET_GAP = UiTokens.s(AUTH_CARET_GAP_LOGICAL);
    private LayoutTokens() { }
}
