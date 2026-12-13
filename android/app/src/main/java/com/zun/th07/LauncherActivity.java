package com.zun.th07;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.system.Os;
import android.text.SpannableString;
import android.text.style.UnderlineSpan;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * TH095/TH10-style start screen: status of the game files, SAF import,
 * handedness / cheat-move options, a launcher language switch, and the start
 * button. The SDL activity is only reachable from here.
 */
public class LauncherActivity extends Activity {
    private static final String TAG = "th07";
    private static final String DATA_FILE = "th07.dat";
    private static final String BGM_FILE = "thbgm.dat";
    private static final String FONT_FILE = "msgothic.ttc";
    private static final String SITE_URL =
        "https://minadukitouka.github.io/touka-touhou-droid/";
    private static final int REQUEST_IMPORT = 1;

    private static final String PREFS = "port";
    private static final String KEY_LEFT_HANDED = "left_handed";
    private static final String KEY_CHEAT_MOVE = "cheat_move";
    private static final String KEY_GAME_LANGUAGE = "game_language";
    private static final String KEY_UI_LANGUAGE = "ui_language";
    private static final String[] UI_CODES = {"system", "zh", "ja", "en"};
    private static final String[] UI_NAMES = {"跟随系统", "中文", "日本語", "English"};
    private static final String[] GAME_CODES = {"jp", "zh", "en"};
    private static final String[] GAME_PACKS = {"", "th07_zh.dat", "th07_en.dat"};

    private File dataDirectory;
    private TextView status;
    private Button startButton;
    private Button handedButton;
    private Button cheatButton;
    private Button gameLanguageButton;
    private ProgressBar progress;
    private final List<Button> importButtons = new ArrayList<>();
    private String pendingImport;
    private boolean importing;

    @Override
    protected void attachBaseContext(Context base) {
        String code = base.getSharedPreferences(PREFS, MODE_PRIVATE)
            .getString(KEY_UI_LANGUAGE, "system");
        if (code == null || code.isEmpty() || code.equals("system")) {
            super.attachBaseContext(base);
            return;
        }
        Locale locale = new Locale(code);
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        super.attachBaseContext(base.createConfigurationContext(configuration));
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        String code = prefs().getString(KEY_UI_LANGUAGE, "system");
        if (code == null || code.equals("system")) {
            recreate();
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dataDirectory = getExternalFilesDir(null);
        setContentView(buildUi());
        refreshStatus();
        ensureBundledFont();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!importing) refreshStatus();
    }

    // ---------------------------------------------------------------- options

    private boolean isLeftHanded() {
        return prefs().getBoolean(KEY_LEFT_HANDED, false);
    }

    private void setLeftHanded(boolean value) {
        prefs().edit().putBoolean(KEY_LEFT_HANDED, value).apply();
        writeNativeConfig();
    }

    private boolean isCheatMove() {
        return prefs().getBoolean(KEY_CHEAT_MOVE, false);
    }

    private void setCheatMove(boolean value) {
        prefs().edit().putBoolean(KEY_CHEAT_MOVE, value).apply();
        writeNativeConfig();
    }

    private void writeNativeConfig() {
        String text = "left_handed=" + (isLeftHanded() ? 1 : 0) + "\n"
            + "cheat_move=" + (isCheatMove() ? 1 : 0) + "\n"
            + "language=" + GAME_CODES[gameLanguageIndex()] + "\n";
        if (dataDirectory != null) {
            writeText(new File(dataDirectory, "th07_port.cfg"), text);
        }
        writeText(new File(getFilesDir(), "th07_port.cfg"), text);
    }

    private void writeText(File file, String text) {
        try {
            File parent = file.getParentFile();
            if (parent != null) parent.mkdirs();
            try (OutputStream out = new FileOutputStream(file)) {
                out.write(text.getBytes("UTF-8"));
            }
        } catch (IOException error) {
            Log.e(TAG, "write config failed", error);
        }
    }

