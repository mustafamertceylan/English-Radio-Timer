package com.example.radio_timer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ana ekranın "Podcast" sekmesi. Tur 4c: diziler seviye başlıkları altında gruplanır
 * (sıra {@link PodcastCatalog#groupOrder}); kart rozetleri (aksan, Metinli / Senkron metin, Yeni),
 * seviye · uzunluk ve "Devam et: … ▶" ya da "Yeni: … ▶" kısayolu.
 */
public class PodcastShowAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onOpenShow(@NonNull PodcastShow show);

        /** Oynatıcıyı açar ve bölümü başlatır ("Yeni" ya da "Devam et"). */
        void onOpenEpisode(@NonNull PodcastShow show, @NonNull Episode episode);
    }

    /** Kartın kısayol bilgisi (MainActivity hesaplar). */
    public static final class ShowInfo {
        @Nullable final Episode latest;
        @Nullable final Episode resume;
        final boolean isNew;
        /** v1.7.0: dizinin dinlenme özeti (null = henüz bilinmiyor). */
        @Nullable final ShowProgress progress;

        public ShowInfo(@Nullable Episode latest, @Nullable Episode resume, boolean isNew,
                        @Nullable ShowProgress progress) {
            this.latest = latest;
            this.resume = resume;
            this.isNew = isNew;
            this.progress = progress;
        }
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SHOW = 1;

    private final Listener listener;
    /** Öğeler: Integer (seviye grubu başlığı) ya da PodcastShow. */
    private final List<Object> items = new ArrayList<>();
    private final Map<String, ShowInfo> infos = new HashMap<>();
    private final Set<String> failed = new HashSet<>();
    /** Tur 4d K14: kullanıcının seviyesine denk gelen grup (PodcastShow.LEVEL_*); -1 = seviye bilinmiyor. */
    private int userGroup = -1;

    public PodcastShowAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    /**
     * Listeyi seviye gruplarına göre kurar.
     * @param order     grup sırası (PodcastShow.LEVEL_* değerleri); boş grup başlığı gösterilmez.
     * @param userGroup kullanıcının seviyesine denk gelen grup ("· senin seviyen" eki); -1 = yok.
     */
    public void setShows(@NonNull List<PodcastShow> shows, @NonNull List<Integer> order, int userGroup) {
        this.userGroup = userGroup;
        items.clear();
        for (int group : order) {
            boolean headerAdded = false;
            for (PodcastShow s : shows) {
                if (s.levelGroup != group) continue;
                if (!headerAdded) {
                    items.add(group);
                    headerAdded = true;
                }
                items.add(s);
            }
        }
        notifyDataSetChanged();
    }

    public void setInfo(@NonNull String showId, @NonNull ShowInfo info) {
        infos.put(showId, info);
        failed.remove(showId);
        notifyShowChanged(showId);
    }

    /** Bölümler (önbellek dahil) alınamadı: kısayol satırı bölüm listesini açar. */
    public void setFailed(@NonNull String showId) {
        if (infos.containsKey(showId)) return; // eski veri gösterilmeye devam eder
        failed.add(showId);
        notifyShowChanged(showId);
    }

    private void notifyShowChanged(@NonNull String showId) {
        for (int i = 0; i < items.size(); i++) {
            Object o = items.get(i);
            if (o instanceof PodcastShow && ((PodcastShow) o).id.equals(showId)) notifyItemChanged(i);
        }
    }

    @StringRes
    static int levelGroupLabel(int group) {
        if (group == PodcastShow.LEVEL_ADVANCED) return R.string.level_group_advanced;
        if (group == PodcastShow.LEVEL_INTERMEDIATE) return R.string.level_group_intermediate;
        return R.string.level_group_beginner;
    }

    /** K14: grubun yalın adı ("Kolay"); erişilebilirlik metninde "~" okunmasın diye ayrı tutulur. */
    @StringRes
    static int levelGroupName(int group) {
        if (group == PodcastShow.LEVEL_ADVANCED) return R.string.level_group_name_advanced;
        if (group == PodcastShow.LEVEL_INTERMEDIATE) return R.string.level_group_name_intermediate;
        return R.string.level_group_name_beginner;
    }

    @StringRes
    static int levelGroupRange(int group) {
        if (group == PodcastShow.LEVEL_ADVANCED) return R.string.level_range_advanced;
        if (group == PodcastShow.LEVEL_INTERMEDIATE) return R.string.level_range_intermediate;
        return R.string.level_range_beginner;
    }

    /**
     * K14: kullanıcının seviyesine denk gelen grup = seviye seçiliyse {@link PodcastCatalog#groupOrder}'ın
     * ilk elemanı; "Bilmiyorum" (boş) ise -1.
     */
    static int userGroupFor(@Nullable String userLevel) {
        if (userLevel == null || userLevel.isEmpty()) return -1;
        List<Integer> order = PodcastCatalog.groupOrder(userLevel);
        return order.isEmpty() ? -1 : order.get(0);
    }

    /** "UK · Senkron metin · Yaklaşık B1 · ~6 dk" (bölüm listesi başlığı için). */
    @NonNull
    static String metaLine(@NonNull Context c, @NonNull PodcastShow show) {
        return c.getString(R.string.show_meta_full, show.badge,
                c.getString(show.syncedTranscript ? R.string.show_badge_synced : R.string.show_badge_transcript),
                c.getString(show.levelRes), c.getString(show.lengthRes));
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof PodcastShow ? TYPE_SHOW : TYPE_HEADER;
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
        return new ShowViewHolder(inf.inflate(R.layout.item_podcast_show, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = items.get(position);
        if (holder instanceof HeaderViewHolder) {
            int group = (Integer) item;
            Context hc = holder.itemView.getContext();
            String label = hc.getString(levelGroupLabel(group));
            // TalkBack "~" işaretini "tilde" diye okuduğu için ayrı açıklama.
            String cd = hc.getString(R.string.cd_level_group,
                    hc.getString(levelGroupName(group)), hc.getString(levelGroupRange(group)));
            if (group == userGroup) {
                label = hc.getString(R.string.level_group_yours, label);
                cd = hc.getString(R.string.level_group_yours, cd);
            }
            TextView t = ((HeaderViewHolder) holder).text;
            t.setText(label);
            t.setContentDescription(PlaybackLabels.spoken(hc, cd)); // C7: "·" ve "–" okunmasın
            ViewCompat.setAccessibilityHeading(t, true); // G10
            return;
        }
        ShowViewHolder h = (ShowViewHolder) holder;
        Context c = h.itemView.getContext();
        PodcastShow show = (PodcastShow) item;
        ShowInfo info = infos.get(show.id);

        h.title.setText(show.title);
        h.desc.setText(show.descRes);
        h.accentBadge.setText(show.badge);
        // B9: bütün diziler metinli → "Metinli" bilgi taşımaz; yalnız ayırt edici "Senkron metin" gösterilir.
        h.badge.setText(R.string.show_badge_synced);
        h.badge.setVisibility(show.syncedTranscript ? View.VISIBLE : View.GONE);
        boolean isNew = info != null && info.isNew;
        h.newBadge.setVisibility(isNew ? View.VISIBLE : View.GONE);
        h.meta.setText(c.getString(R.string.episode_meta, c.getString(show.levelRes), c.getString(show.lengthRes)));

        StringBuilder cd = new StringBuilder(show.title)
                .append(", ").append(c.getString(show.descRes))
                .append(", ").append(PlaybackLabels.spoken(c, metaLine(c, show)));
        if (isNew) cd.append(", ").append(c.getString(R.string.show_badge_new));
        // v1.7.0: minik dinlenme halkası; hiç dinlenmemiş dizide gizli.
        ShowProgress progress = info != null ? info.progress : null;
        if (progress != null && progress.done > 0) {
            boolean complete = progress.isComplete();
            int color = ContextCompat.getColor(c, complete ? R.color.goal_reached : R.color.accent);
            h.progressBox.setVisibility(View.VISIBLE);
            h.progressRing.setProgressCompat(progress.percent(), false);
            h.progressRing.setIndicatorColor(color);
            h.progressText.setTextColor(color);
            h.progressText.setText(complete ? c.getString(R.string.progress_complete_mark)
                    : c.getString(R.string.percent_value, progress.percent()));
            cd.append(", ").append(c.getString(R.string.cd_show_progress, progress.done, progress.total));
        } else {
            h.progressBox.setVisibility(View.GONE);
        }
        h.header.setContentDescription(PlaybackLabels.spoken(c, cd)); // V7-03
        h.header.setOnClickListener(v -> listener.onOpenShow(show));

        Episode resume = info != null ? info.resume : null;
        Episode latest = info != null ? info.latest : null;
        if (resume != null) {
            h.latestText.setText(c.getString(R.string.show_continue, resume.title));
            h.latestRow.setContentDescription(c.getString(R.string.cd_continue_episode, resume.title));
            h.latestIcon.setVisibility(View.VISIBLE);
            h.latestRow.setOnClickListener(v -> listener.onOpenEpisode(show, resume));
        } else if (latest != null) {
            h.latestText.setText(c.getString(R.string.show_latest, latest.title));
            h.latestRow.setContentDescription(c.getString(R.string.cd_play_latest, latest.title));
            h.latestIcon.setVisibility(View.VISIBLE);
            h.latestRow.setOnClickListener(v -> listener.onOpenEpisode(show, latest));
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
        return items.size();
    }

    static final class HeaderViewHolder extends RecyclerView.ViewHolder {
        final TextView text;

        HeaderViewHolder(@NonNull View v) {
            super(v);
            text = (TextView) v;
        }
    }

    static final class ShowViewHolder extends RecyclerView.ViewHolder {
        final View header;
        final TextView title;
        final TextView desc;
        final TextView accentBadge;
        final TextView badge;
        final TextView newBadge;
        final TextView meta;
        final View latestRow;
        final TextView latestText;
        final View latestIcon;
        final View progressBox;
        final CircularProgressIndicator progressRing;
        final TextView progressText;

        ShowViewHolder(@NonNull View v) {
            super(v);
            header = v.findViewById(R.id.showHeader);
            title = v.findViewById(R.id.showTitle);
            desc = v.findViewById(R.id.showDesc);
            accentBadge = v.findViewById(R.id.showAccentBadge);
            badge = v.findViewById(R.id.showBadge);
            newBadge = v.findViewById(R.id.showNewBadge);
            meta = v.findViewById(R.id.showMeta);
            latestRow = v.findViewById(R.id.latestRow);
            latestText = v.findViewById(R.id.latestText);
            latestIcon = v.findViewById(R.id.latestPlayIcon);
            progressBox = v.findViewById(R.id.showProgressBox);
            progressRing = v.findViewById(R.id.showProgressRing);
            progressText = v.findViewById(R.id.showProgressText);
        }
    }
}
