package com.example.radio_timer;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipDrawable;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Calendar;
import java.util.Locale;

public class SettingsActivity extends AppCompatActivity {

    private static final long MINUTE = 60_000L;
    private static final long HOUR = 3_600_000L;

    /** Chip id'leri ile hedef süreleri (ms) aynı sırada. */
    private static final int[] WEEKDAY_CHIP_IDS = {
            R.id.chip15m, R.id.chip30m, R.id.chip1h, R.id.chip2h, R.id.chip4h
    };
    private static final int[] WEEKEND_CHIP_IDS = {
            R.id.chipWe15m, R.id.chipWe30m, R.id.chipWe1h, R.id.chipWe2h, R.id.chipWe4h
    };
    private static final long[] CHIP_MILLIS = {
            15 * MINUTE, 30 * MINUTE, HOUR, 2 * HOUR, 4 * HOUR
    };

    private final DecimalFormat hoursFormat =
            new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.US));

    private PreferenceHelper preferenceHelper;
    private GoalEditor weekdayEditor;
    private GoalEditor weekendEditor;
    private TextView goalHeaderText;
    private MaterialSwitch weekendSwitch;
    private View weekendSection;

    private MaterialSwitch reminderSwitch;
    private TextView reminderTimeRow;
    /** Uyarı satırı: uygulama bildirimleri kapalı (izin) ya da hatırlatma kanalı kapalı (U6). */
    private TextView reminderPermissionText;
    /** Uyarı satırı kanal ayarına mı (true) yoksa uygulama bildirim ayarlarına mı götürür. */
    private boolean warningIsChannel = false;
    /** Kullanıcı hatırlatmayı açmak istedi ama izin yok / reddedildi. */
    private boolean permissionDenied = false;

    /**
     * T8: onCreate ile onResume arasında (ilk işaretleme ve döndürme sonrası durum geri yüklemesi)
     * chip / switch listener'ları tetiklense bile kayıt yapılmaz. Her iki chip grubunda geçerli.
     */
    private boolean suppressChipSave = true;
    /** Hatırlatma switch'i kodla değiştirilirken listener'ın akış başlatmasını engeller. */
    private boolean updatingReminderSwitch = false;
    /** Kullanıcı bildirim ayarlarına yönlendirildi; dönüşte izin verilmişse hatırlatma açılır. */
    private boolean pendingEnableFromSettings = false;

    // Tur 4: İndirilenler
    private TextView downloadsSummary;
    private Button downloadsDeleteAll;
    private MaterialSwitch wifiOnlySwitch;

    /** Tur 6: kelime kartları bölümü. */
    @Nullable private AiSettingsSection aiSection;

    /** Adım 1: bu Activity'nin uygulandığı palet (onResume'da değişmişse recreate). */
    private String appliedPalette;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && notificationsAllowed()) {
                    enableReminder();
                } else {
                    setReminderSwitchSilently(false);
                    permissionDenied = true;
                    updateReminderUi();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        appliedPalette = ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);

        // A8: kök üst/yan inset'leri alır; alt inset (gezinme çubuğu / klavye) kaydırma alanının
        // iç boşluğuna eklenir ki içerik çubuğun altına kayabilsin (clipToPadding=false).
        final View scroll = findViewById(R.id.settingsScroll);
        final int scrollBasePadding = scroll.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settingsRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, 0);
            scroll.setPadding(scroll.getPaddingLeft(), scroll.getPaddingTop(), scroll.getPaddingRight(),
                    scrollBasePadding + Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        preferenceHelper = new PreferenceHelper(this);
        suppressChipSave = true;

        goalHeaderText = findViewById(R.id.goalHeaderText);
        weekendSwitch = findViewById(R.id.weekendSwitch);
        weekendSection = findViewById(R.id.weekendSection);
        Button saveButton = findViewById(R.id.saveButton);

        weekdayEditor = new GoalEditor(findViewById(R.id.goalInput), findViewById(R.id.goalChipGroup),
                WEEKDAY_CHIP_IDS, millis -> persistGoal(false, millis));
        weekendEditor = new GoalEditor(findViewById(R.id.weekendGoalInput),
                findViewById(R.id.weekendChipGroup), WEEKEND_CHIP_IDS, millis -> persistGoal(true, millis));
        weekdayEditor.show(preferenceHelper.getWeekdayGoal());
        weekendEditor.show(preferenceHelper.getWeekendGoal());

        weekendSwitch.setChecked(preferenceHelper.isWeekendGoalEnabled());
        updateWeekendUi(weekendSwitch.isChecked());
        weekendSwitch.setOnCheckedChangeListener((button, checked) -> {
            updateWeekendUi(checked);
            if (suppressChipSave) return;
            preferenceHelper.setWeekendGoalEnabled(checked);
            recomputeToday();
        });

        // ===== Hatırlatma (C2) =====
        reminderSwitch = findViewById(R.id.reminderSwitch);
        reminderTimeRow = findViewById(R.id.reminderTimeRow);
        reminderPermissionText = findViewById(R.id.reminderPermissionText);

        reminderSwitch.setChecked(preferenceHelper.isReminderEnabled());
        reminderSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (updatingReminderSwitch || suppressChipSave) {
                updateReminderUi();
                return;
            }
            if (checked) {
                if (notificationsAllowed()) {
                    enableReminder();
                } else {
                    requestNotificationAccess();
                }
            } else {
                preferenceHelper.setReminderEnabled(false);
                ReminderScheduler.sync(getApplicationContext());
                permissionDenied = false;
                updateReminderUi();
            }
        });
        reminderTimeRow.setOnClickListener(v -> showTimePicker());
        reminderPermissionText.setOnClickListener(v -> {
            if (warningIsChannel) {
                openReminderChannelSettings();
            } else {
                pendingEnableFromSettings = true;
                openNotificationSettings();
            }
        });
        updateReminderUi();

        setupLevelChips();
        aiSection = new AiSettingsSection(this, preferenceHelper);
        setupThemeSection();
        setupAbout();

        // ===== İndirilenler (Tur 4) =====
        downloadsSummary = findViewById(R.id.downloadsSummary);
        downloadsDeleteAll = findViewById(R.id.downloadsDeleteAll);
        wifiOnlySwitch = findViewById(R.id.wifiOnlySwitch);
        wifiOnlySwitch.setChecked(preferenceHelper.isDownloadWifiOnly());
        wifiOnlySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppressChipSave) return;
            preferenceHelper.setDownloadWifiOnly(checked);
        });
        downloadsDeleteAll.setOnClickListener(v -> confirmDeleteAllDownloads());

        // U4: geri / üst geri ⇒ geçerli ve değişmiş girişler sessizce kaydedilir.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                autoSaveAndFinish();
            }
        });
        MaterialToolbar toolbar = findViewById(R.id.settingsToolbar);
        toolbar.setNavigationOnClickListener(v -> autoSaveAndFinish());
        saveButton.setOnClickListener(v -> saveGoal());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ThemeHelper.needsRecreate(this, appliedPalette)) {
            recreate();
            return;
        }
        suppressChipSave = false;
        if (aiSection != null) aiSection.refresh();

        // Döndürme sonrası switch durumları geri yüklenmiş olabilir; görünümü prefs ile hizala.
        updateWeekendUi(weekendSwitch.isChecked());
        if (pendingEnableFromSettings) {
            pendingEnableFromSettings = false;
            if (notificationsAllowed()) enableReminder();
        }
        if (notificationsAllowed()) permissionDenied = false;
        updateReminderUi();
        wifiOnlySwitch.setChecked(preferenceHelper.isDownloadWifiOnly());
        refreshDownloadsSummary();
    }

    // ===== Tema (Adım 1 A4) =====

    private static final int[] THEME_MODE_BUTTON_IDS = {
            R.id.themeModeSystem, R.id.themeModeLight, R.id.themeModeDark
    };
    private static final int[] THEME_MODES = {
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES
    };

    /**
     * Mod (segmented) + 11 palet chip'i. Programatik işaretleme kaydetmez (suppressChipSave).
     * Mod değişince AppCompat açık Activity'leri kendisi yeniden oluşturur; palet değişince bu
     * ekran recreate edilir, diğerleri onResume'da {@link ThemeHelper#needsRecreate} ile döner.
     */
    private void setupThemeSection() {
        MaterialButtonToggleGroup modeGroup = findViewById(R.id.themeModeGroup);
        int savedMode = preferenceHelper.getThemeMode();
        for (int i = 0; i < THEME_MODES.length; i++) {
            if (THEME_MODES[i] == savedMode) modeGroup.check(THEME_MODE_BUTTON_IDS[i]);
        }
        modeGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || suppressChipSave) return;
            for (int i = 0; i < THEME_MODE_BUTTON_IDS.length; i++) {
                if (THEME_MODE_BUTTON_IDS[i] != checkedId) continue;
                int mode = THEME_MODES[i];
                if (mode == preferenceHelper.getThemeMode()) return;
                preferenceHelper.setThemeMode(mode);
                AppCompatDelegate.setDefaultNightMode(mode);
                return;
            }
        });

        ChipGroup paletteGroup = findViewById(R.id.paletteChipGroup);
        paletteGroup.removeAllViews();
        int checkedId = View.NO_ID;
        for (String id : ThemeHelper.PALETTES) {
            Chip chip = createPaletteChip(id);
            paletteGroup.addView(chip);
            if (id.equals(appliedPalette)) checkedId = chip.getId();
        }
        if (checkedId != View.NO_ID) paletteGroup.check(checkedId);
        paletteGroup.setOnCheckedStateChangeListener((group, ids) -> {
            if (ids.isEmpty() || suppressChipSave) return;
            Object tag = group.findViewById(ids.get(0)).getTag();
            if (!(tag instanceof String) || tag.equals(appliedPalette)) return;
            preferenceHelper.setPalette((String) tag);
            recreate();
        });
    }

    /** Renk örnekli Filter chip: örnek = paletin kart zemini halkası içinde vurgu rengi. */
    private Chip createPaletteChip(String paletteId) {
        Chip chip = new Chip(this);
        chip.setChipDrawable(ChipDrawable.createFromAttributes(this, null, 0,
                com.google.android.material.R.style.Widget_Material3_Chip_Filter));
        chip.setId(View.generateViewId());
        chip.setTag(paletteId);
        // Kimlikler her oluşturmada değişir; durum geri yükleme yerine tercihten işaretlenir.
        chip.setSaveEnabled(false);
        String name = getString(ThemeHelper.nameFor(paletteId));
        chip.setText(name);
        chip.setContentDescription(getString(R.string.cd_palette_chip, name));
        chip.setCheckable(true);
        // B14: renk örneği seçiliyken de görünür; seçim kalın primary çerçeve + seçili zeminle
        // gösterilir (TalkBack "seçili" durumunu Chip'in checkable bilgisiyle okur).
        chip.setCheckedIconVisible(false);
        chip.setChipIcon(paletteSwatch(paletteId));
        chip.setChipIconVisible(true);
        styleSelection(chip, paletteId.equals(appliedPalette));
        chip.setOnCheckedChangeListener((button, checked) -> styleSelection(chip, checked));
        chip.setEnsureMinTouchTargetSize(true);
        return chip;
    }

    /** Seçili chip: 2dp primary çerçeve; diğerleri 1dp outline. */
    private void styleSelection(Chip chip, boolean selected) {
        float density = getResources().getDisplayMetrics().density;
        int color = MaterialColors.getColor(chip, selected
                ? androidx.appcompat.R.attr.colorPrimary
                : com.google.android.material.R.attr.colorOutline);
        chip.setChipStrokeColor(android.content.res.ColorStateList.valueOf(color));
        chip.setChipStrokeWidth((selected ? 2 : 1) * density);
    }

    private LayerDrawable paletteSwatch(String paletteId) {
        ContextThemeWrapper themed = new ContextThemeWrapper(this, ThemeHelper.styleFor(paletteId));
        // Palet temaları bu öznitelikleri her zaman tanımlar (eksikse MaterialColors açık hata verir).
        int container = MaterialColors.getColor(themed,
                com.google.android.material.R.attr.colorSurfaceContainerHighest, "palette swatch");
        int outline = MaterialColors.getColor(themed,
                com.google.android.material.R.attr.colorOutline, "palette swatch");
        int primary = MaterialColors.getColor(themed,
                androidx.appcompat.R.attr.colorPrimary, "palette swatch");
        float density = getResources().getDisplayMetrics().density;

        GradientDrawable outer = new GradientDrawable();
        outer.setShape(GradientDrawable.OVAL);
        outer.setColor(container);
        outer.setStroke(Math.max(1, Math.round(density)), outline);
        GradientDrawable inner = new GradientDrawable();
        inner.setShape(GradientDrawable.OVAL);
        inner.setColor(primary);

        LayerDrawable swatch = new LayerDrawable(new android.graphics.drawable.Drawable[]{outer, inner});
        int size = Math.round(18 * density);
        int inset = Math.round(4 * density);
        swatch.setLayerInset(1, inset, inset, inset, inset);
        outer.setSize(size, size);
        return swatch;
    }

    // ===== Hakkında (A12) =====

    private void setupAbout() {
        String version = "";
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (name != null) version = name;
        } catch (PackageManager.NameNotFoundException ignored) {
            // kendi paketimiz; olmaz
        }
        TextView versionText = findViewById(R.id.aboutVersion);
        versionText.setText(getString(R.string.about_version, version));
        TextView footer = findViewById(R.id.aboutFooter);
        footer.setText(getString(R.string.about_footer, version));
    }

    // ===== Seviyem (Tur 4c §4) =====

    /** Chip id'leri ile PreferenceHelper seviye değerleri aynı sırada ("" = Bilmiyorum). */
    private static final int[] LEVEL_CHIP_IDS = {
            R.id.chipLevelA2, R.id.chipLevelB1, R.id.chipLevelB2, R.id.chipLevelC1, R.id.chipLevelUnknown
    };
    private static final String[] LEVEL_VALUES = {"A2", "B1", "B2", "C1", ""};

    /** Kayıtlı seviyeyi işaretler; dokunuş anında kaydeder (programatik işaretleme kaydetmez). */
    private void setupLevelChips() {
        ChipGroup group = findViewById(R.id.levelChipGroup);
        String saved = preferenceHelper.getUserLevel();
        int checked = R.id.chipLevelUnknown;
        for (int i = 0; i < LEVEL_VALUES.length; i++) {
            if (LEVEL_VALUES[i].equals(saved)) checked = LEVEL_CHIP_IDS[i];
            if (!LEVEL_VALUES[i].isEmpty()) {
                findViewById(LEVEL_CHIP_IDS[i]).setContentDescription(
                        getString(R.string.cd_level_chip, LEVEL_VALUES[i]));
            }
        }
        group.check(checked);
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty() || suppressChipSave) return;
            for (int i = 0; i < LEVEL_CHIP_IDS.length; i++) {
                if (LEVEL_CHIP_IDS[i] == ids.get(0)) preferenceHelper.setUserLevel(LEVEL_VALUES[i]);
            }
        });
    }

    // ===== İndirilenler (Tur 4) =====

    private void refreshDownloadsSummary() {
        final Context app = getApplicationContext();
        AppExecutors.diskIO().execute(() -> {
            final int count = PodcastDownloads.count(app);
            final long bytes = PodcastDownloads.totalBytes(app);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (count > 0) {
                    downloadsSummary.setText(getString(R.string.dl_storage, count,
                            Formatter.formatShortFileSize(app, bytes)));
                } else {
                    downloadsSummary.setText(R.string.dl_storage_empty);
                }
                downloadsDeleteAll.setEnabled(count > 0);
            });
        });
    }

    private void confirmDeleteAllDownloads() {
        new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.dl_delete_all_confirm)
                .setPositiveButton(R.string.dl_delete_action, (d, w) -> {
                    final Context app = getApplicationContext();
                    AppExecutors.diskIO().execute(() -> {
                        PodcastDownloads.deleteAll(app);
                        runOnUiThread(this::refreshDownloadsSummary);
                    });
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        suppressChipSave = true;
    }

    // ===== Hedefler (C3) =====

    private void updateWeekendUi(boolean enabled) {
        weekendSection.setVisibility(enabled ? View.VISIBLE : View.GONE);
        goalHeaderText.setText(enabled ? R.string.settings_weekday_goal : R.string.settings_goal_header);
    }

    /** Gösterim: tam sayı ⇒ "4", ondalık ⇒ "2,5" / "0,25". */
    private String formatHours(long millis) {
        return hoursFormat.format(millis / (double) HOUR).replace('.', ',');
    }

    /** Saat cinsinden girişi ms'ye çevirir; virgül de kabul edilir. Geçersizse null. */
    private static Long parseMillis(String raw) {
        String text = raw.trim().replace(',', '.');
        if (text.isEmpty()) return null;
        try {
            double hours = Double.parseDouble(text);
            if (Double.isNaN(hours) || Double.isInfinite(hours)) return null;
            return Math.round(hours * HOUR);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Girişi doğrular; hatalıysa Toast gösterip null döner. */
    @Nullable
    private Long validate(@NonNull EditText input) {
        String inputText = input.getText().toString().trim();
        if (inputText.isEmpty()) {
            Toast.makeText(this, R.string.settings_error_empty, Toast.LENGTH_SHORT).show();
            return null;
        }
        Long millis = parseMillis(inputText);
        if (millis == null) {
            Toast.makeText(this, R.string.settings_error_format, Toast.LENGTH_SHORT).show();
            return null;
        }
        if (millis < PreferenceHelper.MIN_GOAL_MILLIS) {
            Toast.makeText(this, R.string.settings_error_min, Toast.LENGTH_SHORT).show();
            return null;
        }
        if (millis > PreferenceHelper.MAX_GOAL_MILLIS) {
            Toast.makeText(this, R.string.settings_error_max, Toast.LENGTH_SHORT).show();
            return null;
        }
        return millis;
    }

    private void saveGoal() {
        Long weekday = validate(weekdayEditor.input);
        if (weekday == null) {
            weekdayEditor.input.requestFocus();
            return;
        }
        boolean weekendEnabled = weekendSwitch.isChecked();
        Long weekend = null;
        if (weekendEnabled) {
            weekend = validate(weekendEditor.input);
            if (weekend == null) {
                weekendEditor.input.requestFocus();
                return;
            }
        }

        preferenceHelper.setWeekdayGoal(weekday);
        preferenceHelper.setWeekendGoalEnabled(weekendEnabled);
        if (weekend != null) preferenceHelper.setWeekendGoal(weekend);
        recomputeToday();
        Toast.makeText(this, getString(R.string.settings_saved,
                TimeFormatter.formatGoal(preferenceHelper.getGoalFor(DateKeys.today()))),
                Toast.LENGTH_SHORT).show();
        finish();
    }

    /** Doğrulama mesajı göstermeden: geçerli ve aralıktaysa ms, değilse null. */
    @Nullable
    private static Long parseValid(@NonNull EditText input) {
        Long millis = parseMillis(input.getText().toString());
        if (millis == null || millis < PreferenceHelper.MIN_GOAL_MILLIS
                || millis > PreferenceHelper.MAX_GOAL_MILLIS) {
            return null;
        }
        return millis;
    }

    /** U4: geçerli ve kayıtlı değerden farklı girişleri kaydeder; geçersizler sessizce atılır. */
    private void autoSaveAndFinish() {
        boolean changed = false;
        Long weekday = parseValid(weekdayEditor.input);
        if (weekday != null && weekday != preferenceHelper.getWeekdayGoal()) {
            preferenceHelper.setWeekdayGoal(weekday);
            changed = true;
        }
        if (weekendSwitch.isChecked()) {
            Long weekend = parseValid(weekendEditor.input);
            if (weekend != null && weekend != preferenceHelper.getWeekendGoal()) {
                preferenceHelper.setWeekendGoal(weekend);
                changed = true;
            }
        }
        if (changed) {
            recomputeToday();
            Toast.makeText(this, getString(R.string.settings_saved,
                    TimeFormatter.formatGoal(preferenceHelper.getGoalFor(DateKeys.today()))),
                    Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    /** Chip dokunuşu: ilgili hedefi kaydeder, bugünün bayrağını yeniden hesaplatır (Y1), Toast gösterir. */
    private void persistGoal(boolean weekend, long millis) {
        long stored;
        if (weekend) {
            preferenceHelper.setWeekendGoal(millis);
            stored = preferenceHelper.getWeekendGoal();
        } else {
            preferenceHelper.setWeekdayGoal(millis);
            stored = preferenceHelper.getWeekdayGoal();
        }
        recomputeToday();
        Toast.makeText(this, getString(R.string.settings_saved, TimeFormatter.formatGoal(stored)),
                Toast.LENGTH_SHORT).show();
    }

    /** §3.1: ayar değişince yalnız bugün yeniden değerlendirilir (bayrak yalnız yükselir). */
    private void recomputeToday() {
        final Context appContext = getApplicationContext();
        final String today = DateKeys.today();
        AppExecutors.diskIO().execute(() -> StatsHelper.recomputeGoalFlag(appContext, today));
    }

    private interface GoalPicked {
        void onPicked(long millis);
    }

    /** Bir giriş alanı + chip grubu çifti. Chip anında kaydeder; programatik işaretleme kaydetmez (T8). */
    private final class GoalEditor {
        final EditText input;
        final ChipGroup group;
        final int[] chipIds;
        /** Chip seçimi EditText'i doldururken TextWatcher'ın seçimi temizlemesini engeller. */
        boolean updatingFromChip = false;

        GoalEditor(EditText input, ChipGroup group, int[] chipIds, GoalPicked onPicked) {
            this.input = input;
            this.group = group;
            this.chipIds = chipIds;

            group.setOnCheckedStateChangeListener((g, checkedIds) -> {
                if (checkedIds.isEmpty() || updatingFromChip || suppressChipSave) return;
                int id = checkedIds.get(0);
                for (int i = 0; i < chipIds.length; i++) {
                    if (chipIds[i] == id) {
                        updatingFromChip = true;
                        input.setText(formatHours(CHIP_MILLIS[i]));
                        input.setSelection(input.getText().length());
                        updatingFromChip = false;
                        // K1: chip dokunuşu anında kaydeder, ekranı kapatmaz.
                        onPicked.onPicked(CHIP_MILLIS[i]);
                        break;
                    }
                }
            });

            input.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
                @Override
                public void afterTextChanged(Editable s) {
                    if (updatingFromChip) return;
                    Long millis = parseMillis(s.toString());
                    if (millis == null) {
                        group.clearCheck();
                    } else {
                        checkChipFor(millis);
                    }
                }
            });
        }

        /** Mevcut hedefi gereksiz ondalık olmadan gösterir ("4", "2,5"). */
        void show(long millis) {
            input.setText(formatHours(millis));
            checkChipFor(millis);
        }

        void checkChipFor(long millis) {
            for (int i = 0; i < CHIP_MILLIS.length; i++) {
                if (CHIP_MILLIS[i] == millis) {
                    if (group.getCheckedChipId() != chipIds[i]) {
                        updatingFromChip = true;
                        group.check(chipIds[i]);
                        updatingFromChip = false;
                    }
                    return;
                }
            }
            group.clearCheck();
        }
    }

    // ===== Hatırlatma (C2) =====

    private boolean notificationsAllowed() {
        return NotificationManagerCompat.from(this).areNotificationsEnabled();
    }

    private void enableReminder() {
        setReminderSwitchSilently(true);
        preferenceHelper.setReminderEnabled(true);
        ReminderScheduler.sync(getApplicationContext());
        permissionDenied = false;
        updateReminderUi();
    }

    /**
     * Bildirim izni / bildirimler kapalı: switch kapalı kalır, uyarı gösterilir.
     * API 33+'da izin hiç sorulmadıysa ya da sistem gerekçe gösterilebilir diyorsa (U6) sistem
     * diyaloğu; aksi halde ("bir daha sorma" / bildirimler elle kapatılmış) uygulamanın bildirim ayarları.
     */
    private void requestNotificationAccess() {
        setReminderSwitchSilently(false);
        permissionDenied = true;
        updateReminderUi();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED
                && (!preferenceHelper.wasNotificationPermissionAsked()
                        || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            preferenceHelper.setNotificationPermissionAsked();
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            pendingEnableFromSettings = true;
            openNotificationSettings();
        }
    }

    private void setReminderSwitchSilently(boolean checked) {
        updatingReminderSwitch = true;
        reminderSwitch.setChecked(checked);
        updatingReminderSwitch = false;
    }

    private void updateReminderUi() {
        String time = formatMinuteOfDay(preferenceHelper.getReminderMinuteOfDay());
        reminderTimeRow.setText(getString(R.string.settings_reminder_time, time));
        boolean enabled = reminderSwitch.isChecked();
        reminderTimeRow.setEnabled(enabled);
        reminderTimeRow.setAlpha(enabled ? 1f : 0.4f);
        updateReminderWarning();
    }

    /**
     * Uygulama bildirimleri kapalıysa izin uyarısı; açık ama "Günlük hatırlatma" kanalı kapalıysa
     * (önem NONE) kanal uyarısı (U6). İkisi de dokunulunca ilgili ayar ekranını açar.
     */
    private void updateReminderWarning() {
        boolean reminderOn = preferenceHelper.isReminderEnabled();
        if (!notificationsAllowed()) {
            if (permissionDenied || reminderOn) {
                warningIsChannel = false;
                reminderPermissionText.setText(R.string.settings_reminder_permission);
                reminderPermissionText.setVisibility(View.VISIBLE);
                return;
            }
        } else if (reminderOn && isReminderChannelBlocked()) {
            warningIsChannel = true;
            reminderPermissionText.setText(R.string.settings_reminder_channel_off);
            reminderPermissionText.setVisibility(View.VISIBLE);
            return;
        }
        reminderPermissionText.setVisibility(View.GONE);
    }

    private boolean isReminderChannelBlocked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false;
        NotificationChannelCompat channel = NotificationManagerCompat.from(this)
                .getNotificationChannelCompat(NotificationChannels.REMINDER);
        return channel != null && channel.getImportance() == NotificationManagerCompat.IMPORTANCE_NONE;
    }

    private void openReminderChannelSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            openNotificationSettings();
            return;
        }
        Intent intent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        intent.putExtra(Settings.EXTRA_CHANNEL_ID, NotificationChannels.REMINDER);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            openNotificationSettings();
        }
    }

    private String formatMinuteOfDay(int minuteOfDay) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        c.set(Calendar.MINUTE, minuteOfDay % 60);
        return DateFormat.getTimeFormat(this).format(c.getTime());
    }

    private void showTimePicker() {
        if (!reminderSwitch.isChecked()) return;
        int minute = preferenceHelper.getReminderMinuteOfDay();
        new TimePickerDialog(this, (view, hourOfDay, min) -> {
            preferenceHelper.setReminderMinuteOfDay(hourOfDay * 60 + min);
            ReminderScheduler.sync(getApplicationContext());
            updateReminderUi();
        }, minute / 60, minute % 60, DateFormat.is24HourFormat(this)).show();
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
                pendingEnableFromSettings = false;
            }
        }
    }
}