    private int uiLanguageIndex() {
        String code = prefs().getString(KEY_UI_LANGUAGE, "system");
        for (int i = 0; i < UI_CODES.length; i++) {
            if (UI_CODES[i].equals(code)) return i;
        }
        return 0;
    }

    private void showLanguageDialog() {
        String[] labels = new String[UI_NAMES.length];
        labels[0] = getString(R.string.language_system);
        for (int i = 1; i < labels.length; i++) labels[i] = UI_NAMES[i];
        new AlertDialog.Builder(this)
            .setTitle(R.string.language_title)
            .setSingleChoiceItems(labels, uiLanguageIndex(), (dialog, which) -> {
                prefs().edit().putString(KEY_UI_LANGUAGE, UI_CODES[which]).apply();
                dialog.dismiss();
                recreate();
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    private int gameLanguageIndex() {
        String code = prefs().getString(KEY_GAME_LANGUAGE, "jp");
        for (int i = 0; i < GAME_CODES.length; i++) {
            if (GAME_CODES[i].equals(code)) return i;
        }
        return 0;
    }

    private String gameLanguageName(int index) {
        switch (index) {
            case 1: return getString(R.string.game_lang_zh);
            case 2: return getString(R.string.game_lang_en);
            default: return getString(R.string.game_lang_jp);
        }
    }

    private boolean languagePackReady(int index) {
        if (index == 0) return true;
        String pack = GAME_PACKS[index];
        return bundledFile(pack);
    }

    private void showGameLanguageDialog() {
        final int current = gameLanguageIndex();
        String[] labels = new String[GAME_CODES.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = gameLanguageName(i);
            if (!languagePackReady(i)) {
                labels[i] = labels[i] + getString(R.string.language_pack_missing);
            }
        }
        new AlertDialog.Builder(this)
            .setTitle(R.string.game_language_title)
            .setSingleChoiceItems(labels, current, (dialog, which) -> {
                prefs().edit().putString(KEY_GAME_LANGUAGE, GAME_CODES[which]).apply();
                writeNativeConfig();
                dialog.dismiss();
                refreshStatus();
            })
            .setNegativeButton(R.string.cancel, null)
            .show();
    }

    // ---------------------------------------------------------------- data

    private boolean externalFileOk(String name) {
        if (dataDirectory == null) return false;
        File file = new File(dataDirectory, name);
        return file.isFile() && file.length() > 0;
    }

    private boolean bundledFile(String name) {
        AssetManager assets = getAssets();
        try {
            String[] names = assets.list("");
            return names != null && Arrays.asList(names).contains(name);
        } catch (IOException error) {
            return false;
        }
    }

    private boolean externalDataReady() {
        return externalFileOk(DATA_FILE) && externalFileOk(FONT_FILE);
    }

    private boolean bundledDataReady() {
        return bundledFile(DATA_FILE) && bundledFile(FONT_FILE);
    }

    private void refreshStatus() {
        if (status == null) return;

        StringBuilder text = new StringBuilder();
        if (dataDirectory != null) {
            text.append(getString(R.string.data_directory)).append('\n')
                .append(dataDirectory.getAbsolutePath()).append("\n\n");
        } else {
            text.append(getString(R.string.data_directory_unavailable)).append("\n\n");
        }

        appendFileStatus(text, DATA_FILE, false);
        appendFileStatus(text, BGM_FILE, true);
        appendFileStatus(text, FONT_FILE, false);

        text.append('\n');
        if (externalDataReady()) {
            text.append(getString(R.string.source_external));
        } else if (bundledDataReady()) {
            text.append(getString(R.string.source_bundled));
        } else {
            text.append(getString(R.string.source_missing));
        }

        if (!externalFileOk(BGM_FILE) && !bundledFile(BGM_FILE)) {
            text.append('\n').append(getString(R.string.bgm_missing_note));
        }
        int languageIndex = gameLanguageIndex();
        text.append('\n').append(getString(R.string.language_status,
            getString(languagePackReady(languageIndex)
                ? R.string.language_pack_ready : R.string.language_pack_missing_note)));

        status.setText(text.toString());
        boolean ready = externalDataReady() || bundledDataReady();
        startButton.setEnabled(ready && !importing);
        startButton.setAlpha(ready && !importing ? 1.0f : 0.45f);

        handedButton.setText(getString(R.string.handedness_card,
            getString(isLeftHanded() ? R.string.handedness_left : R.string.handedness_right)));
        cheatButton.setText(getString(R.string.cheat_card,
            getString(isCheatMove() ? R.string.cheat_on : R.string.cheat_off)));
        if (gameLanguageButton != null) {
            gameLanguageButton.setText(getString(R.string.game_language_card,
                gameLanguageName(languageIndex)));
        }

        for (Button button : importButtons) {
            button.setEnabled(!importing && dataDirectory != null);
        }
    }

    private void appendFileStatus(StringBuilder text, String name, boolean optional) {
        File file = dataDirectory == null ? null : new File(dataDirectory, name);
        text.append(name).append(": ");
        if (file != null && file.isFile() && file.length() > 0) {
            text.append(formatSize(file.length()));
        } else if (bundledFile(name)) {
            text.append(getString(name.equals(FONT_FILE)
                ? R.string.bundled_font_pending : R.string.bundled_file));
        } else {
            text.append(getString(optional ? R.string.missing_silent : R.string.missing));
        }
        text.append('\n');
    }

    private String formatSize(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private void ensureBundledFont() {
        if (dataDirectory == null || !bundledFile(FONT_FILE)) {
            return;
        }
        final File destination = new File(dataDirectory, FONT_FILE);
        final long expected = assetLength(FONT_FILE);
        if (destination.isFile() && (expected < 0 || destination.length() == expected)) {
            return;
        }
        new Thread(() -> {
            try {
                AssetManager assets = getAssets();
                File temporary = new File(dataDirectory, FONT_FILE + ".part");
                try (InputStream in = assets.open(FONT_FILE);
                     OutputStream out = new FileOutputStream(temporary)) {
                    copyLoop(in, out);
                }
                moveReplace(temporary, destination);
            } catch (Exception error) {
                Log.e(TAG, "font copy failed", error);
            }
            runOnUiThread(this::refreshStatus);
        }, "th07-font").start();
    }

    private long assetLength(String name) {
        try (AssetFileDescriptor descriptor = getAssets().openFd(name)) {
            return descriptor.getLength();
        } catch (IOException error) {
            return -1L;
        }
    }

    // ---------------------------------------------------------------- UI

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception error) {
            return "";
        }
    }

    private View buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(0xff101014);
        outer.setPadding(dp(12), dp(12), dp(12), dp(12));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff101014);
        outer.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(8), dp(4), dp(8), dp(16));
        scroll.addView(root, new ScrollView.LayoutParams(
            ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams iconParams =
            new LinearLayout.LayoutParams(dp(88), dp(88));
        iconParams.topMargin = dp(10);
        root.addView(icon, iconParams);

        TextView title = new TextView(this);
        title.setText("東方妖々夢\n～ Perfect Cherry Blossom");
        title.setTextColor(0xffeeeeee);
        title.setTextSize(22f);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(12), 0, 0);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText(getString(R.string.subtitle_format, versionName()));
        subtitle.setTextColor(0xff9a9aa8);
        subtitle.setTextSize(13f);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(4), 0, dp(14));
        root.addView(subtitle);

