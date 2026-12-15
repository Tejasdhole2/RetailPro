package com.example.myapplication.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import com.example.myapplication.BuildConfig;
import com.example.myapplication.R;
import com.example.myapplication.data.remote.ApiConfig;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ImageLoader {
    private static final int MAX_MEMORY_KB = (int) (Runtime.getRuntime().maxMemory() / 1024);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(MAX_MEMORY_KB / 16) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ImageLoader() {}

    public static void loadProductImage(Context context, ImageView imageView, String imageUrl) {
        imageView.setTag(imageUrl);
        if (imageUrl == null || imageUrl.trim().isEmpty()) {
            imageView.setImageResource(R.drawable.ic_bolt);
            imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            return;
        }

        String resolved = resolveUrl(imageUrl.trim());
        if (resolved == null) {
            imageView.setImageResource(R.drawable.ic_bolt);
            imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            return;
        }

        Bitmap cached = CACHE.get(resolved);
        if (cached != null) {
            imageView.setImageBitmap(cached);
            imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            return;
        }

        imageView.setImageResource(R.drawable.ic_bolt);
        imageView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);

        Context appCtx = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Bitmap bmp = downloadBitmap(appCtx, resolved);
            if (bmp != null) {
                CACHE.put(resolved, bmp);
                MAIN.post(() -> {
                    Object tag = imageView.getTag();
                    if (imageUrl.equals(tag)) {
                        imageView.setImageBitmap(bmp);
                        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    }
                });
            }
        });
    }

    private static String resolveUrl(String raw) {
        if (raw.startsWith("https://")) {
            return raw;
        }
        if (raw.startsWith("http://")) {
            return BuildConfig.DEBUG ? raw : null;
        }
        String base = ApiConfig.getBaseUrl();
        if (raw.startsWith("/")) {
            raw = raw.substring(1);
        }
        String full = base + raw;
        if (!BuildConfig.DEBUG && !full.startsWith("https://")) {
            return null;
        }
        return full;
    }

    private static final int MAX_THUMB_DIM_PX = 512;
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;

    private static Bitmap downloadBitmap(Context appCtx, String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            if (!BuildConfig.DEBUG && !"https".equalsIgnoreCase(url.getProtocol())) {
                return null;
            }
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            URL apiUrl = new URL(ApiConfig.getBaseUrl());
            if (url.getHost() != null && url.getHost().equalsIgnoreCase(apiUrl.getHost())) {
                String token = new SessionManager(appCtx).getToken();
                if (token != null && !token.isEmpty()) {
                    conn.setRequestProperty("Authorization", "Bearer " + token);
                }
            }
            conn.connect();
            if (conn.getResponseCode() == 200) {
                try (InputStream is = conn.getInputStream()) {
                    byte[] bytes = readBoundedBytes(is);
                    if (bytes == null) return null;
                    return decodeSampledBitmap(bytes);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static byte[] readBoundedBytes(InputStream is) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int total = 0;
        int read;
        while ((read = is.read(chunk)) != -1) {
            total += read;
            if (total > MAX_IMAGE_BYTES) {
                return null;
            }
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }

    private static Bitmap decodeSampledBitmap(byte[] bytes) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);

        int sampleSize = 1;
        int width = opts.outWidth;
        int height = opts.outHeight;
        while (width / (sampleSize * 2) >= MAX_THUMB_DIM_PX && height / (sampleSize * 2) >= MAX_THUMB_DIM_PX) {
            sampleSize *= 2;
        }
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = sampleSize;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }
}
