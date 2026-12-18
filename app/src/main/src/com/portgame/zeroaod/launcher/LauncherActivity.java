package com.portgame.zeroaod.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.portgame.play0ad.R;

import org.json.JSONObject;
import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class LauncherActivity extends Activity {

    private static final int REQ_PICK_ARCHIVE = 7001;
    private static final String PREFS_NAME = "zeroaod_aio_prefs";

    // Minimalist Obsidian & Gold Palette
    private static final int COL_BG = Color.parseColor("#0B0D12");
    private static final int COL_SURFACE = Color.parseColor("#141720");
    private static final int COL_SURFACE_ALT = Color.parseColor("#1C202C");
    private static final int COL_BORDER = Color.parseColor("#242938");
    private static final int COL_GOLD = Color.parseColor("#D4A84B");
    private static final int COL_GOLD_HI = Color.parseColor("#E5BE67");
    private static final int COL_TEXT = Color.parseColor("#F1F5F9");
    private static final int COL_MUTED = Color.parseColor("#8B95A8");
    private static final int COL_OK = Color.parseColor("#4ADE80");
    private static final int COL_WARN = Color.parseColor("#FBBF24");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean isBusy = new AtomicBoolean(false);
    private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
    private SharedPreferences prefs;

    // Preferences state
    private int selectedPreset = 0;   // 0=60FPS, 1=Balanced, 2=Battery
    private int selectedRenderer = 0; // 0=OpenGL ES, 1=Vulkan
    private int selectedScale = 2;    // 0=1.4x, 1=1.65x, 2=1.85x, 3=2.0x
    private String selectedLang = "en"; // default English ("en", "id", "fil")
    private JSONObject localeObj = new JSONObject();
    private JSONObject fallbackLocaleObj = new JSONObject();

    // UI references
    private ImageView ivPerm, ivData, ivCfg;
    private TextView tvPermVal, tvDataVal, tvCfgVal;
    private LinearLayout progressBox;
    private ProgressBar progressBar;
    private TextView tvProgress;
    private TextView btnCancel;
    private LinearLayout btnPlay, btnPickData;

    private TextView[] presetTabs;
    private TextView[] rendererTabs;
    private TextView[] scaleTabs;
    private Switch swQuickbar, swAdrenoOpt, swShowFps;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        loadPrefs();
        setContentView(buildUi());
        syncBaseFilesSilent();
        refreshStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncBaseFilesSilent();
        refreshStatus();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelRequested.set(true);
        executor.shutdownNow();
    }

    private void loadPrefs() {
        selectedPreset = Math.max(0, Math.min(3, prefs.getInt("preset", 0)));
        selectedRenderer = prefs.getBoolean("vulkan", false) ? 1 : 0;
        selectedScale = Math.max(0, Math.min(3, prefs.getInt("scale_v10", 2)));
        selectedLang = prefs.getString("lang", "en");
        if (!"en".equals(selectedLang) && !"id".equals(selectedLang) && !"fil".equals(selectedLang)) {
            selectedLang = "en";
        }
        loadLocaleJson(selectedLang);
    }

    private JSONObject readAssetJson(String assetPath) {
        try (InputStream in = getAssets().open(assetPath)) {
            byte[] data = in.readAllBytes();
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private void loadLocaleJson(String langCode) {
        fallbackLocaleObj = readAssetJson("locales/en.json");
        localeObj = "en".equals(langCode) ? fallbackLocaleObj : readAssetJson("locales/" + langCode + ".json");
    }

    private String tr(String key) {
        String v = localeObj.optString(key, "");
        if (!v.isEmpty()) return v;
        return fallbackLocaleObj.optString(key, key);
    }

    private void showLanguageDialog() {
        final String[] codes = {"en", "id", "fil"};
        final String[] labels = {"English", "Bahasa Indonesia", "Filipino"};
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(selectedLang)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(tr("lang_dialog_title"))
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    String next = codes[which];
                    dialog.dismiss();
                    if (!next.equals(selectedLang)) {
                        selectedLang = next;
                        prefs.edit().putString("lang", selectedLang).apply();
                        loadLocaleJson(selectedLang);
                        if (hasStoragePermission()) writeUserCfg();
                        setContentView(buildUi());
                        refreshStatus();
                    }
                })
                .setNegativeButton(tr("close"), null)
                .show();
    }

    private TextView makeLangPillButton() {
        TextView btn = new TextView(this);
        btn.setText(tr("lang_code"));
        btn.setTextColor(COL_GOLD_HI);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(11), 0, dp(11), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COL_SURFACE);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), COL_BORDER);
        btn.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        lp.setMargins(0, 0, dp(8), 0);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(v -> showLanguageDialog());
        return btn;
    }

    private void savePrefsAndCfg() {
        prefs.edit()
                .putInt("preset", selectedPreset)
                .putBoolean("vulkan", selectedRenderer == 1)
                .putInt("scale_v10", selectedScale)
                .putBoolean("quickbar", swQuickbar.isChecked())
                .putBoolean("adreno_opt", swAdrenoOpt.isChecked())
                .putBoolean("showfps", swShowFps.isChecked())
                .apply();
        if (hasStoragePermission()) {
            writeUserCfg();
        }
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COL_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1. Minimalist Top Bar (Logo + Title + Version Pill + Help & Log icon buttons)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(0, 0, 0, dp(20));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        logoLp.setMargins(0, 0, dp(12), 0);
        topBar.addView(logo, logoLp);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText("0 A.D.");
        tvTitle.setTextColor(COL_TEXT);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleBox.addView(tvTitle);

        TextView tvVer = new TextView(this);
        tvVer.setText(tr("subtitle"));
        tvVer.setTextColor(COL_MUTED);
        tvVer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleBox.addView(tvVer);
        topBar.addView(titleBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        topBar.addView(makeLangPillButton());
        topBar.addView(makeIconButton(R.drawable.ic_log, tr("log_tooltip"), v -> showCopyableLogDialog()));
        root.addView(topBar);

        // 2. Primary Play CTA
        btnPlay = makePrimaryCta(tr("play"), R.drawable.ic_play);
        btnPlay.setOnClickListener(v -> launchGame());
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        playLp.setMargins(0, 0, 0, dp(16));
        root.addView(btnPlay, playLp);

        // 3. Compact Status & Data Card
        LinearLayout statusCard = makeCard();

        LinearLayout permRow = makeStatusRow(tr("status_storage"));
        ivPerm = (ImageView) permRow.getChildAt(0);
        tvPermVal = (TextView) permRow.getChildAt(2);
        permRow.setOnClickListener(v -> openStoragePermission());
        statusCard.addView(permRow);

        statusCard.addView(makeDivider());

        LinearLayout dataRow = makeStatusRow(tr("status_data"));
        ivData = (ImageView) dataRow.getChildAt(0);
        tvDataVal = (TextView) dataRow.getChildAt(2);
        statusCard.addView(dataRow);

        statusCard.addView(makeDivider());

        LinearLayout cfgRow = makeStatusRow(tr("status_cfg"));
        ivCfg = (ImageView) cfgRow.getChildAt(0);
        tvCfgVal = (TextView) cfgRow.getChildAt(2);
        statusCard.addView(cfgRow);

        // Progress box (hidden unless extracting)
        progressBox = new LinearLayout(this);
        progressBox.setOrientation(LinearLayout.VERTICAL);
        progressBox.setPadding(0, dp(12), 0, dp(4));
        progressBox.setVisibility(View.GONE);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        progressBox.addView(progressBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout progRow = new LinearLayout(this);
        progRow.setOrientation(LinearLayout.HORIZONTAL);
        progRow.setGravity(Gravity.CENTER_VERTICAL);
        progRow.setPadding(0, dp(6), 0, 0);

        tvProgress = new TextView(this);
        tvProgress.setTextColor(COL_MUTED);
        tvProgress.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        progRow.addView(tvProgress, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnCancel = new TextView(this);
        btnCancel.setText(tr("cancel"));
        btnCancel.setTextColor(COL_WARN);
        btnCancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btnCancel.setTypeface(Typeface.DEFAULT_BOLD);
        btnCancel.setPadding(dp(10), dp(4), dp(4), dp(4));
        btnCancel.setOnClickListener(v -> {
            cancelRequested.set(true);
            tvProgress.setText(tr("cancelling"));
        });
        progRow.addView(btnCancel);
        progressBox.addView(progRow);
        statusCard.addView(progressBox);

        // Single clean Import Button
        btnPickData = makeSecondaryCta(tr("pick_data"), R.drawable.ic_archive);
        btnPickData.setOnClickListener(v -> openArchivePicker());
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pickLp.setMargins(0, dp(14), 0, 0);
        statusCard.addView(btnPickData, pickLp);

        TextView tvHint = new TextView(this);
        tvHint.setText(tr("pick_hint"));
        tvHint.setTextColor(COL_MUTED);
        tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvHint.setGravity(Gravity.CENTER);
        tvHint.setPadding(0, dp(8), 0, 0);
        statusCard.addView(tvHint);

        root.addView(statusCard, cardMargins());

        // 4. Compact Settings Card
        LinearLayout cfgCard = makeCard();

        cfgCard.addView(makeFieldLabel(tr("label_graphics")));
        presetTabs = makeSegmentedRow(cfgCard, new String[]{tr("preset_smooth"), tr("preset_balanced"), tr("preset_high"), tr("preset_ingame")}, selectedPreset, idx -> {
            selectedPreset = idx;
            updateSegmentedSelection(presetTabs, idx);
            savePrefsAndCfg();
        });

        cfgCard.addView(makeFieldLabel(tr("label_renderer")));
        rendererTabs = makeSegmentedRow(cfgCard, new String[]{tr("renderer_gl"), tr("renderer_vk")}, selectedRenderer, idx -> {
            selectedRenderer = idx;
            updateSegmentedSelection(rendererTabs, idx);
            savePrefsAndCfg();
        });

        cfgCard.addView(makeFieldLabel(tr("label_ui_scale")));
        scaleTabs = makeSegmentedRow(cfgCard, new String[]{"1.4x", "1.65x", "1.85x", "2.0x"}, selectedScale, idx -> {
            selectedScale = idx;
            updateSegmentedSelection(scaleTabs, idx);
            savePrefsAndCfg();
        });

        cfgCard.addView(makeSpacer(dp(10)));
        cfgCard.addView(makeDivider());

        swQuickbar = makeSwitchRow(cfgCard, tr("sw_touch"), prefs.getBoolean("quickbar", true));
        swAdrenoOpt = makeSwitchRow(cfgCard, tr("sw_opt"), prefs.getBoolean("adreno_opt", true));
        swShowFps = makeSwitchRow(cfgCard, tr("sw_fps"), prefs.getBoolean("showfps", true));

        root.addView(cfgCard, cardMargins());
        return scroll;
    }

    // --- File Sync & Critical 0.28.0 Font Config Fix ---

    private File getGameRoot() {
        return new File(Environment.getExternalStorageDirectory(), "0ad");
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        }
        return true;
    }

    private void syncBaseFilesSilent() {
        if (!hasStoragePermission()) return;
        try {
            File root = getGameRoot();
            String[] dirs = {
                    "data/config",
                    "data/mods/public",
                    "data/mods/mod",
                    "data/mods/quickbar/gui/session/quickbar",
                    "appdata/config",
                    "appdata/logs",
                    "drivers"
            };
            for (String d : dirs) {
                File f = new File(root, d);
                if (!f.exists()) f.mkdirs();
            }

            // Always ensure official 0.28.0 default.cfg (with [fonts]!), keys.txt, and public/mod.json
            File defCfg = new File(root, "data/config/default.cfg");
            if (!defCfg.exists() || defCfg.length() < 10000) {
                copySingleAsset("base_data/config/default.cfg", defCfg);
            }
            File keysTxt = new File(root, "data/config/keys.txt");
            if (!keysTxt.exists() || keysTxt.length() < 100) {
                copySingleAsset("base_data/config/keys.txt", keysTxt);
            }
            // Overwrite official 0.28.0 public/mod.json ("name": "0ad") so it is always valid
            File pubJson = new File(root, "data/mods/public/mod.json");
            copySingleAsset("base_data/mods/public/mod.json", pubJson);

            // Install / upgrade Quickbar + Mobile Touch (Rusted Warfare style) mod to v5
            File qbVer = new File(root, "data/mods/quickbar/.v20_touch");
            if (!qbVer.exists()) {
                // Clean up v15 setup.xml override that broke 0.28.0 colors & scrollbar style
                File badSetup = new File(root, "data/mods/quickbar/gui/common/modern/setup.xml");
                if (badSetup.exists()) badSetup.delete();
                File badModDir = new File(root, "data/mods/quickbar/gui/common/modern");
                if (badModDir.exists()) badModDir.delete();
                File badComDir = new File(root, "data/mods/quickbar/gui/common");
                if (badComDir.exists()) badComDir.delete();
                File oldQbXml = new File(root, "data/mods/quickbar/gui/session/quickbar.xml");
                if (oldQbXml.exists()) oldQbXml.delete();
                File oldQbJs = new File(root, "data/mods/quickbar/gui/session/quickbar/quickbar.js");
                if (oldQbJs.exists()) oldQbJs.delete();
                extractAssetTree("quickbar", new File(root, "data/mods/quickbar"));
                try (FileOutputStream fos = new FileOutputStream(qbVer)) {
                    fos.write("v20".getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception ignored) {}
    }

    private void copySingleAsset(String assetPath, File dest) throws IOException {
        File parent = dest.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (InputStream in = getAssets().open(assetPath);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private void extractAssetTree(String assetPath, File destDir) throws IOException {
        AssetManager am = getAssets();
        String[] list = am.list(assetPath);
        if (list == null || list.length == 0) {
            copySingleAsset(assetPath, destDir);
        } else {
            if (!destDir.exists()) destDir.mkdirs();
            for (String child : list) {
                extractAssetTree(assetPath + "/" + child, new File(destDir, child));
            }
        }
    }

    private void refreshStatus() {
        boolean permOk = hasStoragePermission();
        ivPerm.setImageResource(permOk ? R.drawable.ic_check : R.drawable.ic_warn);
        tvPermVal.setText(permOk ? tr("val_active") : tr("val_grant"));
        tvPermVal.setTextColor(permOk ? COL_OK : COL_WARN);

        File pub = new File(getGameRoot(), "data/mods/public/public.zip");
        File mod = new File(getGameRoot(), "data/mods/mod/mod.zip");
        boolean pubOk = pub.exists() && pub.length() > 100_000_000L;
        boolean modOk = mod.exists() && mod.length() > 1_000_000L;

        if (pubOk && modOk) {
            ivData.setImageResource(R.drawable.ic_check);
            tvDataVal.setText(tr("val_ready"));
            tvDataVal.setTextColor(COL_OK);
        } else if (pubOk || modOk) {
            ivData.setImageResource(R.drawable.ic_warn);
            tvDataVal.setText(pubOk ? tr("val_need_mod") : tr("val_need_pub"));
            tvDataVal.setTextColor(COL_WARN);
        } else {
            ivData.setImageResource(R.drawable.ic_warn);
            tvDataVal.setText(tr("val_missing"));
            tvDataVal.setTextColor(COL_WARN);
        }

        File defCfg = new File(getGameRoot(), "data/config/default.cfg");
        File pubJson = new File(getGameRoot(), "data/mods/public/mod.json");
        boolean cfgOk = permOk && defCfg.exists() && defCfg.length() > 10000 && pubJson.exists();
        ivCfg.setImageResource(cfgOk ? R.drawable.ic_check : R.drawable.ic_warn);
        tvCfgVal.setText(cfgOk ? tr("val_ready") : tr("val_auto"));
        tvCfgVal.setTextColor(cfgOk ? COL_OK : COL_MUTED);
    }

    private void openStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        }
    }

    // --- Direct Archive Importer ---

    private void openArchivePicker() {
        if (!hasStoragePermission()) {
            toast(tr("toast_need_perm"));
            openStoragePermission();
            return;
        }
        if (isBusy.get()) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQ_PICK_ARCHIVE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_ARCHIVE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importFromUri(data.getData());
        }
    }

    private void importFromUri(Uri uri) {
        if (!isBusy.compareAndSet(false, true)) return;
        cancelRequested.set(false);
        syncBaseFilesSilent();

        String displayName = queryDisplayName(uri);
        long fileSize = queryFileSize(uri);
        setBusyUi(true, "Memproses " + displayName + "...");

        executor.execute(() -> {
            try (InputStream rawIn = getContentResolver().openInputStream(uri)) {
                if (rawIn == null) throw new IOException("Tidak dapat membuka file.");
                processImportedStream(displayName, rawIn, fileSize);
            } catch (Exception e) {
                final String err = e.getMessage();
                runOnUiThread(() -> {
                    toast("Gagal impor: " + err);
                    refreshStatus();
                });
            } finally {
                isBusy.set(false);
                setBusyUi(false, null);
            }
        });
    }

    private void processImportedStream(String fileName, InputStream rawIn, long totalBytes) throws IOException {
        String low = fileName.toLowerCase(Locale.US);
        AtomicLong readBytes = new AtomicLong(0);
        long startMs = System.currentTimeMillis();
        InputStream countingIn = wrapCounting(new BufferedInputStream(rawIn, 262144), readBytes);

        if (low.equals("public.zip")) {
            copyStreamWithProgress(countingIn, new File(getGameRoot(), "data/mods/public/public.zip"),
                    readBytes, totalBytes, startMs, "Menyalin public.zip");
            syncBaseFilesSilent();
            writeUserCfg();
            notifyDone("public.zip siap dimainkan.");
        } else if (low.equals("mod.zip")) {
            copyStreamWithProgress(countingIn, new File(getGameRoot(), "data/mods/mod/mod.zip"),
                    readBytes, totalBytes, startMs, "Menyalin mod.zip");
            syncBaseFilesSilent();
            writeUserCfg();
            notifyDone("mod.zip siap dimainkan.");
        } else if (low.endsWith(".tar.gz") || low.endsWith(".tgz")) {
            try (GZIPInputStream gzIn = new GZIPInputStream(countingIn, 262144)) {
                extractTarStream(gzIn, readBytes, totalBytes, startMs);
            }
        } else if (low.endsWith(".tar.xz") || low.endsWith(".txz")) {
            try (XZInputStream xzIn = new XZInputStream(countingIn)) {
                extractTarStream(xzIn, readBytes, totalBytes, startMs);
            }
        } else if (low.endsWith(".zip")) {
            extractOuterZipStream(countingIn, readBytes, totalBytes, startMs);
        } else {
            throw new IOException("Format tidak didukung: " + fileName);
        }
    }

    private void extractOuterZipStream(InputStream in, AtomicLong readBytes, long totalBytes, long startMs) throws IOException {
        boolean gotAny = false;
        try (ZipInputStream zis = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null && !cancelRequested.get()) {
                if (entry.isDirectory()) continue;
                String norm = entry.getName().replace('\\', '/').toLowerCase(Locale.US);
                File dest = null;
                String label = null;
                if (norm.endsWith("/public.zip") || norm.equals("public.zip")) {
                    dest = new File(getGameRoot(), "data/mods/public/public.zip");
                    label = "public.zip";
                } else if (norm.endsWith("/mod.zip") || norm.equals("mod.zip")) {
                    dest = new File(getGameRoot(), "data/mods/mod/mod.zip");
                    label = "mod.zip";
                } else if (norm.endsWith("/config/default.cfg")) {
                    dest = new File(getGameRoot(), "data/config/default.cfg");
                    label = "default.cfg";
                } else if (norm.endsWith("/config/keys.txt")) {
                    dest = new File(getGameRoot(), "data/config/keys.txt");
                    label = "keys.txt";
                } else if (norm.endsWith("/public/mod.json")) {
                    dest = new File(getGameRoot(), "data/mods/public/mod.json");
                    label = "mod.json";
                }
                if (dest != null) {
                    copyStreamWithProgress(zis, dest, readBytes, totalBytes, startMs, "Mengekstrak " + label);
                    gotAny = true;
                }
                zis.closeEntry();
            }
        }
        if (!gotAny) throw new IOException("File public.zip / mod.zip tidak ditemukan di dalam ZIP.");
        syncBaseFilesSilent();
        writeUserCfg();
        notifyDone("Data game berhasil diekstrak.");
    }

    private void extractTarStream(InputStream tarIn, AtomicLong readBytes, long totalBytes, long startMs) throws IOException {
        boolean gotPublic = false;
        boolean gotMod = false;
        File pubPart = new File(getGameRoot(), "data/mods/public/public.zip.part");
        File modPart = new File(getGameRoot(), "data/mods/mod/mod.zip.part");
        File pubFinal = new File(getGameRoot(), "data/mods/public/public.zip");
        File modFinal = new File(getGameRoot(), "data/mods/mod/mod.zip");

        try {
            byte[] header = new byte[512];
            String pendingLongName = null;
            long lastUi = 0;

            while (!cancelRequested.get()) {
                if (!readFullyOrEof(tarIn, header, 0, 512)) break;
                if (isAllZero(header)) break;

                String name = parseTarString(header, 0, 100);
                String prefix = parseTarString(header, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
                if (pendingLongName != null) {
                    name = pendingLongName;
                    pendingLongName = null;
                }

                long size = parseTarSize(header, 124, 12);
                byte typeFlag = header[156];
                long pad = (512 - (size % 512)) % 512;

                if (typeFlag == 'L') {
                    byte[] nameBytes = readExactBytes(tarIn, (int) size);
                    skipFully(tarIn, pad);
                    pendingLongName = new String(nameBytes, StandardCharsets.UTF_8).replace("\0", "").trim();
                    continue;
                } else if (typeFlag == 'x') {
                    byte[] paxBytes = readExactBytes(tarIn, (int) size);
                    skipFully(tarIn, pad);
                    String paxPath = parsePaxPath(paxBytes);
                    if (paxPath != null) pendingLongName = paxPath;
                    continue;
                }

                boolean isRegular = (typeFlag == 0 || typeFlag == '0');
                String normName = name.replace('\\', '/');
                File targetPart = null;
                File targetFinal = null;
                String label = null;

                if (isRegular && (normName.endsWith("/public.zip") || normName.equals("public.zip"))) {
                    targetPart = pubPart;
                    targetFinal = pubFinal;
                    label = "public.zip";
                } else if (isRegular && (normName.endsWith("/mod.zip") || normName.equals("mod.zip"))) {
                    targetPart = modPart;
                    targetFinal = modFinal;
                    label = "mod.zip";
                }

                if (targetPart != null) {
                    targetPart.getParentFile().mkdirs();
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(targetPart), 262144)) {
                        byte[] buf = new byte[131072];
                        long rem = size;
                        while (rem > 0) {
                            if (cancelRequested.get()) throw new IOException("Dibatalkan.");
                            int n = tarIn.read(buf, 0, (int) Math.min(buf.length, rem));
                            if (n < 0) throw new EOFException("Arsip terputus saat mengekstrak " + label);
                            out.write(buf, 0, n);
                            rem -= n;
                            long now = System.currentTimeMillis();
                            if (now - lastUi >= 250) {
                                lastUi = now;
                                updateProgress(readBytes.get(), totalBytes, "Mengekstrak " + label);
                            }
                        }
                    }
                    skipFully(tarIn, pad);
                    if (targetFinal.exists()) targetFinal.delete();
                    if (!targetPart.renameTo(targetFinal)) throw new IOException("Gagal menyimpan " + label);
                    if ("public.zip".equals(label)) gotPublic = true;
                    if ("mod.zip".equals(label)) gotMod = true;
                    if (gotPublic && gotMod) break;
                } else {
                    skipFully(tarIn, size + pad);
                    long now = System.currentTimeMillis();
                    if (now - lastUi >= 350) {
                        lastUi = now;
                        updateProgress(readBytes.get(), totalBytes, "Memindai arsip...");
                    }
                }
            }
        } catch (IOException e) {
            if (pubPart.exists()) pubPart.delete();
            if (modPart.exists()) modPart.delete();
            throw e;
        }

        if (gotPublic && gotMod) {
            syncBaseFilesSilent();
            writeUserCfg();
            notifyDone("Data game siap dimainkan.");
        } else {
            throw new IOException("Data tidak lengkap di dalam arsip.");
        }
    }

    private void copyStreamWithProgress(InputStream in, File destFinal, AtomicLong readBytes,
                                        long totalBytes, long startMs, String label) throws IOException {
        destFinal.getParentFile().mkdirs();
        File part = new File(destFinal.getParentFile(), destFinal.getName() + ".part");
        long lastUi = 0;
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(part), 262144)) {
            byte[] buf = new byte[131072];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelRequested.get()) throw new IOException("Dibatalkan.");
                out.write(buf, 0, n);
                long now = System.currentTimeMillis();
                if (now - lastUi >= 250) {
                    lastUi = now;
                    updateProgress(readBytes.get(), totalBytes, label);
                }
            }
        }
        if (destFinal.exists()) destFinal.delete();
        if (!part.renameTo(destFinal)) throw new IOException("Gagal menyimpan " + destFinal.getName());
    }

    private void notifyDone(String msg) {
        runOnUiThread(() -> {
            toast(msg);
            refreshStatus();
        });
    }

    // --- Dialogs: Controls & Copyable Log ---

    private void showCopyableLogDialog() {
        StringBuilder sb = new StringBuilder();
        File logDir = new File(getGameRoot(), "appdata/logs");
        String[] files = {"crashlog.txt", "interestinglog.html", "mainlog.html"};
        boolean any = false;
        for (String name : files) {
            File f = new File(logDir, name);
            if (f.exists() && f.length() > 0) {
                any = true;
                sb.append("=== ").append(name).append(" ===\n");
                sb.append(readTail(f, 4000)).append("\n\n");
            }
        }
        final String fullLog = any ? sb.toString().trim() : tr("log_empty");

        ScrollView sv = new ScrollView(this);
        sv.setPadding(dp(18), dp(12), dp(18), dp(12));
        TextView tv = new TextView(this);
        tv.setText(fullLog);
        tv.setTextIsSelectable(true);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTextColor(COL_TEXT);
        sv.addView(tv);

        new AlertDialog.Builder(this)
                .setTitle(tr("log_title"))
                .setView(sv)
                .setNeutralButton(tr("log_copy"), (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("0AD Log", fullLog));
                        toast(tr("log_copied"));
                    }
                })
                .setPositiveButton(tr("close"), null)
                .show();
    }

    private String readTail(File f, int maxChars) {
        try (FileInputStream fis = new FileInputStream(f)) {
            long len = f.length();
            if (len > maxChars) fis.skip(len - maxChars);
            byte[] buf = new byte[(int) Math.min(len, maxChars)];
            int n = fis.read(buf);
            if (n > 0) return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
        return "";
    }

    // --- Config & Launch ---

    private void writeUserCfg() {
        File cfgDir = new File(getGameRoot(), "appdata/config");
        if (!cfgDir.exists()) cfgDir.mkdirs();
        File cfgFile = new File(cfgDir, "user.cfg");

        // Parse existing user.cfg so in-game settings (audio, hotkeys, custom graphics) are preserved
        LinkedHashMap<String, LinkedHashMap<String, String>> sections = new LinkedHashMap<>();
        sections.put("", new LinkedHashMap<>());

        if (cfgFile.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(cfgFile), StandardCharsets.UTF_8))) {
                String curSec = "";
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith(";") || trimmed.startsWith("#")) continue;
                    if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                        curSec = trimmed;
                        sections.computeIfAbsent(curSec, k -> new LinkedHashMap<>());
                    } else {
                        int eq = trimmed.indexOf('=');
                        if (eq > 0) {
                            String k = trimmed.substring(0, eq).trim();
                            String v = trimmed.substring(eq + 1).trim();
                            sections.computeIfAbsent(curSec, s -> new LinkedHashMap<>()).put(k, v);
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        LinkedHashMap<String, String> root = sections.computeIfAbsent("", k -> new LinkedHashMap<>());
        root.put("windowed", "true");
        root.put("vsync", "false");
        root.put("touch.onefingerpan", "false");
        root.put("touch.dragthreshold", "18");

        if (selectedRenderer == 1) {
            root.put("rendererbackend", "\"vulkan\"");
        } else {
            root.remove("rendererbackend");
        }

        boolean adrenoBoost = swAdrenoOpt != null && swAdrenoOpt.isChecked();

        // CRITICAL Adreno 610 fixes (v15):
        // 1) enableframebufferinvalidating MUST be false (true causes 1-tile beige/black terrain patch seam lines on Adreno GLES)
        // 2) postproc MUST be true whenever renderer.scale < 1.0, otherwise CPostprocManager is disabled and 0 A.D. ignores renderer.scale!
        root.put("renderer.backend.gl.enableframebufferinvalidating", "false");
        root.put("postproc", "true");
        root.put("gpuskinning", "true");
        root.put("antialiasing", "\"disabled\"");
        root.put("sharpening", "\"disabled\"");
        root.remove("waterugly"); // obsolete key in 0.28.0; use watereffects

        if (adrenoBoost) {
            root.put("showsky", "false");
            root.put("max_actor_quality", selectedPreset == 0 ? "80" : (selectedPreset == 1 ? "120" : "150"));
            root.put("variant_diversity", selectedPreset == 0 ? "\"none\"" : "\"limited\"");
            root.put("smoothlos", selectedPreset == 0 ? "false" : "true");
            root.put("textures.quality", selectedPreset == 0 ? "1" : "2");
            root.put("textures.maxanisotropy", selectedPreset == 2 ? "2" : "1");
        } else {
            root.put("showsky", "true");
            root.put("max_actor_quality", "200");
            root.put("variant_diversity", "\"full\"");
            root.put("smoothlos", "true");
            root.put("textures.quality", "2");
            root.put("textures.maxanisotropy", "2");
        }

        // Apply graphics preset ONLY when preset != 3 ("Di Game"); preset 3 preserves all in-game graphics settings
        if (selectedPreset == 0) { // Lancar (Max FPS, Target 60-100+ FPS)
            root.put("shadows", "false");
            root.put("shadowquality", "-1");
            root.put("shadowpcf", "false");
            root.put("shadowscascadecount", "1");
            root.put("particles", "false");
            root.put("silhouettes", "false");
            root.put("watereffects", "false");
            root.put("waterfancyeffects", "false");
            root.put("waterrealdepth", "false");
            root.put("waterrefraction", "false");
            root.put("waterreflection", "false");
            root.put("materialmgr.quality", "0.0");
            root.put("renderer.scale", adrenoBoost ? "0.55" : "0.65");
            root.put("renderer.upscale.technique", "\"linear\"");
        } else if (selectedPreset == 1) { // Seimbang (Bayangan 1024 Halus + Air Jernih + Target 60-90 FPS)
            root.put("shadows", "true");
            root.put("shadowquality", "0");
            root.put("shadowpcf", "true");
            root.put("shadowscascadecount", "1");
            root.put("shadowscutoffdistance", "115.0");
            root.put("particles", "true");
            root.put("silhouettes", "false");
            root.put("watereffects", "true");
            root.put("waterfancyeffects", "false");
            root.put("waterrealdepth", "true");
            root.put("waterrefraction", "false");
            root.put("waterreflection", "false");
            root.put("materialmgr.quality", "2.0");
            root.put("renderer.scale", adrenoBoost ? "0.65" : "0.75");
            root.put("renderer.upscale.technique", "\"linear\"");
        } else if (selectedPreset == 2) { // Tinggi (Bayangan 2048 Halus Anti-Kotak + Air Fancy + FSR, Target 50-60 FPS)
            root.put("shadows", "true");
            root.put("shadowquality", "1");
            root.put("shadowpcf", "true");
            root.put("shadowscascadecount", "1");
            root.put("shadowscutoffdistance", "145.0");
            root.put("particles", "true");
            root.put("silhouettes", "true");
            root.put("watereffects", "true");
            root.put("waterfancyeffects", "true");
            root.put("waterrealdepth", "true");
            root.put("waterrefraction", "false");
            root.put("waterreflection", "false");
            root.put("materialmgr.quality", "5.0");
            root.put("renderer.scale", adrenoBoost ? "0.78" : "0.88");
            root.put("renderer.upscale.technique", "\"fsr\"");
        }

        // Unlock 120 FPS cap for Redmi Note 13 4G 120Hz AMOLED display
        LinkedHashMap<String, String> afps = sections.computeIfAbsent("[adaptivefps]", k -> new LinkedHashMap<>());
        afps.put("session", "120");
        afps.put("menu", "120");

        // Safe phone UI scale (max 2.0x so 1024px bottom bar never clips on 2400x1080)
        String matchScale = selectedScale == 0 ? "1.4" : (selectedScale == 1 ? "1.65" : (selectedScale == 3 ? "2.0" : "1.85"));
        LinkedHashMap<String, String> gui = sections.computeIfAbsent("[gui]", k -> new LinkedHashMap<>());
        gui.put("cursorblinkrate", "0.5");
        // Safe 1.35x for Main Menu, Match Setup & Options (zero clipping); matchScale applied automatically in-game
        gui.put("scale", swQuickbar.isChecked() ? "1.18" : matchScale);
        gui.put("matchscale", matchScale);
        gui.put("mobilelang", "\"" + selectedLang + "\"");

        LinkedHashMap<String, String> ov = sections.computeIfAbsent("[overlay]", k -> new LinkedHashMap<>());
        ov.put("fps", String.valueOf(swShowFps.isChecked()));
        ov.put("realtime", "false");

        // Closer mobile camera zoom range & zero smoothness lag
        LinkedHashMap<String, String> view = sections.computeIfAbsent("[view]", k -> new LinkedHashMap<>());
        view.put("zoom.min", "28.0");
        view.put("zoom.max", "240.0");
        view.put("zoom.default", "85.0");
        view.put("pos.smoothness", "0.0");
        view.put("scroll.mouse.detectdistance", "0");

        String enabledMods = swQuickbar.isChecked() ? "mod public quickbar" : "mod public";
        LinkedHashMap<String, String> modSec = sections.computeIfAbsent("[mod]", k -> new LinkedHashMap<>());
        modSec.put("enabledmods", "\"" + enabledMods + "\"");

        StringBuilder out = new StringBuilder();
        out.append("; 0 A.D. Mobile Config (Merged by Launcher v20)\n");
        for (Map.Entry<String, LinkedHashMap<String, String>> sec : sections.entrySet()) {
            if (sec.getValue().isEmpty()) continue;
            if (!sec.getKey().isEmpty()) {
                out.append("\n").append(sec.getKey()).append("\n");
            }
            for (Map.Entry<String, String> kv : sec.getValue().entrySet()) {
                out.append(kv.getKey()).append(" = ").append(kv.getValue()).append("\n");
            }
        }

        try (FileOutputStream fos = new FileOutputStream(cfgFile)) {
            fos.write(out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private void launchGame() {
        if (isBusy.get()) {
            toast(tr("toast_wait_import"));
            return;
        }
        if (!hasStoragePermission()) {
            toast(tr("toast_need_perm"));
            openStoragePermission();
            return;
        }
        File pub = new File(getGameRoot(), "data/mods/public/public.zip");
        File mod = new File(getGameRoot(), "data/mods/mod/mod.zip");
        if (!pub.exists() || !mod.exists()) {
            toast(tr("toast_data_incomplete"));
            return;
        }
        syncBaseFilesSilent();
        savePrefsAndCfg();
        refreshStatus();
        try {
            Intent i = new Intent();
            i.setClassName(this, "com.portgame.zeroaod.launcher.GameActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            toast(tr("toast_launch_fail") + e.getMessage());
        }
    }

    // --- Stream & TAR Helpers ---

    private InputStream wrapCounting(InputStream in, AtomicLong counter) {
        return new FilterInputStream(in) {
            @Override
            public int read() throws IOException {
                if (cancelRequested.get()) throw new IOException("Dibatalkan.");
                int b = super.read();
                if (b >= 0) counter.incrementAndGet();
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (cancelRequested.get()) throw new IOException("Dibatalkan.");
                int n = super.read(b, off, len);
                if (n > 0) counter.addAndGet(n);
                return n;
            }
        };
    }

    private void setBusyUi(boolean busy, String msg) {
        runOnUiThread(() -> {
            if (busy) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            progressBox.setVisibility(busy ? View.VISIBLE : View.GONE);
            btnPlay.setAlpha(busy ? 0.45f : 1.0f);
            btnPickData.setAlpha(busy ? 0.45f : 1.0f);
            if (busy) {
                progressBar.setProgress(0);
                if (msg != null) tvProgress.setText(msg);
            }
        });
    }

    private void updateProgress(long done, long total, String label) {
        int pct = total > 0 ? (int) Math.min(999, (done * 1000L) / total) : 0;
        String txt = total > 0
                ? String.format(Locale.US, "%s • %.0f%%", label, pct / 10.0)
                : label;
        runOnUiThread(() -> {
            progressBar.setProgress(pct);
            tvProgress.setText(txt);
        });
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {}
        String last = uri.getLastPathSegment();
        return last != null ? last : "archive.zip";
    }

    private long queryFileSize(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getLong(0);
        } catch (Exception ignored) {}
        return 0;
    }

    private boolean readFullyOrEof(InputStream in, byte[] buf, int off, int len) throws IOException {
        int total = 0;
        while (total < len) {
            int n = in.read(buf, off + total, len - total);
            if (n < 0) return total > 0;
            total += n;
        }
        return true;
    }

    private byte[] readExactBytes(InputStream in, int len) throws IOException {
        byte[] buf = new byte[len];
        int total = 0;
        while (total < len) {
            int n = in.read(buf, total, len - total);
            if (n < 0) throw new EOFException("EOF");
            total += n;
        }
        return buf;
    }

    private void skipFully(InputStream in, long bytes) throws IOException {
        byte[] trash = new byte[32768];
        long rem = bytes;
        while (rem > 0) {
            int n = in.read(trash, 0, (int) Math.min(trash.length, rem));
            if (n < 0) break;
            rem -= n;
        }
    }

    private boolean isAllZero(byte[] b) {
        for (byte x : b) if (x != 0) return false;
        return true;
    }

    private String parseTarString(byte[] buf, int off, int len) {
        int end = off;
        while (end < off + len && buf[end] != 0) end++;
        return new String(buf, off, end - off, StandardCharsets.UTF_8).trim();
    }

    private long parseTarSize(byte[] buf, int off, int len) {
        if ((buf[off] & 0x80) != 0) {
            long val = 0;
            for (int i = off + 1; i < off + len; i++) val = (val << 8) | (buf[i] & 0xFF);
            return val;
        }
        String s = parseTarString(buf, off, len);
        return s.isEmpty() ? 0 : Long.parseLong(s, 8);
    }

    private String parsePaxPath(byte[] paxBytes) {
        String s = new String(paxBytes, StandardCharsets.UTF_8);
        int idx = s.indexOf(" path=");
        if (idx < 0) return null;
        int start = idx + 6;
        int end = s.indexOf('\n', start);
        if (end < 0) end = s.length();
        return s.substring(start, end).trim();
    }

    // --- Modern UI Components ---

    private interface IntConsumer { void accept(int value); }

    private ImageButton makeIconButton(int iconRes, String desc, View.OnClickListener l) {
        ImageButton ib = new ImageButton(this);
        ib.setImageResource(iconRes);
        ib.setContentDescription(desc);
        ib.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        ib.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COL_SURFACE);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), COL_BORDER);
        ib.setBackground(bg);
        ib.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        ib.setOnClickListener(l);
        return ib;
    }

    private LinearLayout makePrimaryCta(String label, int iconRes) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(18), dp(15), dp(18), dp(15));
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, new int[]{COL_GOLD, COL_GOLD_HI});
        bg.setCornerRadius(dp(14));
        btn.setBackground(bg);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(20), dp(20));
        ivLp.setMargins(0, 0, dp(8), 0);
        btn.addView(iv, ivLp);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#0F1117"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        btn.addView(tv);
        return btn;
    }

    private LinearLayout makeSecondaryCta(String label, int iconRes) {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(dp(16), dp(13), dp(16), dp(13));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COL_SURFACE_ALT);
        bg.setCornerRadius(dp(11));
        bg.setStroke(dp(1), COL_BORDER);
        btn.setBackground(bg);

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ivLp.setMargins(0, 0, dp(8), 0);
        btn.addView(iv, ivLp);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(COL_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        btn.addView(tv);
        return btn;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COL_SURFACE);
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), COL_BORDER);
        card.setBackground(bg);
        return card;
    }

    private LinearLayout.LayoutParams cardMargins() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        return lp;
    }

    private LinearLayout makeStatusRow(String label) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));

        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ivLp.setMargins(0, 0, dp(10), 0);
        row.addView(iv, ivLp);

        TextView tvL = new TextView(this);
        tvL.setText(label);
        tvL.setTextColor(COL_TEXT);
        tvL.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        row.addView(tvL, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvV = new TextView(this);
        tvV.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvV.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tvV);
        return row;
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(COL_BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private View makeSpacer(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        return v;
    }

    private TextView makeFieldLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COL_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, dp(10), 0, dp(6));
        return tv;
    }

    private TextView[] makeSegmentedRow(LinearLayout parent, String[] labels, int activeIdx, IntConsumer onPick) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(COL_BG);
        barBg.setCornerRadius(dp(10));
        barBg.setStroke(dp(1), COL_BORDER);
        bar.setBackground(barBg);

        TextView[] tabs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tab = new TextView(this);
            tab.setText(labels[i]);
            tab.setGravity(Gravity.CENTER);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            tab.setTypeface(Typeface.DEFAULT_BOLD);
            tab.setPadding(dp(8), dp(9), dp(8), dp(9));
            tab.setOnClickListener(v -> onPick.accept(idx));
            bar.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs[i] = tab;
        }
        updateSegmentedSelection(tabs, activeIdx);
        parent.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return tabs;
    }

    private void updateSegmentedSelection(TextView[] tabs, int activeIdx) {
        for (int i = 0; i < tabs.length; i++) {
            boolean active = (i == activeIdx);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(active ? COL_GOLD : Color.TRANSPARENT);
            tabs[i].setBackground(bg);
            tabs[i].setTextColor(active ? Color.parseColor("#0F1117") : COL_MUTED);
        }
    }

    private Switch makeSwitchRow(LinearLayout parent, String label, boolean checked) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setChecked(checked);
        sw.setTextColor(COL_TEXT);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        sw.setPadding(0, dp(10), 0, dp(4));
        sw.setOnCheckedChangeListener((b, isChecked) -> savePrefsAndCfg());
        parent.addView(sw);
        return sw;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
