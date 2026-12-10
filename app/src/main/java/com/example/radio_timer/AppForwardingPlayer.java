package com.example.radio_timer;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Tur 5 T2/T3 (A5-55): MediaSession'ın gördüğü oyuncu. Dış dünyadan (kilit ekranı, medya kartı, Bluetooth,
 * kulaklık, {@code adb input keyevent}) gelen komutlar ExoPlayer'a DOĞRUDAN gitmez; {@link Commands} üzerinden
 * {@link RadioService}'in mevcut yollarına ({@code toggle}, {@code handleStop}, {@code seekEpisode},
 * {@code handleSetSpeed}, istasyon değiştirme) yönlendirilir. Böylece durum makinesi (PlaybackDecisions),
 * kredi/kapsam ve oturum kuralları atlanmaz.
 *
 * <p>Servis kendi işleri için bu sınıfı değil ExoPlayer'ı doğrudan çağırır (özyineleme yok).
 * Okuma metotları (konum, süre, hız, durum) ExoPlayer'dan gelir; yalnız şunlar değiştirilir:
 * komut kümesi (canlı/bölüm), metadata (servisin ürettiği başlık/alt başlık/kapak) ve yeniden bağlanma
 * beklerken durum (BUFFERING, hata yok).
 */
@OptIn(markerClass = UnstableApi.class)
final class AppForwardingPlayer extends ForwardingPlayer {

    /** Servisin uyguladığı yönlendirme arayüzü. Hepsi ana thread'de çağrılır. */
    interface Commands {
        boolean isEpisodeMode();

        /** T8: yeniden bağlanma bekleniyor ya da sürüyor (player_state = connecting). */
        boolean isRetrying();

        /** Servis durumu {@code error} (yalnız o zaman platforma hata gösterilir; R3/V5-52). */
        boolean isInError();

        /** Servisin ürettiği session metadata'sı (başlık, alt başlık, kapak). */
        @NonNull
        MediaMetadata sessionMetadata();

        void onExternalPlay();

        void onExternalPause();

        /** Ertelenerek (handler.post) handleStop; session callback'i içinde player serbest bırakılmaz. */
        void onExternalStop();

        void onExternalSeekTo(long positionMs);

        void onExternalSeekBy(long deltaMs);

        void onExternalSpeed(float speed);

        /** Canlı: sonraki istasyon; bölüm: ⟳10. */
        void onExternalNext();

        /** Canlı: önceki istasyon; bölüm: ⟲10. */
        void onExternalPrevious();

        /**
         * Tur 7: tarayıcıdan (Android Auto) ya da "devam et"ten seçilen öğe ({@link MediaIds} kimliği).
         * {@code startPositionMs} {@link androidx.media3.common.C#TIME_UNSET} olabilir.
         */
        void onExternalSetMediaItem(@NonNull MediaItem item, long startPositionMs);
    }

    static final long SEEK_INCREMENT_MS = 10_000L;

    /** Canlı radyo: oynat/duraklat, durdur, önceki/sonraki istasyon; seek YOK (A4-53). */
    static final Player.Commands LIVE_COMMANDS = new Player.Commands.Builder()
            .addAll(COMMAND_PLAY_PAUSE, COMMAND_STOP,
                    COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SET_MEDIA_ITEM,
                    COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_METADATA)
            .build();

    /** Bölüm: oynat/duraklat, durdur, seek, ⟲10/⟳10, hız. Önceki/sonraki bölüm YOK (kredi bölüm bazlı). */
    static final Player.Commands EPISODE_COMMANDS = new Player.Commands.Builder()
            .addAll(COMMAND_PLAY_PAUSE, COMMAND_STOP,
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD,
                    COMMAND_SET_SPEED_AND_PITCH,
                    COMMAND_SET_MEDIA_ITEM,
                    COMMAND_GET_CURRENT_MEDIA_ITEM, COMMAND_GET_METADATA)
            .build();

    /** ExoPlayer'ın da o an izin vermesi gereken komutlar (seek edilebilirlik ExoPlayer'dan gelir). */
    private static final int[] EXO_GATED = {
            COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD
    };

    private final Commands commands;
    /** Session'ın (PlayerWrapper üzerinden) eklediği dinleyiciler; elle tazeleme için. */
    private final Set<Listener> listeners = new LinkedHashSet<>();

    AppForwardingPlayer(@NonNull Player player, @NonNull Commands commands) {
        super(player);
        this.commands = commands;
    }

    // ------------------------------------------------------------------ dinleyiciler / tazeleme

    @Override
    public void addListener(@NonNull Listener listener) {
        super.addListener(listener);
        listeners.add(listener);
    }

    @Override
    public void removeListener(@NonNull Listener listener) {
        super.removeListener(listener);
        listeners.remove(listener);
    }

    /** Servis metadata'yı değiştirdi (ExoPlayer olayı yok): session'a bildir. */
    void invalidateMetadata() {
        MediaMetadata md = getMediaMetadata();
        for (Listener l : snapshot()) l.onMediaMetadataChanged(md);
    }

    /** Mod değişti (canlı ⇄ bölüm): komut kümesini session'a bildir. */
    void invalidateCommands() {
        Player.Commands c = getAvailableCommands();
        for (Listener l : snapshot()) l.onAvailableCommandsChanged(c);
    }

    /** T8: yeniden bağlanma başladı/bitti; session'ın gösterdiği durum ve hata tazelensin. */
    void invalidatePlaybackState() {
        int state = getPlaybackState();
        PlaybackException error = getPlayerError();
        for (Listener l : snapshot()) {
            l.onPlayerErrorChanged(error);
            l.onPlaybackStateChanged(state);
        }
    }

    private List<Listener> snapshot() {
        return new ArrayList<>(listeners);
    }

