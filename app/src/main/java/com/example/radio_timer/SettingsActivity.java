package com.example.radio_timer;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.chip.ChipGroup;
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
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settingsRoot), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.ime());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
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
        findViewById(R.id.btnBack).setOnClickListener(v -> autoSaveAndFinish());
        saveButton.setOnClickListener(v -> saveGoal());
    }

    @Override
    protected void onResume() {
        super.onResume();
        suppressChipSave = false;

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
