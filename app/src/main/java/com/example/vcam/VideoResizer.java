package com.example.vcam;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.util.Log;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public class VideoResizer {

    public interface Callback {
        void onProgress(int percent);
        void onDone(boolean success, String msg);
    }

    public static void resize(File input, File output, int targetW, int targetH, Callback cb) {
        new Thread(() -> {
            try {
                doResize(input, output, targetW, targetH, cb);
                cb.onDone(true, targetW + "x" + targetH);
            } catch (Exception e) {
                Log.e("VCAM", "VideoResizer: " + e);
                cb.onDone(false, e.getMessage());
            }
        }).start();
    }

    private static void doResize(File input, File output, int tw, int th, Callback cb) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        extractor.setDataSource(input.getAbsolutePath());

        int videoTrack = -1;
        MediaFormat inputFormat = null;
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            MediaFormat fmt = extractor.getTrackFormat(i);
            if (fmt.getString(MediaFormat.KEY_MIME).startsWith("video/")) {
                videoTrack = i;
                inputFormat = fmt;
                break;
            }
        }
        if (videoTrack < 0) throw new Exception("No video track");
        extractor.selectTrack(videoTrack);

        long duration = inputFormat.containsKey(MediaFormat.KEY_DURATION) ? inputFormat.getLong(MediaFormat.KEY_DURATION) : 0;

        // Detect visual orientation to match target dimensions
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        mmr.setDataSource(input.getAbsolutePath());
        String rotStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
        int rotation = rotStr != null ? Integer.parseInt(rotStr) : 0;
        mmr.release();

        // Encode at camera resolution as-is (landscape), preserve rotation metadata.
        // Camera hook's MediaPlayer expects landscape frames; camera pipeline handles rotation.
        int encW = tw;
        int encH = th;

        // Encoder
        MediaFormat encFormat = MediaFormat.createVideoFormat("video/avc", encW, encH);
        encFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        encFormat.setInteger(MediaFormat.KEY_BIT_RATE, 4_000_000);
        int srcFps = inputFormat.containsKey(MediaFormat.KEY_FRAME_RATE) ? inputFormat.getInteger(MediaFormat.KEY_FRAME_RATE) : 30;
        encFormat.setInteger(MediaFormat.KEY_FRAME_RATE, srcFps);
        encFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

        MediaCodec encoder = MediaCodec.createEncoderByType("video/avc");
        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface encoderSurface = encoder.createInputSurface();
        encoder.start();

        // EGL setup
        EGLDisplay eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        EGL14.eglInitialize(eglDisplay, version, 0, version, 1);
        int[] configAttribs = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT | EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE};
        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0);
        int[] ctxAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        EGLContext eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0);
        int[] surfAttribs = {EGL14.EGL_NONE};
        EGLSurface eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, surfAttribs, 0);
        EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext);

        // GL texture for OES
        int[] texId = new int[1];
        GLES20.glGenTextures(1, texId, 0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId[0]);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);

        android.graphics.SurfaceTexture surfaceTexture = new android.graphics.SurfaceTexture(texId[0]);
        Surface decoderSurface = new Surface(surfaceTexture);

        // Shader program
        int program = createProgram();
        int posLoc = GLES20.glGetAttribLocation(program, "aPos");
        int texLoc = GLES20.glGetAttribLocation(program, "aTexCoord");
        int texMatLoc = GLES20.glGetUniformLocation(program, "uTexMatrix");

        float[] quadVerts = {-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1};
        FloatBuffer vertBuf = ByteBuffer.allocateDirect(quadVerts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertBuf.put(quadVerts).position(0);

        // Decoder
        MediaCodec decoder = MediaCodec.createDecoderByType(inputFormat.getString(MediaFormat.KEY_MIME));
        decoder.configure(inputFormat, decoderSurface, null, 0);
        decoder.start();

        // Muxer
        MediaMuxer muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        if (rotation != 0) muxer.setOrientationHint(rotation);
        int muxTrack = -1;
        boolean muxStarted = false;

        MediaCodec.BufferInfo bufInfo = new MediaCodec.BufferInfo();
        boolean extractorDone = false;
        boolean decoderDone = false;
        boolean encoderDone = false;
        // Y-flip only matrix (no rotation) — decoded frames stay in native orientation
        float[] texMatrix = {1,0,0,0, 0,-1,0,0, 0,0,1,0, 0,1,0,1};

        while (!encoderDone) {
            // Feed extractor → decoder
            if (!extractorDone) {
                int inIdx = decoder.dequeueInputBuffer(10000);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                    int sampleSize = extractor.readSampleData(inBuf, 0);
                    if (sampleSize < 0) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        extractorDone = true;
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.getSampleTime(), 0);
                        extractor.advance();
                    }
                }
            }

            // Drain decoder → render to encoder surface
            if (!decoderDone) {
                int outIdx = decoder.dequeueOutputBuffer(bufInfo, 10000);
                if (outIdx >= 0) {
                    if ((bufInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) decoderDone = true;
                    if (bufInfo.size > 0) {
                        decoder.releaseOutputBuffer(outIdx, true);
                        surfaceTexture.updateTexImage();

                        GLES20.glViewport(0, 0, encW, encH);
                        GLES20.glUseProgram(program);
                        vertBuf.position(0);
                        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 16, vertBuf);
                        GLES20.glEnableVertexAttribArray(posLoc);
                        vertBuf.position(2);
                        GLES20.glVertexAttribPointer(texLoc, 2, GLES20.GL_FLOAT, false, 16, vertBuf);
                        GLES20.glEnableVertexAttribArray(texLoc);
                        GLES20.glUniformMatrix4fv(texMatLoc, 1, false, texMatrix, 0);
                        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId[0]);
                        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, bufInfo.presentationTimeUs * 1000);
                        EGL14.eglSwapBuffers(eglDisplay, eglSurface);

                        if (duration > 0) cb.onProgress((int)(bufInfo.presentationTimeUs * 100 / duration));
                    } else {
                        decoder.releaseOutputBuffer(outIdx, false);
                    }
                    if (decoderDone) encoder.signalEndOfInputStream();
                }
            }

            // Drain encoder → muxer
            while (true) {
                int encIdx = encoder.dequeueOutputBuffer(bufInfo, decoderDone ? 10000 : 0);
                if (encIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxTrack = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxStarted = true;
                } else if (encIdx >= 0) {
                    ByteBuffer encBuf = encoder.getOutputBuffer(encIdx);
                    if (muxStarted && bufInfo.size > 0 && (bufInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        muxer.writeSampleData(muxTrack, encBuf, bufInfo);
                    }
                    encoder.releaseOutputBuffer(encIdx, false);
                    if ((bufInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        encoderDone = true;
                        break;
                    }
                } else {
                    break;
                }
            }
        }

        // Cleanup
        decoder.stop(); decoder.release();
        encoder.stop(); encoder.release();
        if (muxStarted) muxer.stop();
        muxer.release();
        extractor.release();
        surfaceTexture.release();
        decoderSurface.release();
        encoderSurface.release();
        GLES20.glDeleteTextures(1, texId, 0);
        GLES20.glDeleteProgram(program);
        EGL14.eglDestroySurface(eglDisplay, eglSurface);
        EGL14.eglDestroyContext(eglDisplay, eglContext);
        EGL14.eglTerminate(eglDisplay);
    }

    private static int createProgram() {
        String vertSrc = "attribute vec2 aPos; attribute vec2 aTexCoord; varying vec2 vTexCoord; void main(){gl_Position=vec4(aPos,0.0,1.0);vTexCoord=aTexCoord;}";
        String fragSrc = "#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 vTexCoord;uniform samplerExternalOES sTexture;uniform mat4 uTexMatrix;void main(){gl_FragColor=texture2D(sTexture,(uTexMatrix*vec4(vTexCoord,0.0,1.0)).xy);}";
        int vs = loadShader(GLES20.GL_VERTEX_SHADER, vertSrc);
        int fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragSrc);
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        return prog;
    }

    private static int loadShader(int type, String src) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, src);
        GLES20.glCompileShader(shader);
        return shader;
    }
}
