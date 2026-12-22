package com.ambermodding.manager;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

/** Mod icons, decoded off the UI thread. */
final class Icons {
    interface Source { byte[] read() throws Exception; }

    private static final int SIZE = 144;

    private final Handler ui;
    private final Executor loader;
    private final LruCache<String, Bitmap> cache = new LruCache<>(200);
    private final Set<String> failed = new HashSet<>();

    Icons(Handler ui, Executor loader) {
        this.ui = ui;
        this.loader = loader;
    }

    /** `key` names the picture; null: no icon. */
    void show(ImageView view, String key, Source source) {
        view.setTag(key);
        Bitmap ready = key == null ? null : cache.get(key);
        if (ready != null) {
            view.setImageBitmap(ready);
            return;
        }
        view.setImageResource(R.drawable.ic_gem);
        if (key == null || failed.contains(key)) return;
        loader.execute(() -> {
            Bitmap b = null;
            try {
                b = decode(source.read());
            } catch (Exception ignored) {
                // the placeholder stays
            }
            Bitmap done = b;
            ui.post(() -> {
                if (done == null) failed.add(key);
                else cache.put(key, done);
                if (done != null && key.equals(view.getTag())) view.setImageBitmap(done);
            });
        });
    }

    private static Bitmap decode(byte[] png) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, o);
        o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / SIZE);
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(png, 0, png.length, o);
    }
}
