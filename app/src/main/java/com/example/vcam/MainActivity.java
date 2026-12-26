package com.example.vcam;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.app.ProgressDialog;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_PICK_VIDEO = 100;
    private static final int REQ_PICK_PHOTO = 101;
    private static final String TARGETS_FILE = "target_apps.txt";

    private static final String MODE_FILE = "mode_photo_only.flag";

    private RadioGroup rgMode;
    private RadioButton rbModeLive, rbModePhoto;
    private Switch swNoToast, swDisable, swAutoResize;
    private ImageView ivVideoThumb, ivPhotoThumb;
    private TextView tvVideoEmpty, tvPhotoEmpty;
    private TextView tvVideoName, tvVideoInfo, tvVideoDuration;
    private TextView tvPhotoName, tvPhotoInfo;
    private TextView tvStatus, tvPath, tvCamRes, tvTargetsHint;
    private View statusDot;
    private LinearLayout llTargetsContainer;

    private String mediaDir;
    private final List<String> targetPackages = new ArrayList<>();

    private static volatile Thread fileServerThread;

    private void startFileServer() {
        if (fileServerThread != null && fileServerThread.isAlive()) return;
        final File dir = new File(getFilesDir(), "Camera1");
        fileServerThread = new Thread(() -> {
            try {
                ServerSocket ss = new ServerSocket(18294, 2, InetAddress.getByName("127.0.0.1"));
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        Socket c = ss.accept();
                        byte[] nameBuf = new byte[256];
                        int n = c.getInputStream().read(nameBuf);
                        if (n <= 0) { c.close(); continue; }
                        String name = new String(nameBuf, 0, n).trim();
                        if (name.startsWith("camres:")) {
                            // Hook reports camera resolution, e.g. "camres:1280x720"
                            try {
                                String res = name.substring(7);
                                File resFile = new File(dir, "camres.txt");
                                FileOutputStream rfos = new FileOutputStream(resFile);
                                rfos.write(res.getBytes());
                                rfos.close();
                            } catch (Exception ignored) {}
                            c.close(); continue;
                        }
                        File f = new File(dir, name);
                        OutputStream out = c.getOutputStream();
                        if (f.exists() && f.length() > 0) {
                            long sz = f.length();
                            out.write(new byte[]{
                                (byte)(sz>>56),(byte)(sz>>48),(byte)(sz>>40),(byte)(sz>>32),
                                (byte)(sz>>24),(byte)(sz>>16),(byte)(sz>>8),(byte)sz});
                            FileInputStream fis = new FileInputStream(f);
                            byte[] buf = new byte[8192];
                            int r; while ((r = fis.read(buf)) > 0) out.write(buf, 0, r);
                            fis.close();
                        } else {
                            out.write(new byte[8]);
                        }
                        out.flush(); c.close();
                    } catch (Exception ignored) {}
                }
            } catch (Exception e) {
                android.util.Log.e("VCAM", "FileServer: " + e);
            }
        });
        fileServerThread.setDaemon(true);
        fileServerThread.start();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        startFileServer();

        statusDot = findViewById(R.id.status_dot);
        tvStatus = findViewById(R.id.tv_status);
        tvPath = findViewById(R.id.tv_path);
        tvCamRes = findViewById(R.id.tv_cam_res);

        ivVideoThumb = findViewById(R.id.iv_video_thumb);
        tvVideoEmpty = findViewById(R.id.tv_video_empty);
        tvVideoName = findViewById(R.id.tv_video_name);
        tvVideoInfo = findViewById(R.id.tv_video_info);
        tvVideoDuration = findViewById(R.id.tv_video_duration);

        ivPhotoThumb = findViewById(R.id.iv_photo_thumb);
        tvPhotoEmpty = findViewById(R.id.tv_photo_empty);
        tvPhotoName = findViewById(R.id.tv_photo_name);
        tvPhotoInfo = findViewById(R.id.tv_photo_info);

        swNoToast = findViewById(R.id.sw_no_toast);
        swDisable = findViewById(R.id.sw_disable);
        swAutoResize = findViewById(R.id.sw_auto_resize);

        llTargetsContainer = findViewById(R.id.ll_targets_container);
        tvTargetsHint = findViewById(R.id.tv_targets_hint);

        rgMode = findViewById(R.id.rg_mode);
        rbModeLive = findViewById(R.id.rb_mode_live);
        rbModePhoto = findViewById(R.id.rb_mode_photo);

        Button btnPickVideo = findViewById(R.id.btn_pick_video);
        Button btnPickPhoto = findViewById(R.id.btn_pick_photo);
        Button btnAddTarget = findViewById(R.id.btn_add_target);

        btnPickVideo.setOnClickListener(v -> pickFile("video/*", REQ_PICK_VIDEO));
        btnPickPhoto.setOnClickListener(v -> pickFile("image/*", REQ_PICK_PHOTO));
        btnAddTarget.setOnClickListener(v -> showAppPicker());

        rgMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (!ensurePermission()) return;
            ensureDir();
            File modeFile = new File(mediaDir, MODE_FILE);
            try {
                if (checkedId == R.id.rb_mode_photo) {
                    if (!modeFile.exists()) modeFile.createNewFile();
                } else {
                    if (modeFile.exists()) modeFile.delete();
                }
            } catch (IOException e) {
                Toast.makeText(this, "Помилка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
            writeModeFile();
            Toast.makeText(this, "Перезапустіть камеру в цільовому додатку", Toast.LENGTH_LONG).show();
        });

        swNoToast.setOnCheckedChangeListener((btn, checked) -> {
            if (!btn.isPressed()) return;
            tintSwitch(swNoToast, checked);
            writeModeFile();
        });

        swDisable.setOnCheckedChangeListener((btn, checked) -> {
            if (!btn.isPressed()) return;
            tintSwitch(swDisable, checked);
            writeModeFile();
        });

        swAutoResize.setOnCheckedChangeListener((btn, checked) -> {
            if (!btn.isPressed()) return;
            tintSwitch(swAutoResize, checked);
            // Save preference
            try {
                File intDir = new File(getFilesDir(), "Camera1");
                if (!intDir.exists()) intDir.mkdirs();
                File f = new File(intDir, "autoresize.flag");
                if (checked) new FileOutputStream(f).close();
                else if (f.exists()) f.delete();
            } catch (Exception ignored) {}
        });

        resolveMediaDir();
        loadTargets();
        syncUI();
        showStartupHint();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resolveMediaDir();
        syncUI();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            resolveMediaDir();
            ensureDir();
            syncUI();
        } else {
            Toast.makeText(this, "Потрібен дозвіл на зберігання", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;

        Uri uri = data.getData();
        String destName = (requestCode == REQ_PICK_VIDEO) ? "virtual.mp4" : "1000.bmp";
        File destFile = new File(mediaDir, destName);

        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(destFile)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
            Toast.makeText(this, "Збережено: " + destName, Toast.LENGTH_SHORT).show();
            if ("1000.bmp".equals(destName)) {
                fixExifOrientation(destFile);
                autoResizePhoto(destFile);
            }
            saveToInternalAndGrant(uri, destName);
            if ("virtual.mp4".equals(destName) && swAutoResize.isChecked()) {
                autoResizeVideo(destFile);
                return;
            }
        } catch (Exception e) {
            Toast.makeText(this, "Помилка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
        syncUI();
    }

    // ── Target apps ──

    private void loadTargets() {
        targetPackages.clear();
        File f = new File(mediaDir, TARGETS_FILE);
        if (!f.exists()) return;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) targetPackages.add(line);
            }
        } catch (IOException ignored) {}
    }

    private void saveTargets() {
        ensureDir();
        File f = new File(mediaDir, TARGETS_FILE);
        if (targetPackages.isEmpty()) {
            f.delete();
            return;
        }
        try (PrintWriter pw = new PrintWriter(new FileOutputStream(f))) {
            for (String pkg : targetPackages) pw.println(pkg);
        } catch (IOException e) {
            Toast.makeText(this, "Помилка збереження: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void addTarget(String pkg) {
        if (targetPackages.contains(pkg)) return;
        targetPackages.add(pkg);
        saveTargets();
        refreshTargetsList();
    }

    private void removeTarget(String pkg) {
        targetPackages.remove(pkg);
        saveTargets();
        refreshTargetsList();
    }

    private void refreshTargetsList() {
        llTargetsContainer.removeAllViews();
        PackageManager pm = getPackageManager();

        tvTargetsHint.setText(targetPackages.isEmpty()
                ? "Порожній список = усі додатки"
                : targetPackages.size() + " " + pluralApps(targetPackages.size()));

        for (String pkg : targetPackages) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_target_app, llTargetsContainer, false);
            ImageView icon = row.findViewById(R.id.iv_app_icon);
            TextView tvName = row.findViewById(R.id.tv_app_name);
            TextView tvPkg = row.findViewById(R.id.tv_app_pkg);
            ImageView btnRemove = row.findViewById(R.id.btn_remove);

            tvPkg.setText(pkg);
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                tvName.setText(pm.getApplicationLabel(ai));
                icon.setImageDrawable(pm.getApplicationIcon(ai));
            } catch (PackageManager.NameNotFoundException e) {
                tvName.setText(pkg);
            }

            btnRemove.setOnClickListener(v -> removeTarget(pkg));
            llTargetsContainer.addView(row);
        }
    }

    private void showAppPicker() {
        if (!ensurePermission()) return;

        PackageManager pm = getPackageManager();
        List<ApplicationInfo> allApps = pm.getInstalledApplications(0);

        // Filter: only user apps (not system), not already selected, not self
        List<ApplicationInfo> candidates = new ArrayList<>();
        for (ApplicationInfo ai : allApps) {
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) continue;
            if (ai.packageName.equals(getPackageName())) continue;
            if (targetPackages.contains(ai.packageName)) continue;
            candidates.add(ai);
        }
        Collections.sort(candidates, (a, b) ->
                pm.getApplicationLabel(a).toString().compareToIgnoreCase(
                        pm.getApplicationLabel(b).toString()));

        // Build dialog with search
        LinearLayout dialogRoot = new LinearLayout(this);
        dialogRoot.setOrientation(LinearLayout.VERTICAL);
        dialogRoot.setPadding(dp(16), dp(12), dp(16), 0);

        EditText etSearch = new EditText(this);
        etSearch.setHint("Пошук...");
        etSearch.setTextColor(getColor(R.color.text_primary));
        etSearch.setHintTextColor(getColor(R.color.text_hint));
        etSearch.setBackgroundColor(getColor(R.color.card_dark));
        etSearch.setPadding(dp(12), dp(10), dp(12), dp(10));
        dialogRoot.addView(etSearch);

        LinearLayout listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(listContainer);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
        scroll.setLayoutParams(lp);
        dialogRoot.addView(scroll);

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog)
                .setTitle("Обрати додаток")
                .setView(dialogRoot)
                .setNegativeButton("Скасувати", null)
                .create();

        Runnable buildList = () -> {
            String query = etSearch.getText().toString().toLowerCase().trim();
            listContainer.removeAllViews();
            int count = 0;
            for (ApplicationInfo ai : candidates) {
                CharSequence label = pm.getApplicationLabel(ai);
                if (!query.isEmpty()
                        && !label.toString().toLowerCase().contains(query)
                        && !ai.packageName.toLowerCase().contains(query)) continue;
                if (++count > 50) break;

                View row = LayoutInflater.from(this).inflate(R.layout.item_target_app, listContainer, false);
                ImageView icon = row.findViewById(R.id.iv_app_icon);
                TextView tvName = row.findViewById(R.id.tv_app_name);
                TextView tvPkg = row.findViewById(R.id.tv_app_pkg);
                row.findViewById(R.id.btn_remove).setVisibility(View.GONE);

                tvName.setText(label);
                tvPkg.setText(ai.packageName);
                icon.setImageDrawable(pm.getApplicationIcon(ai));

                row.setOnClickListener(v -> {
                    addTarget(ai.packageName);
                    dialog.dismiss();
                    Toast.makeText(this, label + " додано", Toast.LENGTH_SHORT).show();
                });
                listContainer.addView(row);
            }
            if (count == 0) {
                TextView empty = new TextView(this);
                empty.setText("Нічого не знайдено");
                empty.setTextColor(getColor(R.color.text_hint));
                empty.setPadding(dp(14), dp(20), dp(14), dp(20));
                listContainer.addView(empty);
            }
        };

        etSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { buildList.run(); }
        });

        buildList.run();
        dialog.show();
    }

    private static String pluralApps(int n) {
        if (n % 10 == 1 && n % 100 != 11) return "додаток";
        if (n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 10 || n % 100 >= 20)) return "додатки";
        return "додатків";
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    // ── File picker ──

    private void pickFile(String mimeType, int reqCode) {
        if (!ensurePermission()) return;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType(mimeType);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(Intent.createChooser(intent, "Обрати файл"), reqCode);
    }

    private boolean startupHintShown = false;
    private void showStartupHint() {
        if (startupHintShown) return;
        startupHintShown = true;
        File camResFile = new File(new File(getFilesDir(), "Camera1"), "camres.txt");
        String resInfo;
        if (camResFile.exists()) {
            try {
                byte[] rb = new byte[(int) camResFile.length()];
                FileInputStream rfis = new FileInputStream(camResFile);
                rfis.read(rb); rfis.close();
                resInfo = "Розширення камери: " + new String(rb).trim();
            } catch (Exception e) {
                resInfo = "Розширення камери невідомо. Відкрийте камеру в цільовому додатку.";
            }
        } else {
            resInfo = "Розширення камери невідомо. Відкрийте камеру в цільовому додатку щоб визначити потрібне розширення.";
        }
        new AlertDialog.Builder(this)
            .setTitle("Підказка")
            .setMessage(resInfo + "\n\n" +
                "Для коректної підміни використовуйте відео та фото з тією ж орієнтацією, яку використовує камера цільового додатку.")
            .setPositiveButton("OK", null)
            .setCancelable(false)
            .show();
    }

    private void autoResizePhoto(File photoFile) {
        try {
            File camResFile = new File(new File(getFilesDir(), "Camera1"), "camres.txt");
            if (!camResFile.exists()) {
                Toast.makeText(this, "Спочатку відкрийте камеру в цільовому додатку", Toast.LENGTH_LONG).show();
                return;
            }
            byte[] rb = new byte[(int) camResFile.length()];
            FileInputStream rfis = new FileInputStream(camResFile);
            rfis.read(rb); rfis.close();
            String[] parts = new String(rb).trim().split("x");
            if (parts.length != 2) return;
            int targetW = Integer.parseInt(parts[0]);
            int targetH = Integer.parseInt(parts[1]);

            Bitmap orig = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
            if (orig == null) return;
            // Match orientation: if photo is portrait but target is landscape, swap
            boolean photoPortrait = orig.getHeight() > orig.getWidth();
            boolean targetLandscape = targetW > targetH;
            int tw = (photoPortrait && targetLandscape) ? targetH : targetW;
            int th = (photoPortrait && targetLandscape) ? targetW : targetH;
            if (orig.getWidth() == tw && orig.getHeight() == th) {
                orig.recycle();
                return;
            }
            Bitmap scaled = Bitmap.createScaledBitmap(orig, tw, th, true);
            orig.recycle();
            FileOutputStream fos = new FileOutputStream(photoFile);
            scaled.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();
            scaled.recycle();
            // Also update internal copy
            File intDir = new File(getFilesDir(), "Camera1");
            File intFile = new File(intDir, "1000.bmp");
            FileInputStream src = new FileInputStream(photoFile);
            FileOutputStream dst = new FileOutputStream(intFile);
            byte[] buf = new byte[8192];
            int r; while ((r = src.read(buf)) > 0) dst.write(buf, 0, r);
            src.close(); dst.close();
            intFile.setReadable(true, false);
            Toast.makeText(this, "Фото змінено до " + targetW + "x" + targetH, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            android.util.Log.e("VCAM", "autoResize: " + e);
        }
    }

    private void autoResizeVideo(File videoFile) {
        try {
            File camResFile = new File(new File(getFilesDir(), "Camera1"), "camres.txt");
            if (!camResFile.exists()) {
                Toast.makeText(this, "Спочатку відкрийте камеру в цільовому додатку", Toast.LENGTH_LONG).show();
                syncUI();
                return;
            }
            byte[] rb = new byte[(int) camResFile.length()];
            FileInputStream rfis = new FileInputStream(camResFile);
            rfis.read(rb); rfis.close();
            String[] parts = new String(rb).trim().split("x");
            if (parts.length != 2) { syncUI(); return; }
            int targetW = Integer.parseInt(parts[0]);
            int targetH = Integer.parseInt(parts[1]);

            ProgressDialog pd = new ProgressDialog(this);
            pd.setMessage("Конвертація відео...");
            pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            pd.setMax(100);
            pd.setCancelable(false);
            pd.show();

            File tmpFile = new File(videoFile.getParent(), "virtual_tmp.mp4");
            VideoResizer.resize(videoFile, tmpFile, targetW, targetH, new VideoResizer.Callback() {
                @Override
                public void onProgress(int percent) {
                    runOnUiThread(() -> pd.setProgress(percent));
                }
                @Override
                public void onDone(boolean success, String msg) {
                    runOnUiThread(() -> {
                        pd.dismiss();
                        if (success) {
                            videoFile.delete();
                            tmpFile.renameTo(videoFile);
                            saveToInternalAndGrant(null, "virtual.mp4");
                            Toast.makeText(MainActivity.this, "Відео змінено до " + msg, Toast.LENGTH_SHORT).show();
                        } else {
                            tmpFile.delete();
                            Toast.makeText(MainActivity.this, "Помилка конвертації: " + msg, Toast.LENGTH_LONG).show();
                        }
                        syncUI();
                    });
                }
            });
        } catch (Exception e) {
            android.util.Log.e("VCAM", "autoResizeVideo: " + e);
            syncUI();
        }
    }

    // ── Media dir / permissions ──

    private void resolveMediaDir() {
        mediaDir = Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/";
    }

    private void saveToInternalAndGrant(Uri sourceUri, String destName) {
        try {
            File intDir = new File(getFilesDir(), "Camera1");
            if (!intDir.exists()) intDir.mkdirs();
            getFilesDir().getParentFile().setExecutable(true, false);
            getFilesDir().setExecutable(true, false);
            getFilesDir().setReadable(true, false);
            intDir.setExecutable(true, false);
            intDir.setReadable(true, false);
            File intFile = new File(intDir, destName);
            // Copy from mediaDir (already EXIF-fixed) instead of original uri
            File srcFile = new File(mediaDir, destName);
            try (InputStream in = new FileInputStream(srcFile);
                 OutputStream out = new FileOutputStream(intFile)) {
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) out.write(buf, 0, len);
            }
            intFile.setReadable(true, false);
        } catch (Exception e) {
            android.util.Log.e("VCAM", "saveToInternal: " + e.getMessage());
        }
    }

    private void fixExifOrientation(File photoFile) {
        try {
            ExifInterface exif = new ExifInterface(photoFile.getAbsolutePath());
            int orient = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            int deg = 0;
            if (orient == ExifInterface.ORIENTATION_ROTATE_90) deg = 90;
            else if (orient == ExifInterface.ORIENTATION_ROTATE_180) deg = 180;
            else if (orient == ExifInterface.ORIENTATION_ROTATE_270) deg = 270;
            if (deg == 0) return;
            Bitmap bmp = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
            if (bmp == null) return;
            Matrix m = new Matrix();
            m.postRotate(deg);
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            bmp.recycle();
            FileOutputStream fos = new FileOutputStream(photoFile);
            rotated.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();
            rotated.recycle();
        } catch (Exception e) {
            android.util.Log.e("VCAM", "fixExif: " + e);
        }
    }

    private void ensureDir() {
        File dir = new File(mediaDir);
        if (!dir.exists()) dir.mkdirs();
    }

    private boolean ensurePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_DENIED
                    || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_DENIED) {
                new AlertDialog.Builder(this)
                        .setTitle("Дозвіл на зберігання")
                        .setMessage("Потрібен доступ до сховища для роботи з файлами")
                        .setPositiveButton("Дозволити", (d, i) ->
                                requestPermissions(new String[]{
                                        Manifest.permission.READ_EXTERNAL_STORAGE,
                                        Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1))
                        .setNegativeButton("Скасувати", null)
                        .show();
                return false;
            }
        }
        return true;
    }

    // ── Switches ──

    private void writeModeFile() {
        try {
            File intDir = new File(getFilesDir(), "Camera1");
            if (!intDir.exists()) intDir.mkdirs();
            File intMode = new File(intDir, "mode.txt");
            boolean isOff = swDisable.isChecked();
            boolean isPhoto = rbModePhoto.isChecked();
            boolean isNoToast = swNoToast.isChecked();
            String content = (isOff ? "off:" : "") + (isPhoto ? "photo" : "live") + ":" + (isNoToast ? "notoast" : "toast");
            FileOutputStream fos = new FileOutputStream(intMode);
            fos.write(content.getBytes());
            fos.close();
        } catch (Exception ignored) {}
    }

    private void setupSwitch(Switch sw, String filename) {
        sw.setOnCheckedChangeListener((btn, checked) -> {
            if (!btn.isPressed()) return;
            if (!ensurePermission()) return;
            File f = new File(mediaDir, filename);
            try {
                if (checked && !f.exists()) f.createNewFile();
                else if (!checked && f.exists()) f.delete();
            } catch (IOException e) {
                Toast.makeText(this, "Помилка: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
            tintSwitch(sw, checked);
        });
    }

    private void tintSwitch(Switch sw, boolean on) {
        int thumbColor = on ? getColor(R.color.thumb_on) : getColor(R.color.thumb_off);
        int trackColor = on ? getColor(R.color.track_on) : getColor(R.color.track_off);
        sw.setThumbTintList(ColorStateList.valueOf(thumbColor));
        sw.setTrackTintList(ColorStateList.valueOf(trackColor));
    }

    // ── Sync UI ──

    private void syncUI() {
        if (mediaDir == null) return;

        File videoFile = new File(mediaDir, "virtual.mp4");
        boolean active = videoFile.exists();
        tvStatus.setText(active ? "Модуль активний" : "Немає virtual.mp4");
        tvStatus.setTextColor(getColor(active ? R.color.success : R.color.error));
        statusDot.setBackgroundResource(active ? R.drawable.status_dot_on : R.drawable.status_dot_off);
        tvPath.setText(mediaDir);

        loadVideoPreview(videoFile);

        File photoFile = new File(mediaDir, "1000.bmp");
        loadPhotoPreview(photoFile);

        File modeFile = new File(mediaDir, MODE_FILE);
        if (modeFile.exists()) rbModePhoto.setChecked(true);
        else rbModeLive.setChecked(true);
        // Read settings from internal mode.txt
        boolean noToastOn = false;
        boolean disableOn = false;
        try {
            File intMode = new File(new File(getFilesDir(), "Camera1"), "mode.txt");
            if (intMode.exists()) {
                byte[] buf = new byte[(int) intMode.length()];
                FileInputStream fis = new FileInputStream(intMode);
                fis.read(buf);
                fis.close();
                String content = new String(buf).trim();
                noToastOn = content.contains(":notoast");
                disableOn = content.startsWith("off:");
            }
        } catch (Exception ignored) {}
        swNoToast.setChecked(noToastOn);
        tintSwitch(swNoToast, noToastOn);
        swDisable.setChecked(disableOn);
        tintSwitch(swDisable, disableOn);
        boolean autoResizeOn = new File(new File(getFilesDir(), "Camera1"), "autoresize.flag").exists();
        swAutoResize.setChecked(autoResizeOn);
        tintSwitch(swAutoResize, autoResizeOn);
        writeModeFile();

        // Show detected camera resolution
        try {
            File camResFile = new File(new File(getFilesDir(), "Camera1"), "camres.txt");
            if (camResFile.exists()) {
                byte[] rb = new byte[(int) camResFile.length()];
                FileInputStream rfis = new FileInputStream(camResFile);
                rfis.read(rb); rfis.close();
                String res = new String(rb).trim();
                tvCamRes.setText("Розширення камери: " + res);
                tvCamRes.setVisibility(View.VISIBLE);
            } else {
                tvCamRes.setVisibility(View.GONE);
            }
        } catch (Exception ignored) {
            tvCamRes.setVisibility(View.GONE);
        }

        refreshTargetsList();
    }

    // ── Media previews ──

    private void loadVideoPreview(File videoFile) {
        if (!videoFile.exists()) {
            ivVideoThumb.setImageBitmap(null);
            tvVideoEmpty.setVisibility(View.VISIBLE);
            tvVideoDuration.setVisibility(View.GONE);
            tvVideoInfo.setText("—");
            return;
        }
        tvVideoEmpty.setVisibility(View.GONE);
        tvVideoName.setText("virtual.mp4");
        String sizeStr = formatSize(videoFile.length());
        try {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(videoFile.getAbsolutePath());
            Bitmap thumb = r.getFrameAtTime(0);
            if (thumb != null) {
                ivVideoThumb.setImageBitmap(thumb);
                ivVideoThumb.setClipToOutline(true);
            }
            String dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            r.release();
            if (dur != null) {
                long ms = Long.parseLong(dur);
                long sec = ms / 1000;
                tvVideoDuration.setText(String.format("%d:%02d", sec / 60, sec % 60));
                tvVideoDuration.setVisibility(View.VISIBLE);
            }
            String res = (w != null && h != null) ? w + "x" + h + "  " : "";
            tvVideoInfo.setText(res + sizeStr);
        } catch (Exception e) {
            tvVideoInfo.setText(sizeStr);
        }
    }

    private void loadPhotoPreview(File photoFile) {
        if (!photoFile.exists()) {
            ivPhotoThumb.setImageBitmap(null);
            tvPhotoEmpty.setVisibility(View.VISIBLE);
            tvPhotoInfo.setText("—");
            return;
        }
        tvPhotoEmpty.setVisibility(View.GONE);
        tvPhotoName.setText("1000.bmp");
        String sizeStr = formatSize(photoFile.length());
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 4;
            Bitmap bmp = BitmapFactory.decodeFile(photoFile.getAbsolutePath(), opts);
            if (bmp != null) {
                ivPhotoThumb.setImageBitmap(bmp);
                ivPhotoThumb.setClipToOutline(true);
                BitmapFactory.Options fullOpts = new BitmapFactory.Options();
                fullOpts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(photoFile.getAbsolutePath(), fullOpts);
                tvPhotoInfo.setText(fullOpts.outWidth + "x" + fullOpts.outHeight + "  " + sizeStr);
            } else {
                tvPhotoInfo.setText(sizeStr);
            }
        } catch (Exception e) {
            tvPhotoInfo.setText(sizeStr);
        }
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
