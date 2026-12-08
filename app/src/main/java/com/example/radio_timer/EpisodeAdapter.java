package com.example.radio_timer;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Tur 4: bölüm satırları. Başlık, tarih · süre, "Metin var" rozeti, "Tamamlandı ✓", kaldığın yer çubuğu,
 * indirme düğmesi (indir / iptal / sil / tekrar dene) ve ilerleme halkası.
 */
public class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.EpisodeViewHolder> {

    private static final Locale LOCALE_TR = new Locale("tr", "TR");
    private static final long RESUME_TAIL_MS = 30_000L;

    public interface Listener {
        void onOpen(@NonNull Episode episode);

        void onDownloadClick(@NonNull Episode episode, @NonNull PodcastDownloads.Status status);
    }

    private final Listener listener;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("d MMM yyyy", LOCALE_TR);
    private List<Episode> items = new ArrayList<>();
    private Map<String, EpisodeState> states = Collections.emptyMap();
    private Map<String, PodcastDownloads.Info> downloads = Collections.emptyMap();
    @Nullable private String currentEpisodeId;
    private boolean offline = false;

    public EpisodeAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<Episode> items) {
        this.items = new ArrayList<>(items);
        notifyDataSetChanged();
    }

    public void setStates(@NonNull Map<String, EpisodeState> states) {
        this.states = states;
        notifyDataSetChanged();
    }

    public void setDownloads(@NonNull Map<String, PodcastDownloads.Info> downloads) {
        this.downloads = downloads;
        notifyDataSetChanged();
    }

    public void setCurrentEpisode(@Nullable String episodeId) {
        if (Objects.equals(currentEpisodeId, episodeId)) return;
        currentEpisodeId = episodeId;
        notifyDataSetChanged();
    }

    public void setOffline(boolean offline) {
        if (this.offline == offline) return;
        this.offline = offline;
        notifyDataSetChanged();
    }

    @NonNull
    static PodcastDownloads.Status statusOf(@Nullable PodcastDownloads.Info info) {
        return info != null && info.status != null ? info.status : PodcastDownloads.Status.NONE;
    }

    @NonNull
    @Override
    public EpisodeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_episode, parent, false);
        return new EpisodeViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull EpisodeViewHolder h, int position) {
        Context c = h.itemView.getContext();
        Episode e = items.get(position);
        EpisodeState st = states.get(e.id);
        PodcastDownloads.Info info = downloads.get(e.id);
        PodcastDownloads.Status status = statusOf(info);
        int percent = info != null ? info.progressPercent : 0;

        StringBuilder cd = new StringBuilder(e.title);

        h.title.setText(e.title);
        long dur = e.durationMs > 0 ? e.durationMs : (st != null ? st.durationMs : 0L);
        String date = e.pubDateMillis > 0 ? dateFormat.format(new Date(e.pubDateMillis)) : "";
        String length = dur > 0 ? PlaybackLabels.formatEpisodeLength(dur) : "";
        if (!date.isEmpty() && !length.isEmpty()) {
            h.meta.setText(c.getString(R.string.episode_meta, date, length));
        } else {
            h.meta.setText(date.isEmpty() ? length : date);
        }
        cd.append(", ").append(h.meta.getText());

        boolean hasText = e.hasTranscript();
        h.badge.setVisibility(hasText ? View.VISIBLE : View.GONE);
        if (hasText) {
            // Tur 4c: VTT/SRT metni çalan yeri izler; rozet bunu söyler.
            int badgeRes = e.hasSyncedTranscript() ? R.string.show_badge_synced : R.string.badge_transcript;
            h.badge.setText(badgeRes);
            cd.append(", ").append(c.getString(badgeRes));
        }

        boolean done = st != null && st.everCompleted;
        h.done.setVisibility(done ? View.VISIBLE : View.GONE);
        if (done) cd.append(", ").append(c.getString(R.string.episode_done));

        // Durum satırı: çalıyor > indirme durumu > kaldığın yer
        boolean isCurrent = e.id.equals(currentEpisodeId);
        String statusText = null;
        int statusColor = R.color.text_secondary;
        boolean showResume = false;
        if (isCurrent) {
            statusText = c.getString(R.string.episode_now_playing);
            statusColor = R.color.accent;
        } else if (status == PodcastDownloads.Status.RUNNING) {
            statusText = c.getString(R.string.dl_running, percent);
        } else if (status == PodcastDownloads.Status.QUEUED) {
            statusText = c.getString(R.string.dl_queued);
        } else if (status == PodcastDownloads.Status.WAITING_WIFI) {
            statusText = c.getString(R.string.dl_wifi_wait);
        } else if (status == PodcastDownloads.Status.WAITING_NETWORK) {
            statusText = c.getString(R.string.dl_network_wait);
        } else if (status == PodcastDownloads.Status.FAILED) {
            statusText = c.getString(R.string.dl_failed);
            statusColor = R.color.error;
        }
        long pos = st != null ? st.positionMs : 0L;
        if (dur > 0 && pos > 0 && pos < dur - RESUME_TAIL_MS) {
            showResume = true;
            if (statusText == null) statusText = c.getString(R.string.episode_resume, TimeFormatter.formatMinSec(pos));
            h.resumeBar.setProgress((int) Math.min(100, pos * 100 / dur));
        }
        h.resumeBar.setVisibility(showResume ? View.VISIBLE : View.GONE);
        if (statusText != null) {
            h.status.setText(statusText);
            h.status.setTextColor(ContextCompat.getColor(c, statusColor));
            h.status.setVisibility(View.VISIBLE);
            cd.append(", ").append(statusText);
        } else {
            h.status.setVisibility(View.GONE);
        }

        // Çevrimdışıyken indirilmemiş bölümler soluk (gizlenmez)
        boolean available = !offline || status == PodcastDownloads.Status.DONE;
        h.body.setAlpha(available ? 1f : 0.5f);
        h.body.setContentDescription(PlaybackLabels.spoken(c, cd)); // V7-03: "·", "✓" okunmasın
        h.body.setOnClickListener(v -> listener.onOpen(e));

        bindDownload(h, c, e, status, percent);
    }

    private void bindDownload(@NonNull EpisodeViewHolder h, @NonNull Context c, @NonNull Episode e,
                              @NonNull PodcastDownloads.Status status, int percent) {
        int icon;
        int cd;
        int tint = R.color.text_secondary; // Adım 1: simge düğmesi nötr (60-30-10); hata kırmızı
        boolean ring;
        boolean indeterminate = false;
        switch (status) {
            case QUEUED:
            case WAITING_WIFI:
            case WAITING_NETWORK:
                icon = R.drawable.ic_close;
                cd = R.string.dl_cancel;
                ring = true;
                indeterminate = true;
                break;
            case RUNNING:
                icon = R.drawable.ic_close;
                cd = R.string.dl_cancel;
                ring = true;
                break;
            case DONE:
                icon = R.drawable.ic_download_done;
                cd = R.string.dl_delete;
                ring = false;
                break;
            case FAILED:
                icon = R.drawable.ic_refresh;
                cd = R.string.dl_retry;
                tint = R.color.error;
                ring = false;
                break;
            case NONE:
            default:
                icon = R.drawable.ic_download;
                cd = R.string.dl_start;
                ring = false;
                break;
        }
        h.download.setImageResource(icon);
        ImageViewCompat.setImageTintList(h.download, ColorStateList.valueOf(ContextCompat.getColor(c, tint)));
        h.download.setContentDescription(c.getString(cd) + ": " + e.title);
        ViewCompat.setStateDescription(h.download, downloadStateText(c, status, percent));
        h.download.setOnClickListener(v -> listener.onDownloadClick(e, status));

        if (ring) {
            if (h.progress.isIndeterminate() != indeterminate) {
                h.progress.setVisibility(View.GONE);
                h.progress.setIndeterminate(indeterminate);
            }
            if (!indeterminate) h.progress.setProgress(Math.max(0, Math.min(100, percent)));
            h.progress.setVisibility(View.VISIBLE);
        } else {
            h.progress.setVisibility(View.GONE);
        }
    }

    @Nullable
    private static String downloadStateText(@NonNull Context c, @NonNull PodcastDownloads.Status status, int percent) {
        switch (status) {
            case QUEUED:
                return c.getString(R.string.dl_queued);
            case WAITING_WIFI:
                return c.getString(R.string.dl_wifi_wait);
            case WAITING_NETWORK:
                return c.getString(R.string.dl_network_wait);
            case RUNNING:
                return c.getString(R.string.dl_running, percent);
            case DONE:
                return c.getString(R.string.dl_done);
            case FAILED:
                return c.getString(R.string.dl_failed);
            default:
                return null;
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class EpisodeViewHolder extends RecyclerView.ViewHolder {
        final View body;
        final TextView title;
        final TextView meta;
        final TextView badge;
        final TextView done;
        final TextView status;
        final LinearProgressIndicator resumeBar;
        final ImageButton download;
        final CircularProgressIndicator progress;

        EpisodeViewHolder(@NonNull View v) {
            super(v);
            body = v.findViewById(R.id.episodeBody);
            title = v.findViewById(R.id.episodeTitle);
            meta = v.findViewById(R.id.episodeMeta);
            badge = v.findViewById(R.id.episodeBadge);
            done = v.findViewById(R.id.episodeDone);
            status = v.findViewById(R.id.episodeStatus);
            resumeBar = v.findViewById(R.id.episodeResumeBar);
            download = v.findViewById(R.id.downloadButton);
            progress = v.findViewById(R.id.downloadProgress);
        }
    }
}
