package com.example.radio_timer;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    /** Faz B1: bildirim/servis ana ekranı açarken oynatıcı sayfasını genişletir (Backend kullanır). */
    public static final String EXTRA_OPEN_PLAYER = "open_player";
    /** Faz B2 S17: OPEN_PLAYER ile açılacak bölüm (bildirim, Devam et, palet restart). */
    public static final String EXTRA_OPEN_SHOW_ID = "open_show_id";
    public static final String EXTRA_OPEN_EPISODE_ID = "open_episode_id";
    /** Faz B2 S17: bölüm "Devam et" bildirimi — bölüm kaldığı yerden çalar (EXTRA_AUTO_PLAY bölümde kullanılmaz). */
    public static final String EXTRA_OPEN_AUTOPLAY = "open_autoplay";

    private static final int PERMISSION_REQUEST_CODE = 100;

    private StationAdapter stationAdapter;
    private TextView totalDailyTime;
    private TextView goalLabelText;
    private TextView goalRemainingText;
    private TextView streakText;
    private TextView notifWarningText;
    private TextView goalRingText;
    private CircularProgressIndicator goalRing;
    private View todayCard;
    /** Tur 6: Bugün kartındaki kelime satırları. */
    private TextView wordsInboxRow;
    private TextView wordsDueRow;
    private PreferenceHelper preferenceHelper;

    // ===== Adım 1: tema, mini oynatıcı, inset'ler =====
    /** ThemeHelper.apply'ın uyguladığı palet; onResume'da değiştiyse recreate. */
    @Nullable private String appliedPalette;
    private boolean receiversRegistered = false;
    /** Faz B1: sürüklenebilir oynatıcı (mini oynatıcıyı sarar). */
    private PlayerSheetController sheet;
    private int navBarInset = 0;
    private int listBasePaddingBottom;
    /** Bugün kartının erişilebilirlik metni parçaları. */
    private int shownPercent = 0;
    private boolean shownGoalReached = false;

    // ===== Tur 4: sekmeler + bölüm modu =====
    private static final int TAB_RADIO = 0;
    private static final int TAB_PODCAST = 1;
    private RecyclerView stationRecyclerView;
    private PodcastShowAdapter podcastShowAdapter;
    private boolean podcastLatestLoaded = false;
    /** D5: bölüm listesinde geçmiş bölümler getirilince kartların paydası yenilensin. */
    private int podcastListVersion = -1;

    // ===== Tur 4c: bölgeler, "şu an çalan", podcast kısayolları =====
    private static final long NEW_EPISODE_WINDOW_MS = 7L * 24 * 60 * 60 * 1000;
    /** F9: "Devam et" için en az dinlenmiş ve en az kalan süre. */
    private static final long RESUME_MIN_POSITION_MS = 30_000L;
    private static final long RESUME_MIN_REMAINING_MS = 60_000L;
    /** F5: NPR kısayolunda bölümün en az bu kadar eski olması (metin yayımlanmış olsun). */
    private static final long NPR_TRANSCRIPT_DELAY_MS = 24L * 60 * 60 * 1000;
    private View regionScroll;
    private ChipGroup regionChipGroup;
    /** "" = Tümü. */
    private String selectedRegion = "";
    /** Listede "Son çalınan" olarak gösterilen istasyon URL'si (değişince liste yenilenir). */
    @Nullable private String shownRecentUrl;
    /** Dizi id → bölümler (yeniden eskiye). */
    private final Map<String, List<Episode>> episodesByShow = new HashMap<>();
    @Nullable private Map<String, EpisodeState> podcastStates;
    @Nullable private String shownUserLevel;
    /** Son canlı yayındaki istasyon; liste yalnız bu değişince yenilenir (saniyelik yayında değil). */
    @Nullable private String lastLiveStationUrl;
    /** Son yayında bölüm modu mu; bölüm kimlikleri "Oynatıcı ve metin" düğmesi için. */
    private boolean episodeMode = false;
    private boolean lastIsPlaying = false;
    private long lastEpisodePositionMs = 0L;
    @Nullable private String currentShowId;
    /** Bölüm modunda Bugün kartının "kalan" satırının yerine geçen kredi satırı (null ⇒ kalan süre). */
    @Nullable private String episodeCreditLine;
    @Nullable private String currentEpisodeId;

    /** Bu onResume döngüsünde servisten durum broadcast'i alındı mı (DB sonucunun üzerine yazmasını engeller). */
    private boolean hasServiceState = false;
    @Nullable private String shownDateKey;
    @Nullable private Boolean lastGoalReached;
    /** Son yüklenen seri değeri; -1 = henüz yüklenmedi. */
    private int lastStreak = -1;
    /** Bugün hedefe ulaşıldı mı (broadcast'ten, yoksa DB'den). K7 seri metni için. */
    private boolean todayReached = false;
    /** V2c: son broadcast'teki istasyon (auto-play'de çift başlatmayı önler). */
    @Nullable private String lastBroadcastStationUrl;

    /** Y8: Activity açıkken gece yarısında Bugün kartını (ilerleme, hedef, seri) yeniler. */
    private final Handler midnightHandler = new Handler(Looper.getMainLooper());
    private final Runnable midnightRunnable = new Runnable() {
        @Override
        public void run() {
            hasServiceState = false;
            lastGoalReached = null;
            todayReached = false;
            String today = DateKeys.today();
            loadWordCounts(); // Tur 6: gün değişince tekrar sayısı değişir
            shownDateKey = today;
            // T11: store'un uygulama geneli filtresi de bugüne yükselir (dünün geç yayınları yok sayılır).
            PlaybackStateStore.get(MainActivity.this).advanceDateFilter(today);
            loadTodayFromDb(preferenceHelper.getGoalFor(today));
            loadStreak();
            scheduleMidnightRefresh();
        }
    };

    /**
     * D5: saat / saat dilimi değişince gösterilen gün sıfırlanır; aksi halde geri alınan saatte
     * servisin (daha eski) date_key'li yayınları T5 filtresine takılıp ekranı dondurur.
     */
    private final BroadcastReceiver timeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (!Intent.ACTION_TIME_CHANGED.equals(action)
                    && !Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
                return;
            }
            shownDateKey = null;
            midnightRunnable.run();
            requestServiceState();
        }
    };

    /**
     * T11: {@link PlaybackStateStore} gözlemcisi (eski stateReceiver'ın gövdesi). Uygulama geneli eski date_key
     * filtresi store'da; buradaki ekran-yerel kontrol gece yarısı yenilemesi (Y8) ve saat değişimi (D5) ile
     * sıfırlanan {@link #shownDateKey}'e göre çalışır ve eski davranışı aynen korur.
     */
    private void onState(@NonNull PlaybackSnapshot snapshot) {
        // EMPTY = servisten henüz yayın yok: DB'den yüklenen değerler kalır (hasServiceState işaretlenmez).
        if (!snapshot.hasServiceState()) return;
        String dateKey = snapshot.getDateKey();
        // T5: gösterilen günden eski bir güne ait (geç gelmiş) yayın yok sayılır.
        if (dateKey != null && shownDateKey != null && dateKey.compareTo(shownDateKey) < 0) return;
        hasServiceState = true;

        long millisPlayed = snapshot.getMillisPlayed();
        final String dayKey = dateKey != null ? dateKey : DateKeys.today();
        long dailyGoal = snapshot.getDailyGoal();
        if (dailyGoal <= 0) dailyGoal = preferenceHelper.getGoalFor(dayKey);
        boolean goalReached = snapshot.isGoalReached();
        boolean isPlaying = snapshot.isPlaying();
        String playerState = snapshot.getPlayerState();
        String stationUrl = snapshot.getStationUrl();

        episodeMode = snapshot.isEpisode();
        lastIsPlaying = isPlaying;
        // Bölüm modunda "kalan" satırı yerine kredi satırı: önce hesaplanır, satır saniyede bir kez yazılır.
        episodeCreditLine = episodeMode ? episodeCreditText(snapshot, playerState) : null;
        showProgress(millisPlayed, dailyGoal, goalReached, dayKey);
        sheet.bind(snapshot);
        if (episodeMode) {
            // Tur 4: bölüm modu. Şerit bölümü gösterir, sayaç tamamlanınca artar; istasyon satırı vurgulanmaz.
            showEpisodeCredit(snapshot, playerState);
            stationAdapter.setPlaybackState(stationUrl, false, RadioService.STATE_IDLE);
        } else {
            currentShowId = null;
            currentEpisodeId = null;
            stationAdapter.setPlaybackState(stationUrl, isPlaying, playerState);
            // "Son çalınan" bölümü yeni istasyona geçer (servis son istasyonu kaydetmiştir).
            if (stationUrl != null && !stationUrl.equals(shownRecentUrl)
                    && !stationUrl.equals(lastLiveStationUrl)) {
                lastLiveStationUrl = stationUrl;
                refreshStationList();
            }
        }
        lastBroadcastStationUrl = stationUrl;

        if (PlaybackLabels.takeNewCredit(this, snapshot)) {
            long creditMs = snapshot.getLastCreditMs();
            showSnackbar(getString(R.string.credit_added, TimeFormatter.formatShort(creditMs)),
                    Snackbar.LENGTH_LONG);
        }

        boolean refreshStreak = false;
        if (dateKey != null && !dateKey.equals(shownDateKey)) {
            shownDateKey = dateKey;
            refreshStreak = true;
        }
        if (lastGoalReached == null || lastGoalReached != goalReached) {
            lastGoalReached = goalReached;
            todayReached = goalReached;
            refreshStreak = true;
        }
        if (refreshStreak) loadStreak();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Adım 1 §6.3: açılış ekranı → gece modu → palet teması; hepsi super.onCreate'ten önce.
        // V5-9: yeniden kurulumda (palet değişimi recreate'i, döndürme) açılış ekranı zaten gösterilmez;
        // core-splashscreen'in decor dinleyicisi çubukları Zümrüt postSplashScreenTheme'e göre yeniden
        // kurduğu için yalnız ilk açılışta kurulur. Palet teması ThemeHelper.apply ile her durumda uygulanır.
        SplashScreen splash = savedInstanceState == null ? SplashScreen.installSplashScreen(this) : null;
        ThemeHelper.applyNightMode(this);
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        applyWindowBackground();
        // B2: core-splashscreen (Impl31) sistem çubuklarını postSplashScreenTheme'den (Zümrüt) yeniden
        // uygulayıp edge-to-edge'i eziyor (özellikle palet/mod değişimi sonrası recreate'te). Çubuklar
        // setContentView'dan sonra, onPostCreate'te, ilk karede ve açılış ekranı kalkarken yeniden düzeltilir.
        reapplyEdgeToEdge();
        getWindow().getDecorView().post(this::reapplyEdgeToEdge);
        if (splash != null) {
            splash.setOnExitAnimationListener(provider -> {
                provider.remove();
                reapplyEdgeToEdge();
            });
        }

        preferenceHelper = new PreferenceHelper(this);

        regionScroll = findViewById(R.id.regionScroll);
        regionChipGroup = findViewById(R.id.regionChipGroup);
        totalDailyTime = findViewById(R.id.totalDailyTime);
        goalLabelText = findViewById(R.id.goalLabelText);
        goalRemainingText = findViewById(R.id.goalRemainingText);
        streakText = findViewById(R.id.streakText);
        goalRing = findViewById(R.id.goalRing);
        goalRingText = findViewById(R.id.goalRingText);
        todayCard = findViewById(R.id.todayCard);
        wordsInboxRow = findViewById(R.id.wordsInboxRow);
        wordsDueRow = findViewById(R.id.wordsDueRow);
        wordsInboxRow.setOnClickListener(v -> startActivity(new Intent(this, InboxActivity.class)));
        wordsDueRow.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)));
        WordStore.changes().observe(this, n -> loadWordCounts());
        notifWarningText = findViewById(R.id.notifWarningText);
        stationRecyclerView = findViewById(R.id.stationRecyclerView);
        listBasePaddingBottom = stationRecyclerView.getPaddingBottom();

        // A9: üst çubuk — Takvim + Ayarlar
        MaterialToolbar toolbar = findViewById(R.id.mainToolbar);
        toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_calendar) {
                startActivity(new Intent(MainActivity.this, CalendarActivity.class));
                return true;
            } else if (id == R.id.action_settings) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                return true;
            } else if (id == R.id.action_notebook) {
                startActivity(new Intent(MainActivity.this, NotebookActivity.class));
                return true;
            } else if (id == R.id.action_inbox) {
                startActivity(new Intent(MainActivity.this, InboxActivity.class));
                return true;
            }
            return false;
        });

        // A10 + Faz B1: oynatıcı sayfası; mini her zaman görünür (boşta son istasyon). S6: radyoda gövdeye
        // dokunma sayfayı açar (boştaysa son istasyonu çalar + açar); ▶/❚❚ yalnız oynat/duraklat.
        sheet = new PlayerSheetController(this, false, true);
        sheet.setHost(new PlayerSheetController.Host() {
            @Override
            public void onPlayLastStation() {
                playLastStation();
            }

            @Override
            public void onOpenShow(@NonNull String showId) {
                // S18: ⋮ → Diziye git
                sheet.collapse();
                startActivity(EpisodeListActivity.intent(MainActivity.this, showId));
            }
        });
        sheet.setLayoutListener(this::updateListBottomPadding);

        // İstasyon listesi tek kaynaktan (H6)
        stationRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        // S6: istasyona dokunma çalar + sayfayı açar (zaten çalıyorsa yalnız açar).
        stationAdapter = new StationAdapter(station -> playStation(station, true));
        stationRecyclerView.setAdapter(stationAdapter);
        setupRegionChips();
        podcastShowAdapter = new PodcastShowAdapter(new PodcastShowAdapter.Listener() {
            @Override
            public void onOpenShow(@NonNull PodcastShow show) {
                startActivity(EpisodeListActivity.intent(MainActivity.this, show.id));
            }

            @Override
            public void onOpenEpisode(@NonNull PodcastShow show, @NonNull Episode episode) {
                // S17: sayfada çalar + açılır (aynı bölüm etkinse yalnız açar)
                sheet.playEpisode(show.id, episode.id);
            }
        });
        applyUserLevelOrder();
        setupTabs();

        applyInsets();

        // A10: Bugün kartı → takvim (üst çubuktaki ikonla iki yol)
        todayCard.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, CalendarActivity.class)));
        notifWarningText.setOnClickListener(v -> openNotificationSettings());

        maybeRequestNotificationPermission();

        // §3.3: force-stop sonrası silinen hatırlatma alarmını yeniden kurar (kapalıysa iptal eder).
        // V5: kanallar servis çalışmadan da oluşsun (ayarlar ekranı kanal önemini okuyabilsin).
        NotificationChannels.ensure(this);
        ReminderScheduler.sync(this);

        // T11: tek uygulama düzeyi alıcı (PlaybackStateStore); STARTED değilken teslim yok. onStart'ta gelen
        // son değeri (çoğunlukla EMPTY) onResume'daki showInitialState + requestRefresh eskisi gibi yeniden kurar.
        PlaybackStateStore.get(this).state().observe(this, this::onState);

        // §1.2: hatırlatma bildiriminin "Dinlemeye başla" eylemi. Döndürme / süreç geri yüklemesinde tekrar çalmaz.
        // S10: EXTRA_OPEN_PLAYER da tek kullanımlık (döndürmede sayfa durumunu CoordinatorLayout korur).
        if (savedInstanceState == null) {
            OpenRequest open = consumeOpenPlayer(getIntent());
            handleAutoPlay(getIntent());
            handlePlayFromSearch(getIntent());
            applyOpenRequest(open);
        } else {
            consumeOpenPlayer(getIntent());
            consumeAutoPlay(getIntent());
        }
    }

    @Override
    protected void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        reapplyEdgeToEdge();
    }

    /** B2: şeffaf sistem çubukları + doğru ikon rengi; inset'leri yeniden dağıtır. */
    private void reapplyEdgeToEdge() {
        if (isFinishing() || isDestroyed()) return;
        EdgeToEdge.enable(this);
        applyWindowBackground();
        ViewCompat.requestApplyInsets(getWindow().getDecorView());
    }

    /** V5-9: sistem çubuklarının arkasında kalan pencere zemini her zaman etkin paletin yüzey rengi. */
    private void applyWindowBackground() {
        int surface = com.google.android.material.color.MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorSurface, "window background");
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(surface));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) reapplyEdgeToEdge();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        OpenRequest open = consumeOpenPlayer(intent);
        handleAutoPlay(intent);
        handlePlayFromSearch(intent);
        applyOpenRequest(open);
    }

    /**
     * Tur 7: sesli arama ("BBC World Service çal", Asistan / Android Auto). Sorgu bir istasyon adına uyarsa o
     * istasyon, uymazsa son dinlenen (bölümse kaldığı yerden) çalar ve sayfa açılır. Tek kullanımlık.
     */
    private void handlePlayFromSearch(@Nullable Intent intent) {
        if (intent == null || !android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH.equals(intent.getAction())) {
            return;
        }
        intent.setAction(Intent.ACTION_MAIN);
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        String query = intent.getStringExtra(android.app.SearchManager.QUERY);
        java.util.List<Station> all = StationRepository.getStations();
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Station s : all) names.add(s.getName());
        int i = MediaIds.bestMatch(names, query);
        if (i >= 0) {
            playStation(all.get(i), true);
            return;
        }
        String episodeId = preferenceHelper.getLastEpisodeId();
        String showId = preferenceHelper.getLastShowId();
        if (PreferenceHelper.MEDIA_EPISODE.equals(preferenceHelper.getLastMediaType())
                && episodeId != null && showId != null) {
            PlaybackCommands.playEpisode(this, showId, episodeId);
            sheet.expand();
        } else {
            playLastStation();
        }
    }

    /** S10/S17: tek kullanımlık "oynatıcıyı aç" isteği (isteğe bağlı bölüm + autoplay). */
    private static final class OpenRequest {
        @Nullable final String showId;
        @Nullable final String episodeId;
        final boolean autoplay;

        OpenRequest(@Nullable String showId, @Nullable String episodeId, boolean autoplay) {
            this.showId = showId;
            this.episodeId = episodeId;
            this.autoplay = autoplay;
        }
    }

    /**
     * S10/S17: EXTRA_OPEN_PLAYER (+ bölüm kimlikleri, autoplay) varsa intent'ten siler; sayfa açılmalıysa istek
     * döner. Son uygulamalardan açılışta (LAUNCHED_FROM_HISTORY) null.
     */
    @Nullable
    private static OpenRequest consumeOpenPlayer(@Nullable Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) return null;
        String showId = intent.getStringExtra(EXTRA_OPEN_SHOW_ID);
        String episodeId = intent.getStringExtra(EXTRA_OPEN_EPISODE_ID);
        boolean autoplay = intent.getBooleanExtra(EXTRA_OPEN_AUTOPLAY, false);
        intent.removeExtra(EXTRA_OPEN_PLAYER);
        intent.removeExtra(EXTRA_OPEN_SHOW_ID);
        intent.removeExtra(EXTRA_OPEN_EPISODE_ID);
        intent.removeExtra(EXTRA_OPEN_AUTOPLAY);
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null;
        return new OpenRequest(showId, episodeId, autoplay);
    }

    private void applyOpenRequest(@Nullable OpenRequest open) {
        if (open == null) return;
        if (open.showId != null && open.episodeId != null) {
            sheet.openEpisode(open.showId, open.episodeId, open.autoplay);
        } else {
            sheet.expand();
        }
    }

    /** Boştaki mini'ye dokunma (A4-77): son istasyon (listede yoksa varsayılan) çalar + sayfa açılır. */
    private void playLastStation() {
        Station station = StationRepository.findByUrl(preferenceHelper.getLastStationUrl());
        if (station == null) station = StationRepository.getDefault();
        playStation(station, true);
    }

    /**
     * @param expand true: oynatıcı sayfası açılır (S6). Zaten çalan / bağlanan istasyonsa servise komut
     *               gönderilmez (handlePlayStation aynı URL'de toggle yapar) — yalnız sayfa açılır.
     */
    private void playStation(@NonNull Station station, boolean expand) {
        PlaybackSnapshot current = PlaybackStateStore.get(this).current();
        if (current.hasServiceState() && !current.isEpisode() && current.isPlayingIntent()) {
            Station playing = StationRepository.findByUrl(current.getStationUrl());
            if (playing != null && playing.getUrl().equals(station.getUrl())) {
                if (expand) sheet.expand();
                return;
            }
        }
        if (episodeMode && lastIsPlaying) {
            // Tur 4: radyo ve podcast birbirini dışlar; servis bölüm konumunu kaydeder.
            // V5-71: sayfa açılırken çapa mini'den alt düğme satırına geçer; Snackbar açılış
            // animasyonu (~300 ms) bittikten sonra gösterilir ki Uyku/Kapat'ı örtmesin.
            String pausedText = getString(R.string.podcast_paused_at,
                    TimeFormatter.formatMinSec(lastEpisodePositionMs));
            findViewById(R.id.mainRoot).postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) showSnackbar(pausedText, Snackbar.LENGTH_SHORT);
            }, 450);
        }
        Intent serviceIntent = new Intent(MainActivity.this, RadioService.class);
        serviceIntent.setAction(RadioService.ACTION_PLAY_STATION);
        serviceIntent.putExtra(RadioService.EXTRA_STATION_URL, station.getUrl());
        serviceIntent.putExtra(RadioService.EXTRA_STATION_NAME, station.getName());
        startForegroundServiceCompat(serviceIntent);
        if (expand) {
            // İyimser: yayın gelene kadar ad/rozet + "Bağlanıyor…"
            sheet.showPending(station);
            sheet.expandForStation();
        }
    }

    /** EXTRA_AUTO_PLAY varsa intent'ten siler; oynatılmalıysa true döner. */
    private static boolean consumeAutoPlay(@Nullable Intent intent) {
        if (intent == null || !intent.getBooleanExtra(ReminderScheduler.EXTRA_AUTO_PLAY, false)) {
            return false;
        }
        intent.removeExtra(ReminderScheduler.EXTRA_AUTO_PLAY);
        // Son uygulamalardan yeniden açılış: eski bildirim eylemi tekrar oynatmamalı.
        return (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
    }

    /** Son istasyonu (listede yoksa varsayılanı) ön planda ACTION_PLAY_STATION ile başlatır. */
    private void handleAutoPlay(@Nullable Intent intent) {
        if (!consumeAutoPlay(intent)) return;
        // V2a: hatırlatma bildirimi işini yaptı.
        NotificationManagerCompat.from(this).cancel(ReminderReceiver.NOTIFICATION_ID);
        Station station = StationRepository.findByUrl(preferenceHelper.getLastStationUrl());
        if (station == null) station = StationRepository.getDefault();
        // V2c: aynı istasyon zaten çalıyorsa yeniden bağlanma; yalnız durumu iste.
        // sessionActive canlı süreç durumudur (playWhenReady); Activity duraklatılmışken kaçan
        // broadcast'ler yüzünden bayat kalabilecek son broadcast yalnız istasyon eşleşmesi için kullanılır.
        boolean alreadyPlaying = RadioService.sessionActive
                && (lastBroadcastStationUrl == null || station.getUrl().equals(lastBroadcastStationUrl));
        if (alreadyPlaying) {
            requestServiceState();
        } else {
            playStation(station, false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Adım 1 §6.3: Ayarlar'da palet değiştiyse yeni temayla yeniden kur (onPause kayıtsız alıcıya dokunmaz).
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            // V5-12: recreate() ile yeniden kurulan pencere edge-to-edge'e dönmüyordu (kök görünüm
            // sistem çubuklarının arasında kalıyordu). Soğuk açılış yolu doğru çalıştığı için Activity
            // animasyonsuz olarak yeni bir örnekle değiştirilir; çalan oturum serviste olduğundan etkilenmez.
            Intent restart = new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            // S9: SavedState kaybolur; açık sayfa yeni örnekte de açık gelsin.
            if (sheet.isExpanded()) {
                restart.putExtra(EXTRA_OPEN_PLAYER, true);
                // V5-77: podcast görünümü yeni örnekte de (radyo titremesi olmadan)
                String showId = sheet.shownShowId();
                String episodeId = sheet.shownEpisodeId();
                if (showId != null && episodeId != null) {
                    restart.putExtra(EXTRA_OPEN_SHOW_ID, showId).putExtra(EXTRA_OPEN_EPISODE_ID, episodeId);
                }
            }
            finish();
            overridePendingTransition(0, 0);
            startActivity(restart);
            overridePendingTransition(0, 0);
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        receiversRegistered = true;
        // D5: korumalı sistem yayınları (yalnız sistem gönderebilir).
        IntentFilter timeFilter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        timeFilter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(this, timeChangeReceiver, timeFilter,
                ContextCompat.RECEIVER_EXPORTED);

        shownDateKey = null;
        hasServiceState = false;
        lastGoalReached = null;
        refreshStationList();
        applyUserLevelOrder();
        if (stationRecyclerView.getAdapter() == podcastShowAdapter) {
            loadLatestEpisodes(); // yalnız arşiv getirildiyse yeniden okur (listVersion)
            loadPodcastStates();
        }
        showInitialState();
        requestServiceState();
        loadStreak();
        scheduleMidnightRefresh();
        updateNotificationWarning();
        loadWordCounts();
        WordJobRunner.kick(this); // Tur 6: kota/ağ yüzünden bekleyen kelime işleri
    }

    /** Tur 6: gelen kutusu ve bugünkü tekrar sayıları (0 ise satır gizli). */
    private void loadWordCounts() {
        AppExecutors.diskIO().execute(() -> {
            WordDao dao = WordStore.dao(this);
            int inbox = dao.inboxCount();
            int due = dao.dueCount(DateKeys.today());
            runOnUiThread(() -> {
                if (isFinishing() || wordsInboxRow == null) return;
                wordsInboxRow.setVisibility(inbox > 0 ? View.VISIBLE : View.GONE);
                wordsInboxRow.setText(getResources().getQuantityString(R.plurals.today_inbox_line, inbox, inbox));
                wordsDueRow.setVisibility(due > 0 ? View.VISIBLE : View.GONE);
                wordsDueRow.setText(getResources().getQuantityString(R.plurals.today_due_line, due, due));
            });
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiversRegistered) {
            receiversRegistered = false;
            unregisterReceiver(timeChangeReceiver);
        }
        midnightHandler.removeCallbacks(midnightRunnable);
    }

    private void scheduleMidnightRefresh() {
        midnightHandler.removeCallbacks(midnightRunnable);
        Calendar next = Calendar.getInstance();
        next.add(Calendar.DAY_OF_MONTH, 1);
        next.set(Calendar.HOUR_OF_DAY, 0);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 1);
        next.set(Calendar.MILLISECOND, 0);
        long delay = Math.max(1000L, next.getTimeInMillis() - System.currentTimeMillis());
        midnightHandler.postDelayed(midnightRunnable, delay);
    }

    /** Broadcast gelmeden önce: mini oynatıcıda son istasyon, prefs'teki hedef ve DB'deki bugünkü ilerleme (H10, U6). */
    private void showInitialState() {
        episodeCreditLine = null;
        // K9: servisle aynı kural — listede olmayan kayıtlı URL ⇒ varsayılan istasyon.
        Station last = StationRepository.findByUrl(preferenceHelper.getLastStationUrl());
        if (last == null) last = StationRepository.getDefault();
        // S9 (A5-77): store'da servis durumu varsa sayfa/mini boşa çekilmez (Ayarlar/Takvim dönüşünde
        // açık sayfada "boşta" titremesi olmasın); yenileme yanıtı zaten gelecek.
        boolean liveState = PlaybackStateStore.get(this).current().hasServiceState();
        if (!liveState) sheet.showIdle(last);

        final String today = DateKeys.today();
        shownDateKey = today;

        final long dailyGoal = preferenceHelper.getGoalFor(today);
        showProgress(0L, dailyGoal, false, today);
        if (!liveState) {
            stationAdapter.setPlaybackState(last.getUrl(), false, RadioService.STATE_IDLE);
            episodeMode = false;
        }
        loadTodayFromDb(dailyGoal);
    }

    // ===== Tur 4: sekmeler =====

    private void setupTabs() {
        TabLayout tabs = findViewById(R.id.mainTabs);
        int saved = preferenceHelper.getMainTab();
        int initial = saved == TAB_PODCAST ? TAB_PODCAST : TAB_RADIO;
        TabLayout.Tab tab = tabs.getTabAt(initial);
        if (tab != null) tab.select();
        showTab(initial);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                preferenceHelper.setMainTab(t.getPosition());
                showTab(t.getPosition());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) {
                // Yok
            }

            @Override
            public void onTabReselected(TabLayout.Tab t) {
                stationRecyclerView.smoothScrollToPosition(0);
            }
        });
    }

    private void showTab(int position) {
        if (position == TAB_PODCAST) {
            regionScroll.setVisibility(View.GONE);
            stationRecyclerView.setAdapter(podcastShowAdapter);
            loadLatestEpisodes();
            loadPodcastStates();
        } else {
            regionScroll.setVisibility(View.VISIBLE);
            stationRecyclerView.setAdapter(stationAdapter);
            scrollToSelectedChip();
        }
    }

    // ===== Tur 4c: bölge chip'leri ve istasyon listesi =====

    /**
     * "Tümü" + StationRepository.filterGroups() sırasıyla tek seçimli chip'ler; seçim prefs'te.
     * Tur 4d K13: Afrika ve Asya tek chip ("afas"); eski "af"/"as" tercihi PreferenceHelper'da göç eder.
     */
    private void setupRegionChips() {
        String saved = preferenceHelper.getStationRegion();
        List<String> groups = StationRepository.filterGroups();
        selectedRegion = saved != null && groups.contains(saved) ? saved : "";
        regionChipGroup.removeAllViews();
        addRegionChip("", R.string.region_all);
        for (String group : groups) addRegionChip(group, StationAdapter.regionLabel(group));
        regionChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            View chip = group.findViewById(checkedIds.get(0));
            Object tag = chip != null ? chip.getTag() : null;
            String region = tag instanceof String ? (String) tag : "";
            if (region.equals(selectedRegion)) return;
            selectedRegion = region;
            preferenceHelper.setStationRegion(region);
            refreshStationList();
            stationRecyclerView.scrollToPosition(0);
        });
        scrollToSelectedChip();
    }

    private void addRegionChip(@NonNull String region, int labelRes) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.item_region_chip, regionChipGroup, false);
        chip.setId(View.generateViewId());
        chip.setTag(region);
        chip.setText(labelRes);
        regionChipGroup.addView(chip);
        if (region.equals(selectedRegion)) chip.setChecked(true);
    }

    /** G8: seçili bölge chip'i (ör. sondaki "Afrika ve Asya") açılışta ve sekmeye dönüşte görünür alana kaydırılır. */
    private void scrollToSelectedChip() {
        regionScroll.post(() -> {
            View chip = regionChipGroup.findViewById(regionChipGroup.getCheckedChipId());
            if (chip == null) return;
            int margin = Math.round(16 * getResources().getDisplayMetrics().density);
            int left = chip.getLeft() + regionChipGroup.getLeft();
            int right = chip.getRight() + regionChipGroup.getLeft();
            int x = regionScroll.getScrollX();
            int width = regionScroll.getWidth();
            if (left - margin < x) {
                regionScroll.scrollTo(Math.max(0, left - margin), 0);
            } else if (right + margin > x + width) {
                regionScroll.scrollTo(right + margin - width, 0);
            }
        });
    }

    /** Seçili bölgeye göre listeyi kurar; "Tümü"de bölge başlıkları ve en üstte "Son çalınan". */
    private void refreshStationList() {
        boolean all = selectedRegion.isEmpty();
        String lastUrl = preferenceHelper.getLastStationUrl();
        Station recent = all ? StationRepository.findByUrl(lastUrl) : null;
        // findByUrl eski CBC adresini yeni istasyona eşler; karşılaştırma gösterilen URL ile yapılır.
        shownRecentUrl = recent != null ? recent.getUrl() : lastUrl;
        stationAdapter.setStations(all ? StationRepository.byRegion(null)
                : StationRepository.byFilter(selectedRegion), all, recent);
    }

    // ===== Tur 4c: podcast sekmesi =====

    /** Seviye tercihi değiştiyse (Ayarlar) grup sırasını yeniden kurar. */
    private void applyUserLevelOrder() {
        String level = preferenceHelper.getUserLevel();
        if (level == null) level = "";
        if (level.equals(shownUserLevel)) return;
        shownUserLevel = level;
        podcastShowAdapter.setShows(PodcastCatalog.all(), PodcastCatalog.groupOrder(level),
                PodcastShowAdapter.userGroupFor(level));
    }

    /**
     * Her dizinin bölümlerini yükler: önce önbellek, eskiyse ağ (PodcastRepository networkIO'da,
     * aynı anda en çok 2 istek). Callback iki kez gelebilir (önbellek, ardından ağ).
     */
    private void loadLatestEpisodes() {
        PodcastRepository repo = PodcastRepository.get(this);
        if (podcastLatestLoaded && podcastListVersion == repo.listVersion()) return;
        podcastLatestLoaded = true;
        podcastListVersion = repo.listVersion();
        for (PodcastShow show : PodcastCatalog.all()) {
            final String id = show.id;
            repo.loadEpisodes(id, false, (data, fromCache, error) -> {
                if (isFinishing()) return;
                if (data == null || data.isEmpty()) {
                    if (error != null) {
                        podcastShowAdapter.setFailed(id);
                        podcastLatestLoaded = false; // bir sonraki gösterimde tekrar dene
                    }
                    return;
                }
                List<Episode> sorted = new ArrayList<>(data);
                Collections.sort(sorted, (a, b) -> Long.compare(b.pubDateMillis, a.pubDateMillis));
                episodesByShow.put(id, sorted);
                updateShowInfo(id);
            });
        }
    }

    /** "Devam et" ve "Yeni" rozeti bölüm durumlarına bağlı; oynatıcıdan dönünce yenilenir. */
    private void loadPodcastStates() {
        PodcastRepository.get(this).loadStates((data, fromCache, error) -> {
            if (isFinishing() || data == null) return;
            podcastStates = data;
            for (String id : episodesByShow.keySet()) updateShowInfo(id);
        });
    }

    private void updateShowInfo(@NonNull String showId) {
        List<Episode> sorted = episodesByShow.get(showId);
        if (sorted == null || sorted.isEmpty()) return;
        long now = System.currentTimeMillis();
        // F5: NPR metni yayından birkaç saat sonra çıkar; kısayol 24 saatten eski en yeni bölümü seçer.
        PodcastShow show = PodcastCatalog.find(showId);
        boolean npr = show != null && PodcastShow.SOURCE_NPR.equals(show.source);
        Episode latest = null;
        for (Episode e : sorted) {
            if (!e.hasTranscript()) continue;
            if (npr && e.pubDateMillis > 0 && now - e.pubDateMillis < NPR_TRANSCRIPT_DELAY_MS) continue;
            latest = e;
            break;
        }
        if (latest == null) latest = sorted.get(0);

        Episode resume = null;
        boolean isNew = false;
        Map<String, EpisodeState> states = podcastStates;
        if (states != null) {
            // F9: aday = konum ≥ 30 sn VE kalan ≥ 60 sn (süre bilinmiyorsa yalnız konum) VE hiç tamamlanmamış.
            // En son dinlenen (lastPlayedAt) seçilir; eşitlikte (ör. eski kayıtlarda 0) yayın tarihi yeni olan.
            // Liste yeniden eskiye sıralı olduğundan yalnız daha büyük lastPlayedAt seçimi değiştirir.
            long bestPlayedAt = -1L;
            for (Episode e : sorted) {
                EpisodeState st = states.get(e.id);
                if (st == null || st.everCompleted || st.positionMs < RESUME_MIN_POSITION_MS) continue;
                long dur = e.durationMs > 0 ? e.durationMs : st.durationMs;
                if (dur > 0 && dur - st.positionMs < RESUME_MIN_REMAINING_MS) continue;
                if (st.lastPlayedAt > bestPlayedAt) {
                    bestPlayedAt = st.lastPlayedAt;
                    resume = e;
                }
            }
            Episode newest = sorted.get(0);
            long age = now - newest.pubDateMillis;
            isNew = newest.pubDateMillis > 0 && age >= 0 && age <= NEW_EPISODE_WINDOW_MS
                    && states.get(newest.id) == null;
        }
        ShowProgress progress = states != null ? ShowProgress.compute(sorted, states) : null;
        podcastShowAdapter.setInfo(showId, new PodcastShowAdapter.ShowInfo(latest, resume, isNew, progress));
    }

    // ===== Tur 4: bölüm modunda Bugün kartındaki kredi satırı =====

    /** Bölüm kimliklerini tutar; Bugün kartının "kalan" satırına kredi bilgisini yazar (eski üst kart kuralı). */
    private void showEpisodeCredit(@NonNull PlaybackSnapshot snapshot, @Nullable String state) {
        currentShowId = snapshot.getShowId();
        currentEpisodeId = snapshot.getEpisodeId();
        lastEpisodePositionMs = snapshot.getPositionMs();
    }

    /** Bugün kartında "kalan" yerine gösterilecek kredi satırı; yoksa null. */
    @Nullable
    private String episodeCreditText(@NonNull PlaybackSnapshot snapshot, @Nullable String state) {
        // V6-05: oturum kapandıysa (idle) kredi satırı gösterilmez; showProgress'in "kalan" metni kalır.
        // V7-27: kullanıcı kapattı, servis STOP süresini dolduruyor (5 sn): oturum kapanmış sayılır.
        if (RadioService.STATE_IDLE.equals(state) || snapshot.isStopPending()) return null;
        // Kalan süre satırı yerine kredi bilgisi: "Bitince +6 dk eklenecek" ya da günlük sınır
        String credit = null;
        long pending = snapshot.getPendingCreditMs();
        if (RadioService.CREDIT_BLOCKED_LIMIT.equals(snapshot.getCreditBlocked())) {
            credit = getString(R.string.credit_limit);
        } else if (pending > 0 && RadioService.STATE_COMPLETED.equals(state)) {
            credit = getString(R.string.credit_not_enough, TimeFormatter.formatShort(pending)); // Q1
        } else if (pending > 0) {
            credit = getString(R.string.credit_pending, TimeFormatter.formatShort(pending));
        }
        return credit;
    }

    /** Bugünkü ilerlemeyi DB'den yükler; bu arada servisten broadcast geldiyse sonuç yok sayılır. */
    private void loadTodayFromDb(final long dailyGoal) {
        final String today = DateKeys.today();
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            ListeningLog log = AppDatabase.getInstance(appContext).listeningDao().getLogByDate(today);
            final long played = log != null ? log.durationMillis : 0L;
            final boolean reached = log != null && (log.isGoalReached || played >= dailyGoal);
            runOnUiThread(() -> {
                if (hasServiceState || isFinishing()) return;
                showProgress(played, dailyGoal, reached, today);
                todayReached = reached;
                renderStreak();
            });
        });
    }

    /** T11: ACTION_REQUEST_STATE store üzerinden (arka plan kısıtında DB'den yüklenen değerler kalır). */
    private void requestServiceState() {
        PlaybackStateStore.get(this).requestRefresh(this);
    }

    private void startForegroundServiceCompat(Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    /** @param dayKey ilerlemenin ait olduğu gün (hafta sonu etiketi için). */
    private void showProgress(long played, long goal, boolean goalReached, @NonNull String dayKey) {
        // A10: "Bugün X / Y"; yüzde halkada, tutunca halka dolu + ✓
        // B12: kartta dakika hassasiyeti (saniye yalnız oynatıcıda); 1 dk altı "1 dk'dan az"
        String playedText = played > 0 && played < 60_000L
                ? getString(R.string.today_less_than_minute) : TimeFormatter.formatGoal(played);
        ViewUpdates.setText(totalDailyTime, getString(R.string.player_today, playedText, TimeFormatter.formatGoal(goal)));
        boolean reached = goalReached || played >= goal;
        int percent = StatsHelper.progressPercent(played, goal);
        int ringValue = reached ? 100 : percent;
        if (goalRing.getProgress() != ringValue) goalRing.setProgressCompat(ringValue, true);
        ViewUpdates.setText(goalRingText,
                reached ? getString(R.string.today_ring_done) : getString(R.string.today_ring_percent, percent));
        ViewCompat.setStateDescription(goalRing, reached ? getString(R.string.goal_reached_label)
                : getString(R.string.today_ring_state, percent));
        shownPercent = percent;
        shownGoalReached = reached;

        // C4: hedefe kalan süre (dakikaya yukarı yuvarlanır; son saniyelerde "0 dk" demez).
        String remaining;
        if (episodeCreditLine != null) {
            remaining = episodeCreditLine;
        } else if (reached) {
            remaining = getString(R.string.goal_reached_label);
        } else {
            remaining = getString(R.string.goal_remaining,
                    TimeFormatter.formatGoal(TimeFormatter.roundUpToMinute(goal - played)));
        }
        ViewUpdates.setText(goalRemainingText, remaining);
        goalRemainingText.setVisibility(View.VISIBLE);

        // Hafta sonu hedefi etkin günde etiket görünür ("Hedef: 2 sa (hafta sonu)"); diğer günlerde Y zaten yazıyor.
        boolean weekend = preferenceHelper.isWeekendGoalEnabled() && DateKeys.isWeekend(dayKey);
        ViewUpdates.setText(goalLabelText, getString(R.string.goal_label_weekend, TimeFormatter.formatGoal(goal)));
        goalLabelText.setVisibility(weekend ? View.VISIBLE : View.GONE);
        updateTodayDescription();
        // Faz B1 S4: sayfadaki hedef bloğu aynı değerlerden (saniyeli)
        sheet.showProgress(played, goal, goalReached, weekend);
    }

    /** TalkBack: kart tek odak — "Bugün 23 dk / 1 sa, yüzde 38. Hedefe 37 dk kaldı. 4 gün seri. …" */
    private void updateTodayDescription() {
        String cd = totalDailyTime.getText().toString();
        if (!shownGoalReached) cd = cd + ", " + getString(R.string.today_ring_state, shownPercent);
        // C5 (V6-11): parça noktalama ile bitiyorsa ikinci nokta eklenmez ("ulaşıldı!. 1 gün seri" olmasın).
        cd = PlaybackLabels.joinSentence(cd, goalRemainingText.getText());
        if (streakText.length() > 0) cd = PlaybackLabels.joinSentence(cd, streakText.getText());
        if (goalLabelText.getVisibility() == View.VISIBLE) {
            cd = PlaybackLabels.joinSentence(cd, PlaybackLabels.spoken(this, goalLabelText.getText()));
        }
        ViewUpdates.setContentDescription(todayCard, cd);
        ViewUpdates.setClickLabel(todayCard, getString(R.string.a11y_open_calendar));
    }

    private void loadStreak() {
        final Context appContext = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            final int streak = StatsHelper.loadStreak(appContext);
            runOnUiThread(() -> {
                lastStreak = streak;
                renderStreak();
            });
        });
    }

    /** K7: 0 ⇒ streak_none; >0 ve bugün ulaşılmadı ⇒ streak_at_risk; ulaşıldı ⇒ streak_label. */
    private void renderStreak() {
        if (lastStreak < 0) return;
        if (lastStreak == 0) {
            streakText.setText(R.string.streak_none);
        } else if (todayReached) {
            streakText.setText(getString(R.string.streak_label, lastStreak));
        } else {
            streakText.setText(getString(R.string.streak_at_risk, lastStreak));
        }
        sheet.setStreakText(streakText.getText());
        updateTodayDescription();
    }

    // ===== Adım 1 A8: edge-to-edge inset dağıtımı =====

    /**
     * Üst çubuk status bar (ve kesik) payını, yan kenarlar yatay payı, mini oynatıcı nav bar payını alır;
     * liste alt dolgusu mini oynatıcının üstünde biter (son satır şeridin altında kalmaz).
     */
    private void applyInsets() {
        View appBar = findViewById(R.id.mainAppBar);
        View content = findViewById(R.id.mainContent);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            appBar.setPadding(0, bars.top, 0, 0);
            content.setPadding(bars.left, 0, bars.right, 0);
            sheet.setSystemInsets(bars.left, bars.top, bars.right, bars.bottom);
            navBarInset = bars.bottom;
            updateListBottomPadding();
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void updateListBottomPadding() {
        // A5-72: sayfa match_parent; dolgu peek'ten (mini + nav bar) hesaplanır
        int bottom = sheet.isShown()
                ? Math.max(sheet.collapsedHeight(), navBarInset) : navBarInset;
        int target = listBasePaddingBottom + bottom;
        if (stationRecyclerView.getPaddingBottom() == target) return;
        stationRecyclerView.setPadding(stationRecyclerView.getPaddingLeft(), stationRecyclerView.getPaddingTop(),
                stationRecyclerView.getPaddingRight(), target);
    }

    /** Snackbar mini oynatıcının üstünde açılır. */
    private void showSnackbar(@NonNull String text, int duration) {
        Snackbar bar = Snackbar.make(findViewById(R.id.mainRoot), text, duration);
        View anchor = sheet.snackbarAnchor();
        if (anchor != null) bar.setAnchorView(anchor);
        bar.show();
    }

    // ===== Bildirim izni (T1, T10) =====

    /** API 33+: izin yoksa ve daha önce sorulmadıysa gerekçe diyaloğu olmadan bir kez sorar. */
    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        if (preferenceHelper.wasNotificationPermissionAsked()) return;
        preferenceHelper.setNotificationPermissionAsked();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST_CODE);
    }

    /** Bildirimler kapalıysa (tüm API'lerde) kalıcı uyarı satırı gösterilir. */
    private void updateNotificationWarning() {
        boolean enabled = NotificationManagerCompat.from(this).areNotificationsEnabled();
        notifWarningText.setVisibility(enabled ? View.GONE : View.VISIBLE);
    }

    private void openNotificationSettings() {
        Uri packageUri = Uri.fromParts("package", getPackageName(), null);
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri);
        }
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
            } catch (ActivityNotFoundException ignored) {
                // Ayarlar ekranı açılamıyor; satır görünür kalır.
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            updateNotificationWarning();
        }
    }
}
