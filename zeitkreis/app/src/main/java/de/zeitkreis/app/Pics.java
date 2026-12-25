package de.zeitkreis.app;

import android.content.Context;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Bilder zu Terminen: verkleinerte JPEGs in files/pics, der Name ist die Prüfsumme des Inhalts. */
final class Pics {
    static final int MAX = 10, EDGE = 1600, BYTES = 400 << 10;
    static final ExecutorService bg = Executors.newSingleThreadExecutor();
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>((int) Math.min(48 << 20, Runtime.getRuntime().maxMemory() / 8)) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };

    static boolean valid(String id) { return id.matches("[0-9a-f]{32}"); }
    private static File dir(Context c) { File d = new File(c.getFilesDir(), "pics"); d.mkdirs(); return d; }
    static File file(Context c, String id) { if (!valid(id)) throw new IllegalArgumentException(); return new File(dir(c), id + ".jpg"); }
    static boolean has(Context c, String id) { return file(c, id).length() > 0; }
    static byte[] read(Context c, String id) throws IOException { try (InputStream i = new FileInputStream(file(c, id))) { return Net.all(i, 4 << 20); } }

    static String id(byte[] b) { return Sync.hex(Sync.sha(b)).substring(0, 32); }
    static synchronized String put(Context c, byte[] b) throws IOException {
        String id = id(b);
        if (has(c, id)) { file(c, id).setLastModified(System.currentTimeMillis()); return id; }
        File t = new File(dir(c), id + ".neu");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(b); }
        if (!t.renameTo(file(c, id))) throw new IOException("Speichern nicht möglich");
        return id;
    }
    /** Von anderen Geräten oder aus einer Sicherung: nur annehmen, wenn es genau dieses Bild ist. */
    static boolean accept(Context c, String id, byte[] b) throws IOException {
        if (b.length > 1 << 20 || !id(b).equals(id)) return false;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (o.outWidth <= 0 || o.outWidth > 4000 || o.outHeight > 4000) return false;
        put(c, b);
        return true;
    }

    /** Bild von außen übernehmen. Neu gespeichert, dadurch ohne Aufnahmeort und andere Zusatzdaten. */
    static String load(Context c, Uri u) throws IOException {
        File t = File.createTempFile("bild", null, c.getCacheDir());
        try {
            try (InputStream i = c.getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(t)) {
                if (i == null) throw new IOException("leer");
                byte[] b = new byte[65536]; long sum = 0;
                for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if ((sum += n) > 80 << 20) throw new IOException("zu groß"); }
            }
            Bitmap b = decode(t, EDGE);
            if (b == null) throw new IOException("kein Bild");
            int a = 0;
            try { int q = new ExifInterface(t.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1); a = q == 6 ? 90 : q == 3 ? 180 : q == 8 ? 270 : 0; } catch (IOException | RuntimeException ignored) { }
            float f = Math.min(1f, (float) EDGE / Math.max(b.getWidth(), b.getHeight()));
            int w = Math.max(1, Math.round(b.getWidth() * f)), h = Math.max(1, Math.round(b.getHeight() * f));
            boolean turn = a % 180 != 0;
            Bitmap r = Bitmap.createBitmap(turn ? h : w, turn ? w : h, Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(r);
            k.drawColor(0xFFFFFFFF); // Durchsichtiges würde im JPEG schwarz
            k.translate(r.getWidth() / 2f, r.getHeight() / 2f); k.rotate(a);
            k.drawBitmap(b, null, new RectF(-w / 2f, -h / 2f, w / 2f, h / 2f), new Paint(Paint.FILTER_BITMAP_FLAG));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (int q = 85; q >= 35; q -= 10) { o.reset(); r.compress(Bitmap.CompressFormat.JPEG, q, o); if (o.size() <= BYTES) break; }
            return put(c, o.toByteArray());
        } catch (SecurityException | OutOfMemoryError e) { throw new IOException(e); } finally { t.delete(); }
    }
    private static Bitmap decode(File f, int edge) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= edge) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    /** Zeigt ein Bild an, sobald es gelesen ist. */
    static void show(ImageView v, String id, int edge) {
        String k = id + edge;
        v.setTag(k);
        Bitmap b = cache.get(k);
        if (b != null) { v.setImageBitmap(b); return; }
        Context c = v.getContext().getApplicationContext();
        bg.execute(() -> {
            Bitmap x = null;
            try { x = decode(file(c, id), edge); } catch (OutOfMemoryError ignored) { }
            if (x == null) return;
            cache.put(k, x);
            Bitmap y = x;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { if (k.equals(v.getTag())) v.setImageBitmap(y); });
        });
    }

    interface Pick { void at(int i); }
    /** Bilderreihe. remove = null: nur ansehen. */
    static View strip(Base a, List<String> ids, boolean shared, Pick open, Pick remove) {
        LinearLayout r = Ui.row(a);
        boolean one = ids.size() == 1 && remove == null;
        int h = Ui.dp(a, remove != null ? 104 : one ? 220 : 160), w = one ? -1 : h;
        for (int i = 0; i < ids.size(); i++) {
            int n = i;
            FrameLayout f = new FrameLayout(a);
            f.setBackground(Ui.round(Ui.dark(a) ? 0xFF2A2D37 : 0xFFEFF1F6, Ui.dp(a, 12))); f.setClipToOutline(true);
            if (has(a, ids.get(i))) {
                ImageView v = new ImageView(a); v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                f.addView(v, new FrameLayout.LayoutParams(-1, -1)); show(v, ids.get(i), one ? 1000 : 400);
                f.setOnClickListener(x -> open.at(n));
            } else {
                TextView t = Ui.tv(a, shared ? "Bild wird geladen ..." : "Bild fehlt auf diesem Handy", 13, Ui.sub(a)); t.setGravity(Gravity.CENTER); Ui.pad(t, 8, 8);
                f.addView(t, new FrameLayout.LayoutParams(-1, -1));
            }
            f.setContentDescription("Bild " + (i + 1) + " von " + ids.size());
            if (remove != null) {
                View x = Ui.icon(a, R.drawable.ic_close, "Bild " + (i + 1) + " entfernen", 0xFFFFFFFF, () -> remove.at(n));
                FrameLayout d = new FrameLayout(a); View back = new View(a); back.setBackground(Ui.round(0x99000000, Ui.dp(a, 14)));
                d.addView(back, new FrameLayout.LayoutParams(Ui.dp(a, 28), Ui.dp(a, 28), Gravity.CENTER)); d.addView(x, new FrameLayout.LayoutParams(-1, -1));
                x.setPadding(Ui.dp(a, 13), Ui.dp(a, 13), Ui.dp(a, 13), Ui.dp(a, 13));
                f.addView(d, new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.TOP | Gravity.END));
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); if (i > 0) p.leftMargin = Ui.dp(a, 8);
            r.addView(f, p);
        }
        if (one) return r;
        HorizontalScrollView s = new HorizontalScrollView(a); s.setHorizontalScrollBarEnabled(false); s.addView(r);
        return s;
    }

    /** Entfernt Bilder, die seit einem Tag zu keinem Termin mehr gehören. */
    static void clean(Store st) {
        Set<String> used = new HashSet<>();
        for (Cal c : st.cals()) for (Ev e : st.events(c.id)) used.addAll(e.pics);
        File[] l = dir(st.ctx).listFiles();
        if (l != null) for (File f : l) if (!used.contains(f.getName().replaceFirst("\\..*", "")) && f.lastModified() < System.currentTimeMillis() - 86400000L) f.delete();
    }
}
