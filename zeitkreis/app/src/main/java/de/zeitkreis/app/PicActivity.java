package de.zeitkreis.app;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.List;

/** Bild groß ansehen: zoomen mit zwei Fingern oder Doppeltipp, wischen zum nächsten. */
public class PicActivity extends Base {
    private String[] ids;
    private int pos;
    private TextView count;
    private Zoom zoom;

    static Intent intent(Context c, List<String> ids, int pos) { return new Intent(c, PicActivity.class).putExtra("ids", ids.toArray(new String[0])).putExtra("pos", pos); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ids = getIntent().getStringArrayExtra("ids");
        if (ids == null || ids.length == 0) { finish(); return; }
        pos = Math.min(ids.length - 1, b != null ? b.getInt("pos") : getIntent().getIntExtra("pos", 0));
        root.setBackgroundColor(0xFF000000);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        LinearLayout h = Ui.row(this);
        h.addView(Ui.icon(this, R.drawable.ic_back, "Zurück", 0xFFFFFFFF, this::finish));
        count = Ui.tv(this, "", 16, 0xFFFFFFFF); h.addView(count, Ui.lp(0, Ui.W, 1));
        if (ids.length > 1) { h.addView(Ui.icon(this, R.drawable.ic_prev, "Voriges Bild", 0xFFFFFFFF, () -> step(-1))); h.addView(Ui.icon(this, R.drawable.ic_next, "Nächstes Bild", 0xFFFFFFFF, () -> step(1))); }
        h.addView(Ui.icon(this, R.drawable.ic_send, "Bild teilen", 0xFFFFFFFF, () -> { try { tryStart(Files.sharePic(this, Pics.read(this, ids[pos]))); } catch (IOException e) { Ui.toast(this, "Dieses Bild fehlt auf dem Handy"); } }));
        root.addView(h, Ui.lp(this, Ui.M, Ui.dp(this, 56), 4, 0, 4, 0));
        zoom = new Zoom(this);
        root.addView(zoom, Ui.lp(Ui.M, 0, 1));
        step(0);
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("pos", pos); }
    private void step(int d) {
        pos = (pos + d + ids.length) % ids.length;
        count.setText(ids.length > 1 ? pos + 1 + " von " + ids.length : "");
        zoom.setImageDrawable(null); zoom.fresh = true;
        Pics.show(zoom, ids[pos], Pics.EDGE);
    }

    private final class Zoom extends ImageView {
        private final Matrix m = new Matrix();
        private final ScaleGestureDetector scale;
        private final GestureDetector move;
        private float z = 1;
        boolean fresh = true;

        Zoom(Context c) {
            super(c);
            setScaleType(ScaleType.MATRIX);
            scale = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() { @Override public boolean onScale(ScaleGestureDetector d) { by(d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true; } });
            move = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float x, float y) { if (z > 1) { m.postTranslate(-x, -y); fix(); } return true; }
                @Override public boolean onDoubleTap(MotionEvent e) { by(z > 1.2f ? 1 / z : 2.5f, e.getX(), e.getY()); return true; }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float x, float y) { if (z <= 1.05f && ids.length > 1 && Math.abs(x) > 1.5f * Math.abs(y) && Math.abs(x) > Ui.dp(Zoom.this.getContext(), 300)) step(x < 0 ? 1 : -1); return true; }
            });
        }
        private void by(float f, float x, float y) { f = Math.max(1, Math.min(6, z * f)) / z; z *= f; m.postScale(f, f, x, y); fix(); }
        /** Bild im Rahmen halten, Kleineres mittig. */
        private void fix() {
            if (getDrawable() == null) return;
            RectF r = new RectF(0, 0, getDrawable().getIntrinsicWidth(), getDrawable().getIntrinsicHeight());
            m.mapRect(r);
            float w = getWidth(), h = getHeight();
            m.postTranslate(r.width() <= w ? w / 2 - r.centerX() : r.left > 0 ? -r.left : r.right < w ? w - r.right : 0, r.height() <= h ? h / 2 - r.centerY() : r.top > 0 ? -r.top : r.bottom < h ? h - r.bottom : 0);
            setImageMatrix(m);
        }
        private void fit() {
            if (getDrawable() == null || getWidth() == 0) return;
            float f = Math.min((float) getWidth() / getDrawable().getIntrinsicWidth(), (float) getHeight() / getDrawable().getIntrinsicHeight());
            z = 1; m.setScale(f, f); fresh = false; fix();
        }
        @Override public void setImageBitmap(Bitmap b) { super.setImageBitmap(b); if (fresh) fit(); }
        @Override protected void onSizeChanged(int w, int h, int a, int b) { super.onSizeChanged(w, h, a, b); fit(); }
        @Override public boolean onTouchEvent(MotionEvent e) { scale.onTouchEvent(e); if (!scale.isInProgress()) move.onTouchEvent(e); return true; }
    }
}