        // The launcher language sits under the subtitle and always says
        // "Language", so a player who cannot read the current locale can still
        // find it.
        Button language = button(getString(R.string.language_label));
        language.setOnClickListener(v -> showLanguageDialog());
        root.addView(language, fullWidth(dp(46)));

        gameLanguageButton = button("");
        gameLanguageButton.setOnClickListener(v -> showGameLanguageDialog());
        LinearLayout.LayoutParams gameLanguageParams = fullWidth(dp(46));
        gameLanguageParams.topMargin = dp(6);
        root.addView(gameLanguageButton, gameLanguageParams);

        status = new TextView(this);
        status.setTextColor(0xffcccccc);
        status.setTextSize(13f);
        status.setGravity(Gravity.START);
        status.setPadding(dp(10), dp(10), dp(10), dp(10));
        status.setTextIsSelectable(true);
        status.setBackground(cardBackground());
        root.addView(status, fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = fullWidth(dp(6));
        progressParams.topMargin = dp(4);
        root.addView(progress, progressParams);

        handedButton = button("");
        handedButton.setOnClickListener(v -> {
            setLeftHanded(!isLeftHanded());
            refreshStatus();
        });
        LinearLayout.LayoutParams handedParams = fullWidth(dp(46));
        handedParams.topMargin = dp(8);
        root.addView(handedButton, handedParams);

        cheatButton = button("");
        cheatButton.setOnClickListener(v -> {
            setCheatMove(!isCheatMove());
            refreshStatus();
        });
        LinearLayout.LayoutParams cheatParams = fullWidth(dp(46));
        cheatParams.topMargin = dp(6);
        root.addView(cheatButton, cheatParams);

        LinearLayout importCard = new LinearLayout(this);
        importCard.setOrientation(LinearLayout.VERTICAL);
        importCard.setBackground(cardBackground());
        importCard.setPadding(dp(10), dp(8), dp(10), dp(10));

        TextView importTitle = new TextView(this);
        importTitle.setText(R.string.import_section);
        importTitle.setTextColor(0xff9a9aa8);
        importTitle.setTextSize(12f);
        importCard.addView(importTitle);

        addImportButton(importCard, DATA_FILE, R.string.import_data);
        addImportButton(importCard, BGM_FILE, R.string.import_bgm);

        LinearLayout.LayoutParams cardParams = fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(10);
        root.addView(importCard, cardParams);

        Button recheck = button(getString(R.string.recheck));
        recheck.setOnClickListener(v -> refreshStatus());
        LinearLayout.LayoutParams recheckParams = fullWidth(dp(44));
        recheckParams.topMargin = dp(6);
        root.addView(recheck, recheckParams);

        TextView help = new TextView(this);
        help.setText(R.string.controls_help);
        help.setTextColor(0xff8f8f9c);
        help.setTextSize(12f);
        help.setPadding(dp(8), dp(14), dp(8), dp(4));
        root.addView(help);

        TextView site = new TextView(this);
        String siteLabel = getString(R.string.official_site);
        String siteText = siteLabel + "\n" + SITE_URL;
        SpannableString siteSpan = new SpannableString(siteText);
        siteSpan.setSpan(new UnderlineSpan(), siteLabel.length() + 1, siteText.length(), 0);
        site.setText(siteSpan);
        site.setTextColor(0xff7aa2ff);
        site.setTextSize(12f);
        site.setGravity(Gravity.CENTER);
        site.setPadding(dp(8), dp(12), dp(8), dp(8));
        site.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE_URL)));
            } catch (Exception ignored) {
            }
        });
        root.addView(site, fullWidth(LinearLayout.LayoutParams.WRAP_CONTENT));

        Button quit = button(getString(R.string.quit));
        quit.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams quitParams = fullWidth(dp(44));
        quitParams.topMargin = dp(2);
        root.addView(quit, quitParams);

        // Persistent bottom start button (TH08-style), pink instead of blue.
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0xff101014);
        bottom.setPadding(0, dp(8), 0, 0);

        startButton = new Button(this);
        startButton.setText(R.string.start_game);
        startButton.setAllCaps(false);
        startButton.setTextSize(18f);
        startButton.setTextColor(0xffffffff);
        GradientDrawable startBackground = new GradientDrawable();
        startBackground.setColor(0xffe08aa8);
        startBackground.setCornerRadius(dp(28));
        startButton.setBackground(startBackground);
        startButton.setOnClickListener(v -> startGame());
        bottom.addView(startButton, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));

        outer.addView(bottom, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return outer;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(14f);
        return button;
    }

    private LinearLayout.LayoutParams fullWidth(int height) {
        return new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, height);
    }

    private void addImportButton(LinearLayout card, final String name, int labelId) {
        Button button = button(getString(labelId));
        button.setOnClickListener(v -> pickFile(name));
        LinearLayout.LayoutParams params = fullWidth(dp(44));
        params.topMargin = dp(4);
        card.addView(button, params);
        importButtons.add(button);
    }

    private GradientDrawable cardBackground() {
        GradientDrawable card = new GradientDrawable();
        card.setColor(0xff2a2a34);
        card.setCornerRadius(dp(8));
        card.setStroke(1, 0xff444450);
        return card;
    }

    // ---------------------------------------------------------------- actions

    private void startGame() {
        if (!externalDataReady() && !bundledDataReady()) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.data_missing_title)
                .setMessage(R.string.data_missing_message)
                .setPositiveButton(R.string.ok, null)
                .show();
            return;
        }
        writeNativeConfig();
        startActivity(new Intent(this, PerfectCherryBlossom.class));
    }

    private void pickFile(String name) {
        if (importing || dataDirectory == null) return;
        pendingImport = name;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_IMPORT);
        } catch (Exception error) {
            showError(getString(R.string.import_failed), String.valueOf(error.getMessage()));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_IMPORT || resultCode != RESULT_OK || data == null ||
            data.getData() == null || pendingImport == null) {
            return;
        }
        importFile(data.getData(), pendingImport);
        pendingImport = null;
    }

    private void importFile(final Uri uri, final String name) {
        if (dataDirectory == null) return;
        importing = true;
        refreshStatus();
        progress.setVisibility(View.VISIBLE);
        status.setText(getString(R.string.importing, name));

        new Thread(() -> {
            final File destination = new File(dataDirectory, name);
            final File temporary = new File(dataDirectory, name + ".part");
            try {
                copyToFile(uri, temporary);
                moveReplace(temporary, destination);
            } catch (Exception error) {
                temporary.delete();
                Log.e(TAG, "import failed", error);
                runOnUiThread(() -> {
                    importing = false;
                    progress.setVisibility(View.GONE);
                    refreshStatus();
                    showError(getString(R.string.import_failed), String.valueOf(error.getMessage()));
                });
                return;
            }
            runOnUiThread(() -> {
                importing = false;
                progress.setVisibility(View.GONE);
                refreshStatus();
                Toast.makeText(this, getString(R.string.import_ok, name), Toast.LENGTH_SHORT).show();
            });
        }, "th07-import").start();
    }

    private void copyToFile(Uri uri, File destination) throws IOException {
        InputStream input = getContentResolver().openInputStream(uri);
        if (input == null) throw new IOException("openInputStream returned null");
        File parent = destination.getParentFile();
        if (parent != null) parent.mkdirs();
        try (InputStream in = input; OutputStream out = new FileOutputStream(destination)) {
            copyLoop(in, out);
        }
    }

    private void copyLoop(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[1 << 16];
        int count;
        while ((count = input.read(buffer)) > 0) {
            output.write(buffer, 0, count);
        }
    }

    private void moveReplace(File source, File destination) throws IOException {
        try {
            Os.rename(source.getAbsolutePath(), destination.getAbsolutePath());
        } catch (Exception atomicFailure) {
            if (destination.exists() && !destination.delete()) {
                throw new IOException("cannot replace " + destination);
            }
            if (!source.renameTo(destination)) {
                throw new IOException("cannot rename " + source);
            }
        }
    }

    private void showError(String title, String message) {
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.ok, null)
            .show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