    // ------------------------------------------------------------------ komut kümesi

    @NonNull
    @Override
    public Player.Commands getAvailableCommands() {
        Player.Commands mode = commands.isEpisodeMode() ? EPISODE_COMMANDS : LIVE_COMMANDS;
        Player.Commands exo = super.getAvailableCommands();
        Player.Commands.Builder b = new Player.Commands.Builder();
        for (int i = 0; i < mode.size(); i++) {
            int c = mode.get(i);
            if (isExoGated(c) && !exo.contains(c)) continue;
            b.add(c);
        }
        return b.build();
    }

    @Override
    public boolean isCommandAvailable(int command) {
        return getAvailableCommands().contains(command);
    }

    private static boolean isExoGated(int command) {
        for (int c : EXO_GATED) if (c == command) return true;
        return false;
    }

    // ------------------------------------------------------------------ okuma (değiştirilenler)

    @NonNull
    @Override
    public MediaMetadata getMediaMetadata() {
        return commands.sessionMetadata();
    }

    @Override
    public int getPlaybackState() {
        // T8: yeniden bağlanma beklerken ExoPlayer IDLE + hata; dış dünya "bağlanıyor" görsün ve ⏯ duraklatsın.
        if (commands.isRetrying()) return STATE_BUFFERING;
        return super.getPlaybackState();
    }

    @Nullable
    @Override
    public PlaybackException getPlayerError() {
        // R3 (V5-52): yeniden bağlanma iptal edilip duraklatılınca ExoPlayer hatayı tutmaya devam eder; dış dünya
        // yalnız servis gerçekten "error" durumundayken hata görsün.
        if (commands.isRetrying() || !commands.isInError()) return null;
        return super.getPlayerError();
    }

    // ------------------------------------------------------------------ komutlar → servis

    @Override
    public void play() {
        commands.onExternalPlay();
    }

    @Override
    public void pause() {
        commands.onExternalPause();
    }

    @Override
    public void setPlayWhenReady(boolean playWhenReady) {
        if (playWhenReady) {
            commands.onExternalPlay();
        } else {
            commands.onExternalPause();
        }
    }

    /** Hazırlık kararı servisin toggle'ında (Util.handlePlayButtonAction IDLE'da prepare çağırır). */
    @Override
    public void prepare() {
        // no-op
    }

    @Override
    public void stop() {
        commands.onExternalStop();
    }

    /** ENDED'de Util.handlePlayButtonAction çağırır; COMPLETED'de play → toggle → RESTART zaten baştan başlatır. */
    @Override
    public void seekToDefaultPosition() {
        // no-op
    }

    @Override
    public void seekToDefaultPosition(int mediaItemIndex) {
        // no-op
    }

    @Override
    public void seekTo(long positionMs) {
        if (commands.isEpisodeMode()) commands.onExternalSeekTo(positionMs);
    }

    @Override
    public void seekTo(int mediaItemIndex, long positionMs) {
        if (commands.isEpisodeMode()) commands.onExternalSeekTo(positionMs);
    }

    @Override
    public void seekBack() {
        if (commands.isEpisodeMode()) commands.onExternalSeekBy(-SEEK_INCREMENT_MS);
    }

    @Override
    public void seekForward() {
        if (commands.isEpisodeMode()) commands.onExternalSeekBy(SEEK_INCREMENT_MS);
    }

    @Override
    public void seekToNext() {
        commands.onExternalNext();
    }

    @Override
    public void seekToNextMediaItem() {
        commands.onExternalNext();
    }

    @Override
    public void seekToPrevious() {
        commands.onExternalPrevious();
    }

    @Override
    public void seekToPreviousMediaItem() {
        commands.onExternalPrevious();
    }

    // ------------------------------------------------------------------ Tur 7: öğe seçimi → servis
    // Media3 (Auto'da dokunma, sesli arama, "devam et") setMediaItem(s) çağırır; ExoPlayer'a gitmez, servis
    // kendi PLAY_STATION / PLAY_EPISODE yolunu kullanır. Listeden yalnız ilk (ya da başlangıç sıradaki) öğe çalınır.

    @Override
    public void setMediaItem(@NonNull MediaItem mediaItem) {
        commands.onExternalSetMediaItem(mediaItem, C.TIME_UNSET);
    }

    @Override
    public void setMediaItem(@NonNull MediaItem mediaItem, long startPositionMs) {
        commands.onExternalSetMediaItem(mediaItem, startPositionMs);
    }

    @Override
    public void setMediaItem(@NonNull MediaItem mediaItem, boolean resetPosition) {
        commands.onExternalSetMediaItem(mediaItem, C.TIME_UNSET);
    }

    @Override
    public void setMediaItems(@NonNull List<MediaItem> mediaItems) {
        if (!mediaItems.isEmpty()) commands.onExternalSetMediaItem(mediaItems.get(0), C.TIME_UNSET);
    }

    @Override
    public void setMediaItems(@NonNull List<MediaItem> mediaItems, boolean resetPosition) {
        if (!mediaItems.isEmpty()) commands.onExternalSetMediaItem(mediaItems.get(0), C.TIME_UNSET);
    }

    @Override
    public void setMediaItems(@NonNull List<MediaItem> mediaItems, int startIndex, long startPositionMs) {
        if (mediaItems.isEmpty()) return;
        int i = startIndex >= 0 && startIndex < mediaItems.size() ? startIndex : 0;
        commands.onExternalSetMediaItem(mediaItems.get(i), startPositionMs);
    }

    @Override
    public void setPlaybackSpeed(float speed) {
        commands.onExternalSpeed(speed);
    }

    @Override
    public void setPlaybackParameters(@NonNull PlaybackParameters playbackParameters) {
        commands.onExternalSpeed(playbackParameters.speed);
    }
}
