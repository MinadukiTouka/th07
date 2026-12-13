package com.zun.th07;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.AssetManager;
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

/**
 * TH10/TH08/TH095-style start screen: show the data status, let the player
 * import the three original files, then start the SDL activity.
 *
 * The public build reads th07.dat / thbgm.dat / msgothic.ttc from this app's
 * external files directory (the same path SDL_GetAndroidExternalStoragePath
 * returns). A personal "-full" build carries them in assets instead, so a
 * bundled font/data pair also enables the start button.
 */
public class LauncherActivity extends Activity {
    private static final String TAG = "th07";
    private static final String DATA_FILE = "th07.dat";
    private static final String BGM_FILE = "thbgm.dat";
    private static final String FONT_FILE = "msgothic.ttc";
    private static final String SITE_URL =
        "https://minadukitouka.github.io/touka-touhou-droid/";
    private static final int REQUEST_IMPORT = 1;

    private File dataDirectory;
    private TextView status;
    private Button startButton;
    private ProgressBar progress;
    private final List<Button> importButtons = new ArrayList<>();
    private String pendingImport;
    private boolean importing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dataDirectory = getExternalFilesDir(null);
        setContentView(buildUi());
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!importing) refreshStatus();
    }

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

        if (!externalFileOk(BGM_FILE)) {
            text.append('\n').append(getString(R.string.bgm_missing_note));
        }

        status.setText(text.toString());
        boolean ready = externalDataReady() || bundledDataReady();
        startButton.setEnabled(ready);
        startButton.setAlpha(ready ? 1.0f : 0.45f);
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
            text.append(getString(R.string.bundled_file));
        } else {
            text.append(getString(optional ? R.string.missing_silent : R.string.missing));
        }
        text.append('\n');
    }

    private String formatSize(long bytes) {
        return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private View buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(0xff0d0d12);
        outer.setPadding(dp(12), dp(12), dp(12), dp(12));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xff0d0d12);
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
        iconParams.topMargin = dp(8);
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

        status = new TextView(this);
        status.setTextColor(0xffcccccc);
        status.setTextSize(13f);
        status.setGravity(Gravity.START);
        status.setPadding(dp(10), dp(10), dp(10), dp(10));
        status.setTextIsSelectable(true);
        status.setBackground(cardBackground());
        root.addView(status, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        startButton = new Button(this);
        startButton.setText(R.string.start_game);
        startButton.setAllCaps(false);
        startButton.setTextSize(18f);
        startButton.setOnClickListener(v -> startGame());
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(56));
        startParams.topMargin = dp(12);
        root.addView(startButton, startParams);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(6));
        progressParams.topMargin = dp(4);
        root.addView(progress, progressParams);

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
        addImportButton(importCard, FONT_FILE, R.string.import_font);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = dp(8);
        root.addView(importCard, cardParams);

        TextView help = new TextView(this);
        help.setText(R.string.controls_help);
        help.setTextColor(0xff8f8f9c);
        help.setTextSize(12f);
        help.setPadding(dp(8), dp(12), dp(8), dp(4));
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
        root.addView(site, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Button quit = new Button(this);
        quit.setText(R.string.quit);
        quit.setAllCaps(false);
        quit.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams quitParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        quitParams.topMargin = dp(2);
        root.addView(quit, quitParams);

        return outer;
    }

    private void addImportButton(LinearLayout card, final String name, int labelId) {
        Button button = new Button(this);
        button.setText(labelId);
        button.setAllCaps(false);
        button.setTextSize(14f);
        button.setOnClickListener(v -> pickFile(name));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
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

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception error) {
            return "";
        }
    }

    private void startGame() {
        if (!externalDataReady() && !bundledDataReady()) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.data_missing_title)
                .setMessage(R.string.data_missing_message)
                .setPositiveButton(R.string.ok, null)
                .show();
            return;
        }
        startActivity(new Intent(this, PerfectCherryBlossom.class));
        finish();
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
            byte[] buffer = new byte[1 << 16];
            int count;
            while ((count = in.read(buffer)) > 0) {
                out.write(buffer, 0, count);
            }
            out.flush();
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
