package com.example.radio_timer;

import androidx.annotation.Nullable;

/**
 * Faz B2 S19 (A5-107): oynatıcı sayfasının kaydırarak kapatma kuralları (saf, birim testli).
 */
public final class SheetStateRules {

    private SheetStateRules() {
    }

    /** Kapatılacak bir oturum var mı: idle, completed ve bilinmeyen (null) durum ⇒ false. */
    public static boolean isSessionActive(@Nullable String playerState) {
        return playerState != null
                && !RadioService.STATE_IDLE.equals(playerState)
                && !RadioService.STATE_COMPLETED.equals(playerState);
    }

    /**
     * V7-22: kullanıcının kapatabileceği bir oturum var mı (⋮ → Oynatmayı kapat, kaydırarak kapatma): etkin oturum
     * ya da tamamlanmış bölüm (servis 10 dk ön planda kalır). idle ve null ⇒ false.
     */
    public static boolean isSessionClosable(@Nullable String playerState) {
        return isSessionActive(playerState) || RadioService.STATE_COMPLETED.equals(playerState);
    }

    /**
     * Sayfa kaydırılarak gizlenebilir mi: yalnız daraltılmış (mini) sayfada, etkin oturumda ve sayfa kilitli
     * değilken. Boştaki mini ("Son dinlenen") kaydırılamaz.
     */
    public static boolean canSwipeDismiss(boolean collapsed, boolean sessionActive, boolean locked) {
        return collapsed && sessionActive && !locked;
    }

    /**
     * Kapatmadan sonra "Geri al" sunulur mu: servis ertelenmiş STOP'u kabul ettiyse (stop_pending) ya da yayını
     * henüz gelmediyse kapatma anında oturum etkindiyse. Duraklatılmış oturum da geri alınabilir (duraklatılmış
     * kalır).
     */
    public static boolean offerUndo(boolean sessionActiveAtDismiss, boolean stopPending) {
        return stopPending || sessionActiveAtDismiss;
    }
}
