package com.example.radio_timer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Radyo sekmesi. Tur 4c: satırda iki harfli rozet, ad, "Bölge · Tür · ~Seviye" ve gerekiyorsa
 * "Müzik ağırlıklı" etiketi. "Tümü" görünümünde bölge başlıkları ve en üstte "Son çalınan" bölümü vardır.
 */
public class StationAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_STATION = 1;

    /** Öğeler: Integer (başlık metni @StringRes) ya da Station. */
    private final List<Object> items = new ArrayList<>();
    private final OnStationClickListener listener;

    @Nullable private String currentUrl;
    private boolean isPlaying;
    @Nullable private String playerState;

    public interface OnStationClickListener {
        void onStationClick(Station station);
    }

    public StationAdapter(OnStationClickListener listener) {
        this.listener = listener;
    }

    /**
     * Listeyi kurar.
     * @param stations    gösterilecek istasyonlar (StationRepository sırasıyla)
     * @param withHeaders true ⇒ bölge başlıkları ("Tümü" görünümü)
     * @param recent      null değilse en üstte "Son çalınan" bölümünde gösterilir (listede de kalır)
     */
    public void setStations(@NonNull List<Station> stations, boolean withHeaders, @Nullable Station recent) {
        items.clear();
        if (recent != null) {
            items.add(R.string.station_section_recent);
            items.add(recent);
        }
        String lastRegion = null;
        for (Station s : stations) {
            if (withHeaders && !Objects.equals(lastRegion, s.getRegion())) {
                lastRegion = s.getRegion();
                items.add(regionLabel(lastRegion));
            }
            items.add(s);
        }
        notifyDataSetChanged();
    }

    /**
     * Servisten gelen duruma göre satırları günceller. Broadcast saniyede bir geldiği için
     * yalnızca değer değiştiğinde yeniden çizilir.
     *
     * @param url         aktif/son istasyon URL'si
     * @param playing     RadioService.EXTRA_IS_PLAYING
     * @param state       RadioService.STATE_* değerlerinden biri
     */
    public void setPlaybackState(@Nullable String url, boolean playing, @Nullable String state) {
        if (Objects.equals(currentUrl, url) && isPlaying == playing
                && Objects.equals(playerState, state)) {
            return;
        }
        currentUrl = url;
        isPlaying = playing;
        playerState = state;
        notifyDataSetChanged();
    }

    /** Bölge sabitinin ya da filtre grubunun Türkçe adı (chip'ler ve başlıklar). */
    @StringRes
    static int regionLabel(@Nullable String region) {
        if (Station.REGION_UK.equals(region)) return R.string.region_uk;
        if (Station.REGION_NA.equals(region)) return R.string.region_na;
        if (Station.REGION_IE.equals(region)) return R.string.region_ie;
        if (Station.REGION_OCEANIA.equals(region)) return R.string.region_oc;
        if (Station.REGION_AFRICA.equals(region)) return R.string.region_af;
        if (Station.REGION_ASIA.equals(region)) return R.string.region_as;
        // Tur 4d K13: filtre grubu (yalnız chip); eksik olursa chip sessizce "Tümü" görünürdü.
        if (Station.FILTER_AFRICA_ASIA.equals(region)) return R.string.region_afas;
        return R.string.region_all;
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof Station ? TYPE_STATION : TYPE_HEADER;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            View v = inf.inflate(R.layout.item_list_header, parent, false);
            ViewCompat.setAccessibilityHeading(v, true);
            return new HeaderViewHolder(v);
        }
        return new StationViewHolder(inf.inflate(R.layout.item_station, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder vh, int position) {
        Object item = items.get(position);
        if (vh instanceof HeaderViewHolder) {
            ((HeaderViewHolder) vh).text.setText((Integer) item);
            ViewCompat.setAccessibilityHeading(vh.itemView, true); // G10
            return;
        }
        StationViewHolder holder = (StationViewHolder) vh;
        Station station = (Station) item;
        Context ctx = holder.itemView.getContext();

        holder.stationName.setText(station.getName());
        holder.stationBadge.setText(station.getBadge());
        String genre = ctx.getString(station.getGenreRes());
        String music = ctx.getString(R.string.station_music_heavy);
        // F3: "Tür · ~Seviye" (bölge yazılmaz). Türü zaten "Müzik ağırlıklı" olan istasyonda tür
        // tekrarlanmaz; yalnız ayrı etiket kalır.
        String meta = station.isMusicHeavy() && genre.equals(music)
                ? ctx.getString(R.string.station_meta_no_genre, station.getLevel())
                : ctx.getString(R.string.station_meta, genre, station.getLevel());
        holder.stationMeta.setText(meta);
        holder.stationMusic.setVisibility(station.isMusicHeavy() ? View.VISIBLE : View.GONE);

        boolean isCurrent = station.getUrl().equals(currentUrl);
        boolean showPause = isCurrent && isPlaying;
        holder.stationPlayIcon.setImageResource(showPause
                ? android.R.drawable.ic_media_pause
                : android.R.drawable.ic_media_play);
        holder.stationPlayIcon.setContentDescription(ctx.getString(showPause ? R.string.cd_pause : R.string.cd_play));

        boolean connecting = isCurrent && RadioService.STATE_CONNECTING.equals(playerState);
        boolean buffering = isCurrent && RadioService.STATE_BUFFERING.equals(playerState);
        boolean error = isCurrent && RadioService.STATE_ERROR.equals(playerState);
        holder.stationTimer.setTextColor(ContextCompat.getColor(ctx, error ? R.color.error : R.color.accent_strong_text));
        if (error) {
            holder.stationProgress.setVisibility(View.GONE);
            holder.stationTimer.setText(R.string.station_row_error);
        } else if (connecting || buffering) {
            holder.stationProgress.setVisibility(View.VISIBLE);
            holder.stationTimer.setText(connecting ? R.string.state_connecting : R.string.state_buffering);
        } else if (isCurrent && (RadioService.STATE_PLAYING.equals(playerState)
                || RadioService.STATE_INTERRUPTED.equals(playerState))) {
            // T3: geçici bastırma PLAYING gibi gösterilir (hata/bağlanıyor göstergesi yok).
            holder.stationProgress.setVisibility(View.GONE);
            holder.stationTimer.setText(R.string.state_playing);
        } else {
            holder.stationProgress.setVisibility(View.GONE);
            holder.stationTimer.setText("");
        }

        StringBuilder cd = new StringBuilder(station.getName())
                .append(", ").append(ctx.getString(regionLabel(station.getRegion())))
                .append(", ").append(meta);
        if (station.isMusicHeavy() && !meta.contains(music)) cd.append(", ").append(music);
        CharSequence status = holder.stationTimer.getText();
        if (status != null && status.length() > 0) cd.append(", ").append(status);
        holder.itemView.setContentDescription(cd);
        holder.itemView.setOnClickListener(v -> listener.onStationClick(station));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        final TextView text;

        HeaderViewHolder(@NonNull View v) {
            super(v);
            text = (TextView) v;
        }
    }

    static class StationViewHolder extends RecyclerView.ViewHolder {
        final ImageView stationPlayIcon;
        final TextView stationBadge;
        final TextView stationName;
        final TextView stationMeta;
        final TextView stationMusic;
        final TextView stationTimer;
        final ProgressBar stationProgress;

        StationViewHolder(@NonNull View itemView) {
            super(itemView);
            stationPlayIcon = itemView.findViewById(R.id.stationPlayIcon);
            stationBadge = itemView.findViewById(R.id.stationBadge);
            stationName = itemView.findViewById(R.id.stationName);
            stationMeta = itemView.findViewById(R.id.stationMeta);
            stationMusic = itemView.findViewById(R.id.stationMusic);
            stationTimer = itemView.findViewById(R.id.stationTimer);
            stationProgress = itemView.findViewById(R.id.stationProgress);
        }
    }
}
