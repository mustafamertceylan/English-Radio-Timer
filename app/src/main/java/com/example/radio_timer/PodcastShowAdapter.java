package com.example.radio_timer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tur 4: ana ekranın "Podcast" sekmesi. Her dizi için bir kart: başlık, açıklama, "Metinli" etiketi,
 * seviye · uzunluk ve en yeni bölüm kısayolu ("Yeni: … ▶").
 */
public class PodcastShowAdapter extends RecyclerView.Adapter<PodcastShowAdapter.ShowViewHolder> {

    public interface Listener {
        void onOpenShow(@NonNull PodcastShow show);

        void onOpenLatest(@NonNull PodcastShow show, @NonNull Episode latest);
    }

    private final List<PodcastShow> shows;
    private final Listener listener;
    private final Map<String, Episode> latest = new HashMap<>();
    private final Set<String> failed = new HashSet<>();

    public PodcastShowAdapter(@NonNull List<PodcastShow> shows, @NonNull Listener listener) {
        this.shows = shows;
        this.listener = listener;
    }

    public void setLatest(@NonNull String showId, @Nullable Episode episode) {
        if (episode != null) {
            latest.put(showId, episode);
            failed.remove(showId);
        } else {
            failed.add(showId);
        }
        notifyItemRangeChanged(0, shows.size());
    }

    @NonNull
    @Override
    public ShowViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_podcast_show, parent, false);
        return new ShowViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ShowViewHolder h, int position) {
        Context c = h.itemView.getContext();
        PodcastShow show = shows.get(position);
        h.title.setText(show.title);
        h.desc.setText(show.descRes);
        h.meta.setText(c.getString(R.string.episode_meta, c.getString(show.levelRes), c.getString(show.lengthRes)));
        h.header.setOnClickListener(v -> listener.onOpenShow(show));

        Episode ep = latest.get(show.id);
        if (ep != null) {
            h.latestText.setText(c.getString(R.string.show_latest, ep.title));
            h.latestRow.setContentDescription(c.getString(R.string.cd_play_latest, ep.title));
            h.latestIcon.setVisibility(View.VISIBLE);
            h.latestRow.setOnClickListener(v -> listener.onOpenLatest(show, ep));
        } else {
            h.latestText.setText(failed.contains(show.id)
                    ? R.string.show_latest_error : R.string.show_latest_loading);
            h.latestRow.setContentDescription(null);
            h.latestIcon.setVisibility(View.GONE);
            h.latestRow.setOnClickListener(v -> listener.onOpenShow(show));
        }
    }

    @Override
    public int getItemCount() {
        return shows.size();
    }

    static final class ShowViewHolder extends RecyclerView.ViewHolder {
        final View header;
        final TextView title;
        final TextView desc;
        final TextView meta;
        final View latestRow;
        final TextView latestText;
        final View latestIcon;

        ShowViewHolder(@NonNull View v) {
            super(v);
            header = v.findViewById(R.id.showHeader);
            title = v.findViewById(R.id.showTitle);
            desc = v.findViewById(R.id.showDesc);
            meta = v.findViewById(R.id.showMeta);
            latestRow = v.findViewById(R.id.latestRow);
            latestText = v.findViewById(R.id.latestText);
            latestIcon = v.findViewById(R.id.latestPlayIcon);
        }
    }
}
