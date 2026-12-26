package com.example.vcam;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.InputConfiguration;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookMain implements IXposedHookLoadPackage {
    public static Surface mSurface;
    public static SurfaceTexture mSurfacetexture;
    public static MediaPlayer mMediaPlayer;
    public static SurfaceTexture fake_SurfaceTexture;
    public static Camera origin_preview_camera;

    public static Camera camera_onPreviewFrame;
    public static Camera start_preview_camera;
    public static volatile byte[] data_buffer = {0};
    public static volatile String boltOutputPath = null;
    public static volatile android.media.ImageReader.OnImageAvailableListener boltListener = null;
    public static volatile android.os.Handler boltListenerHandler = null;
    public static volatile android.media.ImageReader boltJpegReader = null;
    public static volatile Class<?> boltTakePictureClass = null;
    public static byte[] input;
    public static int mhight;
    public static int mwidth;
    public static boolean is_someone_playing;
    public static boolean is_hooked;
    public static VideoToFrames hw_decode_obj;
    public static VideoToFrames c2_hw_decode_obj;
    public static VideoToFrames c2_hw_decode_obj_1;
    public static SurfaceTexture c1_fake_texture;
    public static Surface c1_fake_surface;
    public static SurfaceHolder ori_holder;
    public static MediaPlayer mplayer1;
    public static Camera mcamera1;
    public int imageReaderFormat = 0;
    public static boolean is_first_hook_build = true;
    private volatile boolean isBolt = false;

    public static int onemhight;
    public static int onemwidth;
    public static Class camera_callback_calss;

    public static String video_path = "/storage/emulated/0/DCIM/Camera1/";
    public static volatile boolean livePreviewDisabled = false;
    private static volatile long lastModeSync = 0;
    public static volatile boolean noToast = false;
    public static volatile boolean moduleDisabled = false;
    public static volatile int camWidth = 0;
    public static volatile int camHeight = 0;

    public static Surface c2_preview_Surfcae;
    public static Surface c2_preview_Surfcae_1;
    public static Surface c2_reader_Surfcae;
    public static Surface c2_reader_Surfcae_1;
    public static MediaPlayer c2_player;
    public static MediaPlayer c2_player_1;
    public static Surface c2_virtual_surface;
    public static SurfaceTexture c2_virtual_surfaceTexture;
    public boolean need_recreate;
    public static CameraDevice.StateCallback c2_state_cb;
    public static CaptureRequest.Builder c2_builder;
    public static SessionConfiguration fake_sessionConfiguration;
    public static SessionConfiguration sessionConfiguration;
    public static OutputConfiguration outputConfiguration;
    public boolean need_to_show_toast = true;

    public int c2_ori_width = 1280;
    public int c2_ori_height = 720;

    public static Class c2_state_callback;
    public Context toast_content;

    private Set<String> readTargets() {
        Set<String> targets = new HashSet<>();
        File f = new File(Environment.getExternalStorageDirectory(), "DCIM/Camera1/target_apps.txt");
        if (!f.exists()) return targets;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) targets.add(line);
            }
        } catch (Exception ignored) {}
        return targets;
    }

    private void syncMediaFiles() {
        android.os.StrictMode.ThreadPolicy old = android.os.StrictMode.getThreadPolicy();
        android.os.StrictMode.setThreadPolicy(new android.os.StrictMode.ThreadPolicy.Builder().permitNetwork().build());
        try { syncMediaFilesInner(); } finally { android.os.StrictMode.setThreadPolicy(old); }
    }
    private void syncMediaFilesInner() {
        String[] files = {"virtual.mp4", "1000.bmp"};
        for (String name : files) {
            try {
                java.io.File dest = new java.io.File(video_path + name);
                java.net.Socket sock = new java.net.Socket("127.0.0.1", 18294);
                sock.getOutputStream().write(name.getBytes());
                sock.getOutputStream().flush();
                java.io.InputStream in = sock.getInputStream();
                byte[] szBuf = new byte[8];
                int rd = 0;
                while (rd < 8) { int r = in.read(szBuf, rd, 8 - rd); if (r < 0) break; rd += r; }
                long sz = 0;
                for (int i = 0; i < 8; i++) sz = (sz << 8) | (szBuf[i] & 0xff);
                if (sz == 0) { sock.close(); XposedBridge.log("\u3010VCAM\u3011" + name + ": server has no file"); continue; }
                if (dest.exists() && dest.length() == sz) { sock.close(); continue; }
                dest.getParentFile().mkdirs();
                java.io.FileOutputStream fos = new java.io.FileOutputStream(dest);
                byte[] buf = new byte[8192];
                long rem = sz;
                while (rem > 0) { int r = in.read(buf, 0, (int)Math.min(buf.length, rem)); if (r < 0) break; fos.write(buf, 0, r); rem -= r; }
                fos.close(); sock.close();
                XposedBridge.log("\u3010VCAM\u3011synced " + name + " (" + dest.length() + "b via tcp)");
            } catch (Throwable e) { XposedBridge.log("\u3010VCAM\u3011sync " + name + ": " + e); }
        }
        // Sync mode + settings
        try {
            java.net.Socket sock = new java.net.Socket("127.0.0.1", 18294);
            sock.getOutputStream().write("mode.txt".getBytes());
            sock.getOutputStream().flush();
            java.io.InputStream in = sock.getInputStream();
            byte[] szBuf = new byte[8];
            int rd = 0;
            while (rd < 8) { int r = in.read(szBuf, rd, 8 - rd); if (r < 0) break; rd += r; }
            long sz = 0;
            for (int i = 0; i < 8; i++) sz = (sz << 8) | (szBuf[i] & 0xff);
            if (sz > 0 && sz < 200) {
                byte[] data = new byte[(int)sz];
                rd = 0;
                while (rd < sz) { int r = in.read(data, rd, (int)(sz - rd)); if (r < 0) break; rd += r; }
                String content = new String(data).trim();
                // Format: "off:photo:notoast" or "live:toast" or just "photo"/"live"
                boolean wasDisabled = moduleDisabled;
                moduleDisabled = content.startsWith("off:");
                String rest = moduleDisabled ? content.substring(4) : content;
                String[] parts = rest.split(":");
                String mode = parts[0];
                livePreviewDisabled = "photo".equals(mode);
                noToast = parts.length > 1 && "notoast".equals(parts[1]);
                XposedBridge.log("\u3010VCAM\u3011disabled=" + moduleDisabled + " mode=" + mode + " livePreviewDisabled=" + livePreviewDisabled + " noToast=" + noToast);
                if (moduleDisabled && !wasDisabled) {
                    // Stop all active MediaPlayers when disable toggled on
                    try { if (c2_player != null) { c2_player.stop(); c2_player.release(); c2_player = null; } } catch (Throwable ignored) {}
                    try { if (c2_player_1 != null) { c2_player_1.stop(); c2_player_1.release(); c2_player_1 = null; } } catch (Throwable ignored) {}
                    try { if (mMediaPlayer != null) { mMediaPlayer.stop(); mMediaPlayer.release(); mMediaPlayer = null; } } catch (Throwable ignored) {}
                    try { if (mplayer1 != null) { mplayer1.stop(); mplayer1.release(); mplayer1 = null; } } catch (Throwable ignored) {}
                }
            }
            sock.close();
        } catch (Throwable e) { /* VCAM not running, keep current mode */ }
        // Report camera resolution back to VCAM
        if (camWidth > 0 && camHeight > 0) {
            try {
                java.net.Socket sock = new java.net.Socket("127.0.0.1", 18294);
                sock.getOutputStream().write(("camres:" + camWidth + "x" + camHeight).getBytes());
                sock.getOutputStream().flush();
                sock.close();
            } catch (Throwable ignored) {}
        }
    }

    private void showVcamToast() {
        if (toast_content == null || noToast) return;
        try {
            int w = camWidth > 0 ? camWidth : (mwidth > 0 ? mwidth : onemwidth);
            int h = camHeight > 0 ? camHeight : (mhight > 0 ? mhight : onemhight);
            String mode = livePreviewDisabled ? "Фото" : "Відео";
            final String msg = w > 0 ? "VCAM: " + mode + " " + w + "x" + h : "VCAM: " + mode;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                Toast.makeText(toast_content, msg, Toast.LENGTH_SHORT).show()
            );
        } catch (Throwable e) { XposedBridge.log("【VCAM】toast err: " + e); }
    }

    private void hookBoltTakePicture(final Class<?> imgCaptureClass, final XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            java.lang.reflect.Method targetMethod = null;
            for (java.lang.reflect.Method m : imgCaptureClass.getDeclaredMethods()) {
                if (m.getReturnType() != void.class) continue;
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length < 3) continue;
                boolean hasExecutor = false;
                for (Class<?> p : pts) { if (p == java.util.concurrent.Executor.class) { hasExecutor = true; break; } }
                if (hasExecutor) { targetMethod = m; break; }
            }
            if (targetMethod == null) {
                XposedBridge.log("\u3010VCAM-BOLT\u3011no takePicture-like method on " + imgCaptureClass.getName());
                for (java.lang.reflect.Method m : imgCaptureClass.getDeclaredMethods()) {
                    XposedBridge.log("  " + m.getName() + " " + java.util.Arrays.toString(m.getParameterTypes()) + " -> " + m.getReturnType().getName());
                }
                return;
            }
            final Class<?>[] paramTypes = targetMethod.getParameterTypes();
            XposedBridge.log("\u3010VCAM-BOLT\u3011found takePicture method: " + targetMethod.getName() + " " + java.util.Arrays.toString(paramTypes));
            XposedBridge.hookMethod(targetMethod, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (moduleDisabled) return;
                    Object outputFileOpts = null;
                    java.util.concurrent.Executor executor = null;
                    Object callback = null;
                    for (int i = 0; i < param.args.length; i++) {
                        if (param.args[i] instanceof java.util.concurrent.Executor) executor = (java.util.concurrent.Executor) param.args[i];
                        else if (outputFileOpts == null) outputFileOpts = param.args[i];
                        else callback = param.args[i];
                    }
                    XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture args: opts=" + (outputFileOpts != null ? outputFileOpts.getClass().getName() : "null") + " exec=" + (executor != null) + " cb=" + (callback != null ? callback.getClass().getName() : "null"));
                    if (callback == null) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: no callback"); return; }
                    java.io.File outFile = null;
                    if (outputFileOpts != null) {
                        try {
                            for (java.lang.reflect.Field f : outputFileOpts.getClass().getDeclaredFields()) {
                                if (f.getType() == java.io.File.class) { f.setAccessible(true); outFile = (java.io.File) f.get(outputFileOpts); break; }
                            }
                        } catch (Throwable ignored) {}
                    }
                    if (outFile == null && boltOutputPath != null) outFile = new java.io.File(boltOutputPath);
                    if (outFile == null) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: no output file"); return; }
                    byte[] jpeg = null;
                    boolean isPhotoOnlyMode = livePreviewDisabled;
                    try {
                        if (isPhotoOnlyMode) {
                            java.io.File photoFile = new java.io.File(video_path + "1000.bmp");
                            if (!photoFile.exists()) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: no 1000.bmp at " + video_path); return; }
                            Bitmap bmp = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
                            if (bmp == null) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: decode 1000.bmp failed"); return; }
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            bmp.compress(Bitmap.CompressFormat.JPEG, 95, baos);
                            jpeg = baos.toByteArray();
                            bmp.recycle();
                        } else {
                            String vidPath = video_path + "virtual.mp4";
                            java.io.File fakeVideo = new java.io.File(vidPath);
                            if (!fakeVideo.exists()) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: no virtual.mp4 at " + vidPath); return; }
                            android.media.MediaMetadataRetriever ret = new android.media.MediaMetadataRetriever();
                            java.io.FileInputStream fis = new java.io.FileInputStream(fakeVideo);
                            ret.setDataSource(fis.getFD());
                            fis.close();
                            long dur = Long.parseLong(ret.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) * 1000;
                            long pos = (long)(Math.random() * dur);
                            Bitmap bmp = ret.getFrameAtTime(pos, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            ret.release();
                            if (bmp == null) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture: no frame"); return; }
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            bmp.compress(Bitmap.CompressFormat.JPEG, 95, baos);
                            jpeg = baos.toByteArray();
                            bmp.recycle();
                        }
                    } catch (Throwable e) { XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture jpeg err: " + e); return; }
                    java.io.FileOutputStream fos = new java.io.FileOutputStream(outFile);
                    fos.write(jpeg);
                    fos.close();
                    XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture wrote " + jpeg.length + "b to " + outFile.getAbsolutePath());
                    final Object cb = callback;
                    final java.io.File savedFile = outFile;
                    final java.util.concurrent.Executor exec = executor;
                    Runnable invokeCallback = new Runnable() {
                        public void run() {
                            try {
                                android.net.Uri savedUri = android.net.Uri.fromFile(savedFile);
                                // Find success method on callback by signature (R8 renamed onImageSaved)
                                java.lang.reflect.Method onSavedMethod = null;
                                for (java.lang.reflect.Method m : paramTypes[2].getDeclaredMethods()) {
                                    if (m.getParameterTypes().length == 1 && m.getReturnType() == void.class) {
                                        Class<?> pt = m.getParameterTypes()[0];
                                        if (pt != Object.class && pt != String.class && !Throwable.class.isAssignableFrom(pt) && !pt.getName().startsWith("android.") && !pt.getName().startsWith("java.")) {
                                            onSavedMethod = m; break;
                                        }
                                    }
                                }
                                // Get results class from the method parameter
                                Class<?> resultsClass = (onSavedMethod != null) ? onSavedMethod.getParameterTypes()[0] : null;
                                if (onSavedMethod != null) onSavedMethod.setAccessible(true);
                                XposedBridge.log("\u3010VCAM-BOLT\u3011onSaved=" + onSavedMethod + " resultsClass=" + resultsClass);
                                Object results = null;
                                if (resultsClass != null) {
                                    for (java.lang.reflect.Constructor<?> c : resultsClass.getDeclaredConstructors()) {
                                        c.setAccessible(true);
                                        Class<?>[] pts = c.getParameterTypes();
                                        if (pts.length == 1 && pts[0] == android.net.Uri.class) {
                                            try { results = c.newInstance(savedUri); } catch (Throwable ign) {}
                                            break;
                                        }
                                    }
                                }
                                if (results == null && resultsClass != null) {
                                    try {
                                        String pkg = resultsClass.getName();
                                        int dot = pkg.lastIndexOf('.');
                                        String pkgPrefix = (dot > 0) ? pkg.substring(0, dot + 1) : "";
                                        ClassLoader cl = resultsClass.getClassLoader();
                                        java.lang.reflect.Field plf = cl.getClass().getSuperclass().getDeclaredField("pathList");
                                        plf.setAccessible(true);
                                        Object pathList = plf.get(cl);
                                        java.lang.reflect.Field def = pathList.getClass().getDeclaredField("dexElements");
                                        def.setAccessible(true);
                                        Object[] dexElements = (Object[]) def.get(pathList);
                                        for (Object elem : dexElements) {
                                            if (results != null) break;
                                            java.lang.reflect.Field dff = elem.getClass().getDeclaredField("dexFile");
                                            dff.setAccessible(true);
                                            dalvik.system.DexFile df = (dalvik.system.DexFile) dff.get(elem);
                                            if (df == null) continue;
                                            java.util.Enumeration<String> entries = df.entries();
                                            while (entries.hasMoreElements()) {
                                                String cn = entries.nextElement();
                                                if (!cn.startsWith(pkgPrefix)) continue;
                                                try {
                                                    Class<?> sub = cl.loadClass(cn);
                                                    if (resultsClass.isAssignableFrom(sub) && sub != resultsClass && !java.lang.reflect.Modifier.isAbstract(sub.getModifiers())) {
                                                        XposedBridge.log("\u3010VCAM-BOLT\u3011found concrete: " + cn);
                                                        for (java.lang.reflect.Constructor<?> c : sub.getDeclaredConstructors()) {
                                                            XposedBridge.log("【VCAM-BOLT】  ctor: " + java.util.Arrays.toString(c.getParameterTypes()));
                                                        }
                                                        // Try Uri ctor
                                                        for (java.lang.reflect.Constructor<?> c : sub.getDeclaredConstructors()) {
                                                            c.setAccessible(true);
                                                            Class<?>[] pts = c.getParameterTypes();
                                                            if (pts.length == 1 && pts[0] == android.net.Uri.class) { results = c.newInstance(savedUri); break; }
                                                        }
                                                        // Try no-arg ctor
                                                        if (results == null) {
                                                            for (java.lang.reflect.Constructor<?> c : sub.getDeclaredConstructors()) {
                                                                c.setAccessible(true);
                                                                if (c.getParameterTypes().length == 0) { results = c.newInstance(); break; }
                                                            }
                                                        }
                                                        // Try any single-arg with null
                                                        if (results == null) {
                                                            for (java.lang.reflect.Constructor<?> c : sub.getDeclaredConstructors()) {
                                                                c.setAccessible(true);
                                                                if (c.getParameterTypes().length == 1) {
                                                                    try { results = c.newInstance((Object) null); } catch (Throwable ign2) {}
                                                                    break;
                                                                }
                                                            }
                                                        }
                                                        // Try N-arg ctor with all nulls
                                                        if (results == null) {
                                                            for (java.lang.reflect.Constructor<?> c : sub.getDeclaredConstructors()) {
                                                                c.setAccessible(true);
                                                                Class<?>[] pts = c.getParameterTypes();
                                                                Object[] cArgs = new Object[pts.length];
                                                                try {
                                                                    results = c.newInstance(cArgs);
                                                                    XposedBridge.log("【VCAM-BOLT】ctor(" + pts.length + " nulls) OK");
                                                                } catch (Throwable ce) { XposedBridge.log("【VCAM-BOLT】ctor(" + pts.length + " nulls) err: " + (ce.getCause() != null ? ce.getCause() : ce)); }
                                                                break;
                                                            }
                                                        }
                                                        // Unsafe on concrete
                                                        if (results == null) {
                                                            try {
                                                                Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
                                                                java.lang.reflect.Field uf = unsafeClass.getDeclaredField("theUnsafe");
                                                                uf.setAccessible(true);
                                                                Object unsafe = uf.get(null);
                                                                java.lang.reflect.Method allocM = unsafeClass.getMethod("allocateInstance", Class.class);
                                                                results = allocM.invoke(unsafe, sub);
                                                                XposedBridge.log("【VCAM-BOLT】Unsafe on concrete OK");
                                                            } catch (Throwable ux) { XposedBridge.log("【VCAM-BOLT】Unsafe concrete err: " + ux); }
                                                        }
                                                        // Set Uri field
                                                        if (results != null) {
                                                            for (java.lang.reflect.Field fld : sub.getDeclaredFields()) { if (fld.getType() == android.net.Uri.class) { fld.setAccessible(true); fld.set(results, savedUri); break; } }
                                                            for (java.lang.reflect.Field fld : resultsClass.getDeclaredFields()) { if (fld.getType() == android.net.Uri.class) { fld.setAccessible(true); fld.set(results, savedUri); break; } }
                                                            XposedBridge.log("【VCAM-BOLT】created results via " + sub.getName());
                                                        }
                                                        break;
                                                    }
                                                } catch (Throwable ign) {}
                                            }
                                        }
                                    } catch (Throwable ex) { XposedBridge.log("\u3010VCAM-BOLT\u3011scan err: " + ex); }
                                }
                                if (results == null && resultsClass != null) {
                                    try {
                                        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
                                        java.lang.reflect.Field uf = unsafeClass.getDeclaredField("theUnsafe");
                                        uf.setAccessible(true);
                                        Object unsafe = uf.get(null);
                                        java.lang.reflect.Method allocM = unsafeClass.getMethod("allocateInstance", Class.class);
                                        results = allocM.invoke(unsafe, resultsClass);
                                        for (java.lang.reflect.Field fld : resultsClass.getDeclaredFields()) { if (fld.getType() == android.net.Uri.class) { fld.setAccessible(true); fld.set(results, savedUri); break; } }
                                        XposedBridge.log("\u3010VCAM-BOLT\u3011Unsafe result: " + results);
                                    } catch (Throwable ex) { XposedBridge.log("\u3010VCAM-BOLT\u3011Unsafe err: " + ex); }
                                }
                                // Set savedUri in An.z superclass Object fields
                                if (results != null) {
                                    for (java.lang.reflect.Field sf : resultsClass.getDeclaredFields()) {
                                        sf.setAccessible(true);
                                        if (sf.getType() == Object.class) { sf.set(results, savedUri); }
                                    }
                                }
                                // Resume continuation directly instead of calling c() state machine
                                Object continuation = null;
                                for (java.lang.reflect.Field f : cb.getClass().getDeclaredFields()) {
                                    f.setAccessible(true);
                                    Object val = f.get(cb);
                                    if (val != null && val.toString().contains("CancellableContinuation")) {
                                        continuation = val;
                                        break;
                                    }
                                }
                                if (continuation != null && results != null) {
                                    XposedBridge.log("\u3010VCAM-BOLT\u3011resuming continuation: " + continuation.getClass().getName());
                                    java.lang.reflect.Method resumeWith = null;
                                    for (java.lang.reflect.Method m : continuation.getClass().getMethods()) {
                                        if (m.getName().equals("resumeWith") && m.getParameterTypes().length == 1) { resumeWith = m; break; }
                                    }
                                    if (resumeWith != null) {
                                        resumeWith.invoke(continuation, results);
                                        XposedBridge.log("\u3010VCAM-BOLT\u3011resume OK!");
                                    } else {
                                        XposedBridge.log("\u3010VCAM-BOLT\u3011no resumeWith found");
                                    }
                                } else {
                                    XposedBridge.log("\u3010VCAM-BOLT\u3011no continuation or results: cont=" + continuation + " res=" + results);
                                }
                            } catch (Throwable e) {
                                XposedBridge.log("【VCAM-BOLT】takePicture callback err: " + e);
                                if (e.getCause() != null) XposedBridge.log("【VCAM-BOLT】cause: " + e.getCause());
                                if (e.getCause() != null) XposedBridge.log("【VCAM-BOLT】causeStack: " + android.util.Log.getStackTraceString(e.getCause()));
                                // dump callback fields
                                XposedBridge.log("【VCAM-BOLT】cb class: " + cb.getClass().getName());
                                for (java.lang.reflect.Field f : cb.getClass().getDeclaredFields()) {
                                    f.setAccessible(true);
                                    try { XposedBridge.log("【VCAM-BOLT】  cb." + f.getName() + " : " + f.getType().getName() + " = " + f.get(cb)); } catch (Throwable x) {}
                                }
                            }
                        }
                    };
                    if (exec != null) exec.execute(invokeCallback);
                    else new android.os.Handler(android.os.Looper.getMainLooper()).post(invokeCallback);
                    param.setResult(null);
                    XposedBridge.log("\u3010VCAM-BOLT\u3011takePicture intercepted!");
                }
            });
            XposedBridge.log("\u3010VCAM-BOLT\u3011hookBoltTakePicture OK on " + imgCaptureClass.getName());
        } catch (Throwable e) {
            XposedBridge.log("\u3010VCAM-BOLT\u3011hookBoltTakePicture failed: " + e);
        }
    }

    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) throws Exception {

        // Target filtering: if target_apps.txt exists and non-empty, only hook listed packages
        Set<String> targets = readTargets();
        if (!targets.isEmpty() && !targets.contains(lpparam.packageName)) {
            return;
        }

        isBolt = "com.bolt.deliverycourier".equals(lpparam.packageName);

        // --- ПОЧАТОК: ІДЕАЛЬНА ПІДМІНА ТІЛЬКИ ДЛЯ BOLT COURIER (ВАРІАНТ Б - З ВІДЕО) ---
        if (lpparam.processName != null && lpparam.processName.contains("bolt")) {
            if (isBolt) {
                XposedBridge.log("【VCAM-BOLT】Активовано режим: Випадковий кадр з virtual.mp4");
                
                XC_MethodHook imageReaderHook = new XC_MethodHook() {
                    private volatile byte[] cachedJpeg = null;
                    private volatile android.media.ImageReader cachedFakeReader = null;
                    private volatile android.media.Image cachedFakeImage = null;

                    private byte[] getJpeg(int w, int h) {
                        if (cachedJpeg != null) return cachedJpeg;
                        try {
                            String publicPath = Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/virtual.mp4";
                            String privatePath = "/storage/emulated/0/Android/data/com.bolt.deliverycourier/files/Camera1/virtual.mp4";
                            File fakeVideo = new File(privatePath);
                            if (!fakeVideo.exists()) fakeVideo = new File(publicPath);
                            if (!fakeVideo.exists()) return null;
                            android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
                            try {
                                java.io.FileInputStream fis = new java.io.FileInputStream(fakeVideo);
                                retriever.setDataSource(fis.getFD());
                                fis.close();
                            } catch (Throwable e) {
                                retriever.setDataSource(fakeVideo.getAbsolutePath());
                            }
                            Bitmap bmp = retriever.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            retriever.release();
                            if (bmp == null) return null;
                            Bitmap scaled = Bitmap.createScaledBitmap(bmp, w, h, true);
                            if (scaled != bmp) bmp.recycle();
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            scaled.compress(Bitmap.CompressFormat.JPEG, 95, baos);
                            byte[] jpeg = baos.toByteArray();
                            scaled.recycle();
                            cachedJpeg = jpeg;
                            return jpeg;
                        } catch (Throwable e) { return null; }
                    }

                    private android.media.Image makeFakeImage(int w, int h, byte[] jpegBytes) {
                        if (cachedFakeImage != null) {
                            try {
                                cachedFakeImage.getPlanes();
                                cachedFakeImage.getPlanes()[0].getBuffer().position(0);
                                return cachedFakeImage;
                            } catch (Throwable e) {
                                cachedFakeImage = null;
                                cachedFakeReader = null;
                            }
                        }
                        try {
                            final int fw = w, fh = h;
                            final byte[] jb = jpegBytes;
                            final Bitmap rgba = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888);
                            rgba.eraseColor(0xFF808080);
                            final android.media.Image[] out = {null};
                            final android.media.ImageReader[] rdr = {null};
                            Thread t = new Thread() {
                                public void run() {
                                    try {
                                        android.os.Looper.prepare();
                                        android.media.ImageReader r = android.media.ImageReader.newInstance(fw, fh, android.graphics.PixelFormat.RGBA_8888, 2);
                                        android.media.ImageWriter wr = android.media.ImageWriter.newInstance(r.getSurface(), 1);
                                        android.media.Image inp = wr.dequeueInputImage();
                                        rgba.copyPixelsToBuffer(inp.getPlanes()[0].getBuffer());
                                        rgba.recycle();
                                        wr.queueInputImage(inp);
                                        wr.close();
                                        android.media.Image img = r.acquireNextImage();
                                        if (img != null) {
                                            Class c = img.getClass();
                                            java.lang.reflect.Field ff = c.getDeclaredField("mFormat");
                                            ff.setAccessible(true); ff.set(img, 256);
                                            java.lang.reflect.Field tf = c.getDeclaredField("mTimestamp");
                                            tf.setAccessible(true); tf.set(img, System.nanoTime());
                                            android.media.Image.Plane[] p = img.getPlanes();
                                            Class pc = p[0].getClass();
                                            java.lang.reflect.Field bf = pc.getDeclaredField("mBuffer");
                                            bf.setAccessible(true); bf.set(p[0], java.nio.ByteBuffer.wrap(jb));
                                            java.lang.reflect.Field pf = pc.getDeclaredField("mPixelStride");
                                            pf.setAccessible(true); pf.set(p[0], 0);
                                            java.lang.reflect.Field rf = pc.getDeclaredField("mRowStride");
                                            rf.setAccessible(true); rf.set(p[0], 0);
                                            out[0] = img;
                                            rdr[0] = r;
                                        }
                                    } catch (Throwable e) {
                                        XposedBridge.log("\u3010VCAM-BOLT\u3011fake err: " + e);
                                    }
                                }
                            };
                            t.start(); t.join(3000);
                            cachedFakeImage = out[0];
                            cachedFakeReader = rdr[0];
                            return out[0];
                        } catch (Throwable e) { return null; }
                    }

                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        if (moduleDisabled || livePreviewDisabled) return;
                        try {
                            android.media.ImageReader origReader = (android.media.ImageReader) param.thisObject;
                            int fmt = origReader.getImageFormat();
                            if (fmt != 256) return;
                            int w = origReader.getWidth();
                            int h = origReader.getHeight();

                            byte[] jpeg = getJpeg(w, h);
                            if (jpeg == null) return;

                            android.media.Image fakeImg = makeFakeImage(w, h, jpeg);
                            if (fakeImg != null) {
                                param.setResult(fakeImg);
                                XposedBridge.log("\u3010VCAM-BOLT\u3011acquireNextImage " + w + "x" + h + " -> fake " + jpeg.length + "b");
                            }

                            String outPath = boltOutputPath;
                            if (outPath != null) {
                                File out = new File(outPath);
                                out.getParentFile().mkdirs();
                                java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
                                fos.write(jpeg);
                                fos.close();
                                XposedBridge.log("\u3010VCAM-BOLT\u3011wrote " + outPath);
                            }
                        } catch (Throwable e) {
                            XposedBridge.log("\u3010VCAM-BOLT\u3011err: " + e);
                        }
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                        if (param.hasThrowable()) {
                            param.setThrowable(null);
                            param.setResult(null);
                        }
                    }
                };

                try {
                    java.util.Set hooked1 = XposedBridge.hookAllMethods(android.media.ImageReader.class, "acquireNextImage", imageReaderHook);
                    java.util.Set hooked2 = XposedBridge.hookAllMethods(android.media.ImageReader.class, "acquireLatestImage", imageReaderHook);
                    XposedBridge.log("【VCAM-BOLT】Хуки зареєстровано: acquireNextImage=" + hooked1.size() + ", acquireLatestImage=" + hooked2.size());
                } catch (Throwable e) {
                    XposedBridge.log("【VCAM-BOLT】ПОМИЛКА реєстрації хуків: " + e.toString());
                }

                try {
                    XposedBridge.hookAllMethods(android.media.ImageReader.class, "setOnImageAvailableListener", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            android.media.ImageReader reader = (android.media.ImageReader) param.thisObject;
                            if (reader.getImageFormat() == 256 && param.args[0] != null) {
                                boltJpegReader = reader;
                                boltListener = (android.media.ImageReader.OnImageAvailableListener) param.args[0];
                                boltListenerHandler = param.args.length > 1 ? (android.os.Handler) param.args[1] : null;
                                XposedBridge.log("\u3010VCAM-BOLT\u3011saved listener=" + param.args[0].getClass().getName() + " handler=" + (boltListenerHandler != null));
                            }
                        }
                    });
                    XposedBridge.log("【VCAM-BOLT】setOnImageAvailableListener hook OK");
                } catch (Throwable e) {
                    XposedBridge.log("【VCAM-BOLT】listener hook err: " + e);
                }

                try {
                    XposedBridge.hookAllMethods(android.util.Log.class, "println_native", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            if (param.args.length >= 4 && param.args[2] instanceof String && param.args[3] instanceof String) {
                                String tag = (String) param.args[2];
                                String msg = (String) param.args[3];
                                if ("System.out".equals(tag) && msg.contains("outputFile=") && msg.contains("verification")) {
                                    int idx = msg.indexOf("outputFile=");
                                    String sub = msg.substring(idx + 11);
                                    int end = sub.indexOf(")");
                                    if (end < 0) end = sub.indexOf(",");
                                    if (end < 0) end = sub.length();
                                    String path = sub.substring(0, end).trim();
                                    boltOutputPath = path;
                                    XposedBridge.log("\u3010VCAM-BOLT\u3011captured outputFile: " + path);
                                }
                            }
                        }
                    });
                    XposedBridge.log("【VCAM-BOLT】Log.println_native hook OK");
                } catch (Throwable e) {
                    XposedBridge.log("【VCAM-BOLT】Log hook err: " + e);
                }

                try {
                    Class<?> handlerClass = lpparam.classLoader.loadClass("eu.bolt.coroutines.base.g");
                    XposedBridge.hookAllMethods(handlerClass, "handleException", new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            Throwable realErr = (Throwable) param.args[1];
                            XposedBridge.log("【VCAM-BOLT】REAL ERROR: " + realErr);
                            if (realErr != null) {
                                XposedBridge.log("【VCAM-BOLT】STACK: " + android.util.Log.getStackTraceString(realErr));
                            }
                            try {
                                java.lang.reflect.Field[] fields = param.thisObject.getClass().getDeclaredFields();
                                for (java.lang.reflect.Field fld : fields) {
                                    if (fld.getType() == String.class) {
                                        fld.setAccessible(true);
                                        if (fld.get(param.thisObject) == null) {
                                            fld.set(param.thisObject, "release");
                                            XposedBridge.log("【VCAM-BOLT】set " + fld.getName() + " = release");
                                        }
                                    }
                                }
                            } catch (Throwable ex) {
                                XposedBridge.log("【VCAM-BOLT】field err: " + ex);
                            }
                        }
                    });
                    XposedBridge.log("【VCAM-BOLT】handleException hook OK");
                } catch (Throwable e2) {
                    XposedBridge.log("【VCAM-BOLT】handleException failed: " + e2);
                }

                try {
                    XposedBridge.hookAllMethods(
                        lpparam.classLoader.loadClass("kotlin.jvm.internal.Intrinsics"),
                        "throwUninitializedPropertyAccessException",
                        new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                String prop = (String) param.args[0];
                                XposedBridge.log("【VCAM-BOLT】lateinit check: " + prop);
                                if ("buildType".equals(prop)) {
                                    XposedBridge.log("【VCAM-BOLT】suppressed buildType throw");
                                    param.setResult(null);
                                }
                            }
                        });
                    XposedBridge.log("【VCAM-BOLT】Intrinsics hook OK");
                } catch (Throwable e3) {
                    XposedBridge.log("【VCAM-BOLT】Intrinsics hook failed: " + e3);
                }

                try {
                    Class<?> diA = lpparam.classLoader.loadClass("di.a");
                    XposedBridge.hookAllMethods(diA, "g", new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            if (param.hasThrowable()) {
                                XposedBridge.log("【VCAM-BOLT】di.a.g() threw: " + param.getThrowable());
                                param.setThrowable(null);
                                param.setResult("release");
                            }
                        }
                    });
                    XposedBridge.log("【VCAM-BOLT】di.a.g hook OK");
                } catch (Throwable e4) {
                    XposedBridge.log("【VCAM-BOLT】di.a.g hook failed: " + e4);
                }

                try {
                    Class<?> imgCapture = lpparam.classLoader.loadClass("B.X");
                    boltTakePictureClass = imgCapture;
                    hookBoltTakePicture(imgCapture, lpparam);
                } catch (Throwable e6) {
                    XposedBridge.log("\u3010VCAM-BOLT\u3011B.X hook failed: " + e6);
                }
            }
        }
        // --- КІНЕЦЬ: ІДЕАЛЬНА ПІДМІНА ДЛЯ BOLT (без return — загальні Camera2 хуки теж реєструються) ---

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "setPreviewTexture", SurfaceTexture.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                File file = new File(video_path + "virtual.mp4");
                if (file.exists()) {
                    File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                    if (moduleDisabled || control_file.exists()){
                        return;
                    }
                    if (moduleDisabled || livePreviewDisabled) return;
                    if (is_hooked) {
                        is_hooked = false;
                        return;
                    }
                    if (param.args[0] == null) {
                        return;
                    }
                    if (param.args[0].equals(c1_fake_texture)) {
                        return;
                    }
                    if (origin_preview_camera != null && origin_preview_camera.equals(param.thisObject)) {
                        param.args[0] = fake_SurfaceTexture;
                        XposedBridge.log("【VCAM】发现重复" + origin_preview_camera.toString());
                        return;
                    } else {
                        XposedBridge.log("【VCAM】创建预览");
                    }

                    origin_preview_camera = (Camera) param.thisObject;
                    mSurfacetexture = (SurfaceTexture) param.args[0];
                    if (fake_SurfaceTexture == null) {
                        fake_SurfaceTexture = new SurfaceTexture(10);
                    } else {
                        fake_SurfaceTexture.release();
                        fake_SurfaceTexture = new SurfaceTexture(10);
                    }
                    param.args[0] = fake_SurfaceTexture;
                } else {
                    File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                    need_to_show_toast = !toast_control.exists();
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.camera2.CameraManager", lpparam.classLoader, "openCamera", String.class, CameraDevice.StateCallback.class, Handler.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (param.args[1] == null) {
                    return;
                }
                boolean sameCallback = param.args[1].equals(c2_state_cb);
                c2_state_cb = (CameraDevice.StateCallback) param.args[1];
                c2_state_callback = param.args[1].getClass();
                File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                if (moduleDisabled || control_file.exists()) {
                    return;
                }
                syncMediaFiles();
                if (moduleDisabled || livePreviewDisabled) return;
                File file = new File(video_path + "virtual.mp4");
                if (!file.exists()) return;
                if (sameCallback) return;
                XposedBridge.log("【VCAM】Camera2 init: " + c2_state_callback.toString());
                is_first_hook_build = true;
                process_camera2_init(c2_state_callback);
            }
        });


        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            XposedHelpers.findAndHookMethod("android.hardware.camera2.CameraManager", lpparam.classLoader, "openCamera", String.class, Executor.class, CameraDevice.StateCallback.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    if (param.args[2] == null) {
                        return;
                    }
                    boolean sameCallback2 = param.args[2].equals(c2_state_cb);
                    c2_state_cb = (CameraDevice.StateCallback) param.args[2];
                    File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                    if (moduleDisabled || control_file.exists()) {
                        return;
                    }
                    syncMediaFiles();
                    if (moduleDisabled || livePreviewDisabled) return;
                    File file = new File(video_path + "virtual.mp4");
                    if (!file.exists()) return;
                    if (sameCallback2) return;
                    c2_state_callback = param.args[2].getClass();
                    XposedBridge.log("【VCAM】Camera2 init (executor): " + c2_state_callback.toString());
                    is_first_hook_build = true;
                    process_camera2_init(c2_state_callback);
                }
            });
        }


        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "setPreviewCallbackWithBuffer", Camera.PreviewCallback.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args[0] != null) {
                    process_callback(param);
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "addCallbackBuffer", byte[].class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args[0] != null) {
                    param.args[0] = new byte[((byte[]) param.args[0]).length];
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "setPreviewCallback", Camera.PreviewCallback.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args[0] != null) {
                    process_callback(param);
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "setOneShotPreviewCallback", Camera.PreviewCallback.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args[0] != null) {
                    process_callback(param);
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "takePicture", Camera.ShutterCallback.class, Camera.PictureCallback.class, Camera.PictureCallback.class, Camera.PictureCallback.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (moduleDisabled) return;
                XposedBridge.log("【VCAM】4参数拍照");
                if (param.args[1] != null) {
                    process_a_shot_YUV(param);
                }

                if (param.args[3] != null) {
                    process_a_shot_jpeg(param, 3);
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.media.MediaRecorder", lpparam.classLoader, "setCamera", Camera.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                super.beforeHookedMethod(param);
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                XposedBridge.log("【VCAM】[record]" + lpparam.packageName);
                if (toast_content != null && need_to_show_toast) {
                    try {
                    }catch (Exception ee){
                        XposedBridge.log("【VCAM】[toast]" + Arrays.toString(ee.getStackTrace()));
                    }
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.app.Instrumentation", lpparam.classLoader, "callApplicationOnCreate", Application.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                super.afterHookedMethod(param);
                if (param.args[0] instanceof Application) {
                    try {
                        toast_content = ((Application) param.args[0]).getApplicationContext();
                    } catch (Exception ee) {
                        XposedBridge.log("【VCAM】" + ee.toString());
                    }
                    File force_private = new File(Environment.getExternalStorageDirectory().getAbsolutePath() + "/DCIM/Camera1/private_dir.jpg");
                    if (toast_content != null) {//后半段用于强制私有目录
                        int auth_statue = 0;
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            try {
                                auth_statue += (toast_content.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) + 1);
                            } catch (Exception ee) {
                                XposedBridge.log("【VCAM】[permission-check]" + ee.toString());
                            }
                            try {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    auth_statue += (toast_content.checkSelfPermission(Manifest.permission.MANAGE_EXTERNAL_STORAGE) + 1);
                                }
                            } catch (Exception ee) {
                                XposedBridge.log("【VCAM】[permission-check]" + ee.toString());
                            }
                        }else {
                            if (toast_content.checkCallingPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED ){
                                auth_statue = 2;
                            }
                        }
                        //权限判断完毕
                        if (auth_statue < 1 || force_private.exists()) {
                            File shown_file = new File(toast_content.getExternalFilesDir(null).getAbsolutePath() + "/Camera1/");
                            if ((!shown_file.isDirectory()) && shown_file.exists()) {
                                shown_file.delete();
                            }
                            if (!shown_file.exists()) {
                                shown_file.mkdir();
                            }
                            shown_file = new File(toast_content.getExternalFilesDir(null).getAbsolutePath() + "/Camera1/" + "has_shown");
                            File toast_force_file = new File(Environment.getExternalStorageDirectory().getPath()+ "/DCIM/Camera1/force_show.jpg");
                            if ((!lpparam.packageName.equals(BuildConfig.APPLICATION_ID)) && ((!shown_file.exists()) || toast_force_file.exists())) {
                                try {
                                    FileOutputStream fos = new FileOutputStream(toast_content.getExternalFilesDir(null).getAbsolutePath() + "/Camera1/" + "has_shown");
                                    String info = "shown";
                                    fos.write(info.getBytes());
                                    fos.flush();
                                    fos.close();
                                } catch (Exception e) {
                                    XposedBridge.log("【VCAM】[switch-dir]" + e.toString());
                                }
                            }
                            video_path = toast_content.getExternalFilesDir(null).getAbsolutePath() + "/Camera1/";
                            syncMediaFiles();
                        }else {
                            video_path = Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/";
                        }
                    } else {
                        video_path = Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/";
                        File uni_DCIM_path = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/");
                        if (uni_DCIM_path.canWrite()) {
                            File uni_Camera1_path = new File(video_path);
                            if (!uni_Camera1_path.exists()) {
                                uni_Camera1_path.mkdir();
                            }
                        }
                    }
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "startPreview", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                // Get camera resolution
                try {
                    Camera cam = (Camera) param.thisObject;
                    Camera.Size previewSize = cam.getParameters().getPreviewSize();
                    if (previewSize != null) {
                        camWidth = previewSize.width;
                        camHeight = previewSize.height;
                    }
                } catch (Throwable ignored) {}
                syncMediaFiles();
                showVcamToast();
                File file = new File(video_path + "virtual.mp4");
                if (!file.exists()) return;
                if (moduleDisabled || livePreviewDisabled) return;
                is_someone_playing = false;
                XposedBridge.log("【VCAM】开始预览");
                start_preview_camera = (Camera) param.thisObject;
                if (ori_holder != null) {

                    if (mplayer1 == null) {
                        mplayer1 = new MediaPlayer();
                    } else {
                        mplayer1.release();
                        mplayer1 = null;
                        mplayer1 = new MediaPlayer();
                    }
                    if (!ori_holder.getSurface().isValid() || ori_holder == null) {
                        return;
                    }
                    mplayer1.setSurface(ori_holder.getSurface());
                    File sfile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no-silent.jpg");
                    if (!(sfile.exists() && (!is_someone_playing))) {
                        mplayer1.setVolume(0, 0);
                        is_someone_playing = false;
                    } else {
                        is_someone_playing = true;
                    }
                    mplayer1.setLooping(true);

                    mplayer1.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                        @Override
                        public void onPrepared(MediaPlayer mp) {
                            mplayer1.start();
                        }
                    });

                    try {
                        mplayer1.setDataSource(video_path + "virtual.mp4");
                        mplayer1.prepare();
                    } catch (IOException e) {
                        XposedBridge.log("【VCAM】" + e.toString());
                    }
                }


                if (mSurfacetexture != null) {
                    if (mSurface == null) {
                        mSurface = new Surface(mSurfacetexture);
                    } else {
                        mSurface.release();
                        mSurface = new Surface(mSurfacetexture);
                    }

                    if (mMediaPlayer == null) {
                        mMediaPlayer = new MediaPlayer();
                    } else {
                        mMediaPlayer.release();
                        mMediaPlayer = new MediaPlayer();
                    }

                    mMediaPlayer.setSurface(mSurface);

                    File sfile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no-silent.jpg");
                    if (!(sfile.exists() && (!is_someone_playing))) {
                        mMediaPlayer.setVolume(0, 0);
                        is_someone_playing = false;
                    } else {
                        is_someone_playing = true;
                    }
                    mMediaPlayer.setLooping(true);

                    mMediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                        @Override
                        public void onPrepared(MediaPlayer mp) {
                            mMediaPlayer.start();
                        }
                    });

                    try {
                        mMediaPlayer.setDataSource(video_path + "virtual.mp4");
                        mMediaPlayer.prepare();
                    } catch (IOException e) {
                        XposedBridge.log("【VCAM】" + e.toString());
                    }
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.Camera", lpparam.classLoader, "setPreviewDisplay", SurfaceHolder.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】添加Surfaceview预览");
                File file = new File(video_path + "virtual.mp4");
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                if (!file.exists()) {
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    return;
                }
                File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                if (moduleDisabled || control_file.exists()) {
                    return;
                }
                if (moduleDisabled || livePreviewDisabled) return;
                mcamera1 = (Camera) param.thisObject;
                ori_holder = (SurfaceHolder) param.args[0];
                if (c1_fake_texture == null) {
                    c1_fake_texture = new SurfaceTexture(11);
                } else {
                    c1_fake_texture.release();
                    c1_fake_texture = null;
                    c1_fake_texture = new SurfaceTexture(11);
                }

                if (c1_fake_surface == null) {
                    c1_fake_surface = new Surface(c1_fake_texture);
                } else {
                    c1_fake_surface.release();
                    c1_fake_surface = null;
                    c1_fake_surface = new Surface(c1_fake_texture);
                }
                is_hooked = true;
                mcamera1.setPreviewTexture(c1_fake_texture);
                param.setResult(null);
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.camera2.CaptureRequest.Builder", lpparam.classLoader, "addTarget", Surface.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {

                if (param.args[0] == null) {
                    return;
                }
                if (param.thisObject == null) {
                    return;
                }
                File file = new File(video_path + "virtual.mp4");
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                if (!file.exists()) {
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    return;
                }
                if (param.args[0].equals(c2_virtual_surface)) {
                    return;
                }
                File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                if (moduleDisabled || control_file.exists()) {
                    return;
                }
                if (moduleDisabled || livePreviewDisabled) return;
                String surfaceInfo = param.args[0].toString();
                if (surfaceInfo.contains("Surface(name=null)")) {
                    if (c2_reader_Surfcae == null) {
                        c2_reader_Surfcae = (Surface) param.args[0];
                    } else {
                        if ((!c2_reader_Surfcae.equals(param.args[0])) && c2_reader_Surfcae_1 == null) {
                            c2_reader_Surfcae_1 = (Surface) param.args[0];
                        }
                    }
                } else {
                    if (c2_preview_Surfcae == null) {
                        c2_preview_Surfcae = (Surface) param.args[0];
                    } else {
                        if ((!c2_preview_Surfcae.equals(param.args[0])) && c2_preview_Surfcae_1 == null) {
                            c2_preview_Surfcae_1 = (Surface) param.args[0];
                        }
                    }
                }
                XposedBridge.log("【VCAM】添加目标：" + param.args[0].toString());
                param.args[0] = c2_virtual_surface;

            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.camera2.CaptureRequest.Builder", lpparam.classLoader, "removeTarget", Surface.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {

                if (param.args[0] == null) {
                    return;
                }
                if (param.thisObject == null) {
                    return;
                }
                File file = new File(video_path + "virtual.mp4");
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                if (!file.exists()) {
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    return;
                }
                File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                if (moduleDisabled || control_file.exists()) {
                    return;
                }
                if (moduleDisabled || livePreviewDisabled) return;
                Surface rm_surf = (Surface) param.args[0];
                if (rm_surf.equals(c2_preview_Surfcae)) {
                    c2_preview_Surfcae = null;
                }
                if (rm_surf.equals(c2_preview_Surfcae_1)) {
                    c2_preview_Surfcae_1 = null;
                }
                if (rm_surf.equals(c2_reader_Surfcae_1)) {
                    c2_reader_Surfcae_1 = null;
                }
                if (rm_surf.equals(c2_reader_Surfcae)) {
                    c2_reader_Surfcae = null;
                }

                XposedBridge.log("【VCAM】移除目标：" + param.args[0].toString());
            }
        });

        XposedHelpers.findAndHookMethod("android.hardware.camera2.CaptureRequest.Builder", lpparam.classLoader, "build", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (param.thisObject == null) {
                    return;
                }
                if (param.thisObject.equals(c2_builder)) {
                    return;
                }
                c2_builder = (CaptureRequest.Builder) param.thisObject;
                // Periodic mode sync for Camera2 (every 3s)
                long now = System.currentTimeMillis();
                if (now - lastModeSync > 3000) {
                    lastModeSync = now;
                    try { syncMediaFiles(); } catch (Throwable ignored) {}
                }
                if (moduleDisabled) return;
                File file = new File(video_path + "virtual.mp4");
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                if (!file.exists() && need_to_show_toast) {
                    if (toast_content != null) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    return;
                }

                File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                if (moduleDisabled || control_file.exists()) {
                    return;
                }
                if (moduleDisabled || livePreviewDisabled) return;
                XposedBridge.log("【VCAM】开始build请求");
                process_camera2_play();

                if (boltListener != null && boltJpegReader != null) {
                    final android.media.ImageReader.OnImageAvailableListener listener = boltListener;
                    final android.media.ImageReader reader = boltJpegReader;
                    final android.os.Handler handler = boltListenerHandler;
                    Runnable trigger = new Runnable() {
                        public void run() {
                            XposedBridge.log("\u3010VCAM-BOLT\u3011triggering OnImageAvailableListener");
                            listener.onImageAvailable(reader);
                        }
                    };
                    if (handler != null) {
                        handler.postDelayed(trigger, 200);
                    } else {
                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(trigger, 200);
                    }
                }
            }
        });

        XposedHelpers.findAndHookMethod("android.media.ImageReader", lpparam.classLoader, "newInstance", int.class, int.class, int.class, int.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                XposedBridge.log("【VCAM】应用创建了渲染器：宽：" + param.args[0] + " 高：" + param.args[1] + "格式" + param.args[2]);
                c2_ori_width = (int) param.args[0];
                c2_ori_height = (int) param.args[1];
                imageReaderFormat = (int) param.args[2];
                camWidth = c2_ori_width;
                camHeight = c2_ori_height;
                showVcamToast();
            }
        });


        XposedHelpers.findAndHookMethod("android.hardware.camera2.CameraCaptureSession.CaptureCallback", lpparam.classLoader, "onCaptureFailed", CameraCaptureSession.class, CaptureRequest.class, CaptureFailure.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        XposedBridge.log("【VCAM】onCaptureFailed" + "原因：" + ((CaptureFailure) param.args[2]).getReason());

                    }
                });
    }

    private void process_camera2_play() {

        if (c2_reader_Surfcae != null && !isBolt) {
            if (c2_hw_decode_obj != null) {
                c2_hw_decode_obj.stopDecode();
                c2_hw_decode_obj = null;
            }

            c2_hw_decode_obj = new VideoToFrames();
            try {
                if (imageReaderFormat == 256) {
                    c2_hw_decode_obj.setSaveFrames("null", OutputImageFormat.JPEG);
                } else {
                    c2_hw_decode_obj.setSaveFrames("null", OutputImageFormat.NV21);
                }
                c2_hw_decode_obj.set_surfcae(c2_reader_Surfcae);
                c2_hw_decode_obj.decode(video_path + "virtual.mp4");
            } catch (Throwable throwable) {
                XposedBridge.log("【VCAM】" + throwable);
            }
        }

        if (c2_reader_Surfcae_1 != null && !isBolt) {
            if (c2_hw_decode_obj_1 != null) {
                c2_hw_decode_obj_1.stopDecode();
                c2_hw_decode_obj_1 = null;
            }

            c2_hw_decode_obj_1 = new VideoToFrames();
            try {
                if (imageReaderFormat == 256) {
                    c2_hw_decode_obj_1.setSaveFrames("null", OutputImageFormat.JPEG);
                } else {
                    c2_hw_decode_obj_1.setSaveFrames("null", OutputImageFormat.NV21);
                }
                c2_hw_decode_obj_1.set_surfcae(c2_reader_Surfcae_1);
                c2_hw_decode_obj_1.decode(video_path + "virtual.mp4");
            } catch (Throwable throwable) {
                XposedBridge.log("【VCAM】" + throwable);
            }
        }


        if (c2_preview_Surfcae != null) {
            if (c2_player == null) {
                c2_player = new MediaPlayer();
            } else {
                c2_player.release();
                c2_player = new MediaPlayer();
            }
            c2_player.setSurface(c2_preview_Surfcae);
            File sfile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no-silent.jpg");
            if (!sfile.exists()) {
                c2_player.setVolume(0, 0);
            }
            c2_player.setLooping(true);

            try {
                c2_player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    public void onPrepared(MediaPlayer mp) {
                        c2_player.start();
                    }
                });
                c2_player.setDataSource(video_path + "virtual.mp4");
                c2_player.prepare();
            } catch (Exception e) {
                XposedBridge.log("【VCAM】[c2player][" + c2_preview_Surfcae.toString() + "]" + e);
            }
        }

        if (c2_preview_Surfcae_1 != null) {
            if (c2_player_1 == null) {
                c2_player_1 = new MediaPlayer();
            } else {
                c2_player_1.release();
                c2_player_1 = new MediaPlayer();
            }
            c2_player_1.setSurface(c2_preview_Surfcae_1);
            File sfile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no-silent.jpg");
            if (!sfile.exists()) {
                c2_player_1.setVolume(0, 0);
            }
            c2_player_1.setLooping(true);

            try {
                c2_player_1.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                    public void onPrepared(MediaPlayer mp) {
                        c2_player_1.start();
                    }
                });
                c2_player_1.setDataSource(video_path + "virtual.mp4");
                c2_player_1.prepare();
            } catch (Exception e) {
                XposedBridge.log("【VCAM】[c2player1]" + "[ " + c2_preview_Surfcae_1.toString() + "]" + e);
            }
        }
        XposedBridge.log("【VCAM】Camera2处理过程完全执行");
    }

    private Surface create_virtual_surface() {
        if (need_recreate) {
            if (c2_virtual_surfaceTexture != null) {
                c2_virtual_surfaceTexture.release();
                c2_virtual_surfaceTexture = null;
            }
            if (c2_virtual_surface != null) {
                c2_virtual_surface.release();
                c2_virtual_surface = null;
            }
            c2_virtual_surfaceTexture = new SurfaceTexture(15);
            c2_virtual_surface = new Surface(c2_virtual_surfaceTexture);
            need_recreate = false;
        } else {
            if (c2_virtual_surface == null) {
                need_recreate = true;
                c2_virtual_surface = create_virtual_surface();
            }
        }
        XposedBridge.log("【VCAM】【重建垃圾场】" + c2_virtual_surface.toString());
        return c2_virtual_surface;
    }

    private void process_camera2_init(Class hooked_class) {

        XposedHelpers.findAndHookMethod(hooked_class, "onOpened", CameraDevice.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                if (moduleDisabled || livePreviewDisabled) return;
                need_recreate = true;
                create_virtual_surface();
                if (c2_player != null) {
                    c2_player.stop();
                    c2_player.reset();
                    c2_player.release();
                    c2_player = null;
                }
                if (c2_hw_decode_obj_1 != null) {
                    c2_hw_decode_obj_1.stopDecode();
                    c2_hw_decode_obj_1 = null;
                }
                if (c2_hw_decode_obj != null) {
                    c2_hw_decode_obj.stopDecode();
                    c2_hw_decode_obj = null;
                }
                if (c2_player_1 != null) {
                    c2_player_1.stop();
                    c2_player_1.reset();
                    c2_player_1.release();
                    c2_player_1 = null;
                }
                c2_preview_Surfcae_1 = null;
                c2_reader_Surfcae_1 = null;
                c2_reader_Surfcae = null;
                c2_preview_Surfcae = null;
                is_first_hook_build = true;
                XposedBridge.log("【VCAM】打开相机C2");

                File file = new File(video_path + "virtual.mp4");
                File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                need_to_show_toast = !toast_control.exists();
                if (!file.exists()) {
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    return;
                }
                XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createCaptureSession", List.class, CameraCaptureSession.StateCallback.class, Handler.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam paramd) throws Throwable {
                        if (paramd.args[0] != null) {
                            XposedBridge.log("【VCAM】createCaptureSession原始:" + paramd.args[0].toString() + " 虚拟：" + c2_virtual_surface.toString());
                            paramd.args[0] = Arrays.asList(c2_virtual_surface);
                            if (paramd.args[1] != null) {
                                process_camera2Session_callback((CameraCaptureSession.StateCallback) paramd.args[1]);
                            }
                        }
                    }
                });

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createCaptureSessionByOutputConfigurations", List.class, CameraCaptureSession.StateCallback.class, Handler.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            if (param.args[0] != null) {
                                outputConfiguration = new OutputConfiguration(c2_virtual_surface);
                                param.args[0] = Arrays.asList(outputConfiguration);

                                XposedBridge.log("【VCAM】执行了createCaptureSessionByOutputConfigurations-144777");
                                if (param.args[1] != null) {
                                    process_camera2Session_callback((CameraCaptureSession.StateCallback) param.args[1]);
                                }
                            }
                        }
                    });
                }


                    XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createConstrainedHighSpeedCaptureSession", List.class, CameraCaptureSession.StateCallback.class, Handler.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            if (param.args[0] != null) {
                                param.args[0] = Arrays.asList(c2_virtual_surface);
                                XposedBridge.log("【VCAM】执行了 createConstrainedHighSpeedCaptureSession -5484987");
                                if (param.args[1] != null) {
                                    process_camera2Session_callback((CameraCaptureSession.StateCallback) param.args[1]);
                                }
                            }
                        }
                    });


                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createReprocessableCaptureSession", InputConfiguration.class, List.class, CameraCaptureSession.StateCallback.class, Handler.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            if (param.args[1] != null) {
                                param.args[1] = Arrays.asList(c2_virtual_surface);
                                XposedBridge.log("【VCAM】执行了 createReprocessableCaptureSession ");
                                if (param.args[2] != null) {
                                    process_camera2Session_callback((CameraCaptureSession.StateCallback) param.args[2]);
                                }
                            }
                        }
                    });
                }


                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createReprocessableCaptureSessionByConfigurations", InputConfiguration.class, List.class, CameraCaptureSession.StateCallback.class, Handler.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            if (param.args[1] != null) {
                                outputConfiguration = new OutputConfiguration(c2_virtual_surface);
                                param.args[0] = Arrays.asList(outputConfiguration);
                                XposedBridge.log("【VCAM】执行了 createReprocessableCaptureSessionByConfigurations");
                                if (param.args[2] != null) {
                                    process_camera2Session_callback((CameraCaptureSession.StateCallback) param.args[2]);
                                }
                            }
                        }
                    });
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    XposedHelpers.findAndHookMethod(param.args[0].getClass(), "createCaptureSession", SessionConfiguration.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            super.beforeHookedMethod(param);
                            if (moduleDisabled || livePreviewDisabled) return;
                            if (param.args[0] != null) {
                                XposedBridge.log("【VCAM】执行了 createCaptureSession -5484987");
                                sessionConfiguration = (SessionConfiguration) param.args[0];
                                outputConfiguration = new OutputConfiguration(c2_virtual_surface);
                                fake_sessionConfiguration = new SessionConfiguration(sessionConfiguration.getSessionType(),
                                        Arrays.asList(outputConfiguration),
                                        sessionConfiguration.getExecutor(),
                                        sessionConfiguration.getStateCallback());
                                param.args[0] = fake_sessionConfiguration;
                                process_camera2Session_callback(sessionConfiguration.getStateCallback());
                            }
                        }
                    });
                }
            }
        });


        XposedHelpers.findAndHookMethod(hooked_class, "onError", CameraDevice.class, int.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】相机错误onerror：" + (int) param.args[1]);
            }

        });


        XposedHelpers.findAndHookMethod(hooked_class, "onDisconnected", CameraDevice.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】相机断开onDisconnected ：");
            }

        });


    }

    private void process_a_shot_jpeg(XC_MethodHook.MethodHookParam param, int index) {
        try {
            XposedBridge.log("【VCAM】第二个jpeg:" + param.args[index].toString());
        } catch (Exception eee) {
            XposedBridge.log("【VCAM】" + eee);

        }
        Class callback = param.args[index].getClass();

        XposedHelpers.findAndHookMethod(callback, "onPictureTaken", byte[].class, android.hardware.Camera.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam paramd) throws Throwable {
                try {
                    Camera loaclcam = (Camera) paramd.args[1];
                    onemwidth = loaclcam.getParameters().getPreviewSize().width;
                    onemhight = loaclcam.getParameters().getPreviewSize().height;
                    XposedBridge.log("【VCAM】JPEG拍照回调初始化：宽：" + onemwidth + "高：" + onemhight + "对应的类：" + loaclcam.toString());
                    File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                    need_to_show_toast = !toast_control.exists();
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception e) {
                            XposedBridge.log("【VCAM】[toast]" + e.toString());
                        }
                    }
                    try { syncMediaFiles(); } catch (Throwable ignored) {}
                    File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                    if (moduleDisabled || control_file.exists()) {
                        return;
                    }
                    File photoOnlyFlag = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/mode_photo_only.flag");
                    Bitmap pict;
                    if (livePreviewDisabled || photoOnlyFlag.exists()) {
                        pict = getBMP(video_path + "1000.bmp");
                    } else {
                        try {
                            android.media.MediaMetadataRetriever ret = new android.media.MediaMetadataRetriever();
                            ret.setDataSource(video_path + "virtual.mp4");
                            long dur = Long.parseLong(ret.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) * 1000;
                            pict = ret.getFrameAtTime((long)(Math.random() * dur), android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            ret.release();
                        } catch (Exception ve) {
                            pict = getBMP(video_path + "1000.bmp");
                        }
                    }
                    if (pict == null) return;
                    ByteArrayOutputStream temp_array = new ByteArrayOutputStream();
                    pict.compress(Bitmap.CompressFormat.JPEG, 100, temp_array);
                    byte[] jpeg_data = temp_array.toByteArray();
                    pict.recycle();
                    paramd.args[0] = jpeg_data;
                } catch (Exception ee) {
                    XposedBridge.log("【VCAM】" + ee.toString());
                }
            }
        });
    }

    private void process_a_shot_YUV(XC_MethodHook.MethodHookParam param) {
        try {
            XposedBridge.log("【VCAM】发现拍照YUV:" + param.args[1].toString());
        } catch (Exception eee) {
            XposedBridge.log("【VCAM】" + eee);
        }
        Class callback = param.args[1].getClass();
        XposedHelpers.findAndHookMethod(callback, "onPictureTaken", byte[].class, android.hardware.Camera.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam paramd) throws Throwable {
                try {
                    Camera loaclcam = (Camera) paramd.args[1];
                    onemwidth = loaclcam.getParameters().getPreviewSize().width;
                    onemhight = loaclcam.getParameters().getPreviewSize().height;
                    XposedBridge.log("【VCAM】YUV拍照回调初始化：宽：" + onemwidth + "高：" + onemhight + "对应的类：" + loaclcam.toString());
                    File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                    need_to_show_toast = !toast_control.exists();
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    try { syncMediaFiles(); } catch (Throwable ignored) {}
                    File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
                    if (moduleDisabled || control_file.exists()) {
                        return;
                    }
                    File photoOnlyFlag = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/mode_photo_only.flag");
                    Bitmap yuvPict;
                    if (livePreviewDisabled || photoOnlyFlag.exists()) {
                        yuvPict = getBMP(video_path + "1000.bmp");
                    } else {
                        try {
                            android.media.MediaMetadataRetriever ret = new android.media.MediaMetadataRetriever();
                            ret.setDataSource(video_path + "virtual.mp4");
                            long dur = Long.parseLong(ret.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) * 1000;
                            yuvPict = ret.getFrameAtTime((long)(Math.random() * dur), android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                            ret.release();
                        } catch (Exception ve) {
                            yuvPict = getBMP(video_path + "1000.bmp");
                        }
                    }
                    if (yuvPict == null) return;
                    input = getYUVByBitmap(yuvPict);
                    yuvPict.recycle();
                    paramd.args[0] = input;
                } catch (Exception ee) {
                    XposedBridge.log("【VCAM】" + ee.toString());
                }
            }
        });
    }

    private void process_callback(XC_MethodHook.MethodHookParam param) {
        Class preview_cb_class = param.args[0].getClass();
        int need_stop = 0;
        File control_file = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "disable.jpg");
        if (moduleDisabled || control_file.exists()) {
            need_stop = 1;
        }
        File file = new File(video_path + "virtual.mp4");
        File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
        need_to_show_toast = !toast_control.exists();
        File photoOnlyFlag_cb = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/mode_photo_only.flag");
        if (moduleDisabled || livePreviewDisabled || photoOnlyFlag_cb.exists() || !file.exists()) {
            need_stop = 1;
        }
        int finalNeed_stop = need_stop;
        XposedHelpers.findAndHookMethod(preview_cb_class, "onPreviewFrame", byte[].class, android.hardware.Camera.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam paramd) throws Throwable {
                // Periodic mode sync (every 3s)
                long now = System.currentTimeMillis();
                if (now - lastModeSync > 3000) {
                    lastModeSync = now;
                    try { syncMediaFiles(); } catch (Throwable ignored) {}
                }
                if (moduleDisabled || livePreviewDisabled) return;
                Camera localcam = (android.hardware.Camera) paramd.args[1];
                if (localcam.equals(camera_onPreviewFrame)) {
                    if (data_buffer == null) return;
                    System.arraycopy(data_buffer, 0, paramd.args[0], 0, Math.min(data_buffer.length, ((byte[]) paramd.args[0]).length));
                } else {
                    camera_callback_calss = preview_cb_class;
                    camera_onPreviewFrame = (android.hardware.Camera) paramd.args[1];
                    mwidth = camera_onPreviewFrame.getParameters().getPreviewSize().width;
                    mhight = camera_onPreviewFrame.getParameters().getPreviewSize().height;
                    int frame_Rate = camera_onPreviewFrame.getParameters().getPreviewFrameRate();
                    XposedBridge.log("【VCAM】帧预览回调初始化：宽：" + mwidth + " 高：" + mhight + " 帧率：" + frame_Rate);
                    File toast_control = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/" + "no_toast.jpg");
                    need_to_show_toast = !toast_control.exists();
                    if (toast_content != null && need_to_show_toast) {
                        try {
                        } catch (Exception ee) {
                            XposedBridge.log("【VCAM】[toast]" + ee.toString());
                        }
                    }
                    if (livePreviewDisabled) {
                        return;
                    }
                    if (hw_decode_obj != null) {
                        hw_decode_obj.stopDecode();
                    }
                    hw_decode_obj = new VideoToFrames();
                    hw_decode_obj.setSaveFrames("", OutputImageFormat.NV21);
                    hw_decode_obj.decode(video_path + "virtual.mp4");
                    while (data_buffer == null) {
                    }
                    System.arraycopy(data_buffer, 0, paramd.args[0], 0, Math.min(data_buffer.length, ((byte[]) paramd.args[0]).length));
                }

            }
        });

    }

    private void process_camera2Session_callback(CameraCaptureSession.StateCallback callback_calss){
        if (callback_calss == null){
            return;
        }
        XposedHelpers.findAndHookMethod(callback_calss.getClass(), "onConfigureFailed", CameraCaptureSession.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】onConfigureFailed ：" + param.args[0].toString());
            }

        });

        XposedHelpers.findAndHookMethod(callback_calss.getClass(), "onConfigured", CameraCaptureSession.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】onConfigured ：" + param.args[0].toString());
            }
        });

        XposedHelpers.findAndHookMethod( callback_calss.getClass(), "onClosed", CameraCaptureSession.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                XposedBridge.log("【VCAM】onClosed ："+ param.args[0].toString());
            }
        });
    }

    private Bitmap getBMP(String file) throws Throwable {
        return BitmapFactory.decodeFile(file);
    }

    private static byte[] rgb2YCbCr420(int[] pixels, int width, int height) {
        int len = width * height;
        byte[] yuv = new byte[len * 3 / 2];
        int y, u, v;
        for (int i = 0; i < height; i++) {
            for (int j = 0; j < width; j++) {
                int rgb = (pixels[i * width + j]) & 0x00FFFFFF;
                int r = rgb & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = (rgb >> 16) & 0xFF;
                y = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                u = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                v = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                y = y < 16 ? 16 : (Math.min(y, 255));
                u = u < 0 ? 0 : (Math.min(u, 255));
                v = v < 0 ? 0 : (Math.min(v, 255));
                yuv[i * width + j] = (byte) y;
                yuv[len + (i >> 1) * width + (j & ~1)] = (byte) u;
                yuv[len + +(i >> 1) * width + (j & ~1) + 1] = (byte) v;
            }
        }
        return yuv;
    }

    private static byte[] getYUVByBitmap(Bitmap bitmap) {
        if (bitmap == null) {
            return null;
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int size = width * height;
        int[] pixels = new int[size];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        return rgb2YCbCr420(pixels, width, height);
    }
}