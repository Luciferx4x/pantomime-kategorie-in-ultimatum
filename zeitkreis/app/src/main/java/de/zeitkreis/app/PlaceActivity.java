package de.zeitkreis.app;

import android.Manifest;
import android.content.Context;
import android.location.*;
import android.os.*;
import android.widget.*;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** Ortswahl als Blatt: Suche über Open-Meteo oder grober Standort. */
final class PlaceActivity {
    static void pick(Base a, Consumer<JSONObject> r) {
        Ui.Sheet s = Ui.sheet(a, "Ort wählen");
        EditText q = Ui.input(a, "Stadt oder Ort", "", false);
        LinearLayout res = Ui.col(a);
        Runnable go = () -> {
            String t = q.getText().toString().trim();
            if (t.length() < 2) return;
            res.removeAllViews(); Ui.item(res, "Suche ...", null, null, null);
            Net.bg.execute(() -> {
                List<JSONObject> l; String err = null;
                try { l = Discover.search(t); } catch (Exception e) { l = new ArrayList<>(); err = "Keine Verbindung zur Ortssuche"; }
                List<JSONObject> f = l; String er = err;
                a.runOnUiThread(() -> { res.removeAllViews(); for (JSONObject o : f) Ui.item(res, o.optString("n"), o.optString("info"), null, () -> { s.close(); r.accept(o); }); if (f.isEmpty()) Ui.item(res, er != null ? er : "Nichts gefunden", null, null, null); });
            });
        };
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        q.setOnEditorActionListener((v, k, e) -> { go.run(); return true; });
        s.box.addView(q, Ui.lp(a, -1, -2, 16, 0, 16, 8));
        s.box.addView(Ui.button(a, "Suchen", true, go), Ui.lp(a, -1, -2, 16, 0, 16, 8));
        s.box.addView(Ui.button(a, "Meinen Standort benutzen", false, () -> a.need(() -> locate(a, o -> { s.close(); r.accept(o); }), Manifest.permission.ACCESS_COARSE_LOCATION)), Ui.lp(a, -1, -2, 16, 0, 16, 8));
        s.box.addView(res);
    }
    @SuppressWarnings({"deprecation", "MissingPermission"})
    private static void locate(Base a, Consumer<JSONObject> r) {
        if (!Device.has(a, Manifest.permission.ACCESS_COARSE_LOCATION)) { Ui.toast(a, "Ohne Standort-Erlaubnis bitte den Ort eintippen"); return; }
        LocationManager m = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        Location best = null;
        for (String p : m.getProviders(true)) try { Location l = m.getLastKnownLocation(p); if (l != null && (best == null || l.getTime() > best.getTime())) best = l; } catch (SecurityException ignored) { }
        if (best != null) { found(a, best, r); return; }
        if (!m.getProviders(true).contains(LocationManager.NETWORK_PROVIDER)) { Ui.toast(a, "Standort ist ausgeschaltet"); return; }
        Ui.toast(a, "Standort wird gesucht ...");
        m.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, new LocationListener() {
            public void onLocationChanged(Location l) { found(a, l, r); }
            public void onStatusChanged(String p, int s, Bundle b) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        }, Looper.getMainLooper());
    }
    @SuppressWarnings("deprecation")
    private static void found(Base a, Location l, Consumer<JSONObject> r) {
        Net.bg.execute(() -> {
            try {
                // auf rund 1 km gerundet, genauer braucht es niemand
                JSONObject o = new JSONObject().put("n", "In der Nähe").put("la", Math.round(l.getLatitude() * 100) / 100.0).put("lo", Math.round(l.getLongitude() * 100) / 100.0).put("cc", "").put("r", "");
                try { List<Address> x = new Geocoder(a, Locale.GERMANY).getFromLocation(l.getLatitude(), l.getLongitude(), 1); if (x != null && !x.isEmpty()) { Address d = x.get(0); if (d.getLocality() != null) o.put("n", d.getLocality()); String cc = d.getCountryCode() == null ? "" : d.getCountryCode(); o.put("cc", cc); for (String[] g : Holidays.regions(cc)) if (g[1].equalsIgnoreCase(d.getAdminArea())) o.put("r", g[0]); } } catch (java.io.IOException | IllegalArgumentException ignored) { }
                a.runOnUiThread(() -> r.accept(o));
            } catch (JSONException ignored) { }
        });
    }
    /** Ort als Wohnort übernehmen: Land und Bundesland für Feiertage. */
    static void home(Store st, JSONObject o) {
        String cc = o.optString("cc");
        if (!cc.isEmpty() && !Holidays.name(Holidays.COUNTRIES, cc).isEmpty()) { S.put("country", cc); S.put("region", o.optString("r")); }
        S.put("home", o.optString("n"));
        List<JSONObject> l = S.cities();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).optString("n").equals(o.optString("n"))) l.remove(i);
        l.add(0, o); S.cities(l);
        Holidays.clear(); st.changed();
        Net.bg.execute(() -> { Holidays.fetch(st, java.time.LocalDate.now().getYear()); Discover.refresh(st); Weather.refresh(st); });
    }
}
