package id.hozinking.ytplayer;

/**
 * Token desain Player Video dalam satu tempat: warna, radius, tipografi,
 * dan jarak. Identitas visual tetap gelap dengan satu aksen merah;
 * mengubah tampilan cukup dari sini, bukan berburu angka di MainActivity.
 */
final class DesignTokens {
    private DesignTokens() {}

    // Warna
    static final int BG = 0xFF0F0F0F;
    static final int SURFACE = 0xFF1F1F1F;
    static final int SURFACE_DRAG = 0xFF1A1A1A;
    static final int CHIP = 0xFF272727;
    static final int DIVIDER = 0xFF303030;
    static final int INPUT_BG = 0xFF121212;
    static final int TEXT = 0xFFF1F1F1;
    static final int MUTED = 0xFFAAAAAA;
    static final int RED = 0xFFFF0000;
    static final int ON_RED = 0xFFFFFFFF;
    static final int OVERLAY = 0x99000000;
    static final int BADGE = 0xCC000000;
    static final int TRACK = 0x66FFFFFF;
    static final int BUFFERED = 0x99FFFFFF;
    static final int PROGRESS_BG = 0xFF4D4D4D;
    static final int RIPPLE_LIGHT = 0x33FFFFFF;
    static final int LINK = 0xFF3EA6FF;
    static final int[] AVATAR_PALETTE = {
            0xFF7B1FA2, 0xFF1565C0, 0xFF2E7D32,
            0xFFAD1457, 0xFFEF6C00, 0xFF00838F};

    // Radius (dp)
    static final int RADIUS_SM = 4;
    static final int RADIUS_MD = 10;
    static final int RADIUS_LG = 18;
    static final int RADIUS_XL = 20;
    static final int RADIUS_PILL = 28;
    static final int RADIUS_CIRCLE = 36;

    // Tipografi (sp)
    static final float TEXT_CAPTION = 12f;
    static final float TEXT_BODY = 13f;
    static final float TEXT_BUTTON = 14f;
    static final float TEXT_ROW_TITLE = 15f;
    static final float TEXT_SECTION = 16f;
    static final float TEXT_TITLE = 17f;

    // Jarak dan target sentuh (dp)
    static final int SPACE_XS = 4;
    static final int SPACE_SM = 8;
    static final int SPACE_MD = 12;
    static final int SPACE_LG = 16;
    static final int SPACE_XL = 20;
    static final int TOUCH_MIN = 44;
    static final int CHIP_PAD_H = 14;
    static final int CHIP_PAD_V = 9;
}
