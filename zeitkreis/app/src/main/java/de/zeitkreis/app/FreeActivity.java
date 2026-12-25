package de.zeitkreis.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.time.*;
import java.util.*;

/** Gemeinsame Lücken finden und als Vorschlag verschicken. */
public class FreeActivity extends Base {
    private int len = 120, days = 14;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(); }
    private void show() {
        LinearLayout l = page("Freie Zeiten");
        LinearLayout c = Ui.card(this, l);
        int[] m = {30, 60, 120, 180, 240}; String[] mn = {"30 Minuten", "1 Stunde", "2 Stunden", "3 Stunden", "4 Stunden"};
        int[] d = {7, 14, 30}; String[] dn = {"7 Tage", "14 Tage", "30 Tage"};
        Ui.item(c, "Dauer", len < 60 ? len + " Minuten" : len / 60 + (len == 60 ? " Stunde" : " Stunden"), null, () -> Ui.choose(this, "Dauer", Arrays.asList(mn), -1, k -> { len = m[k]; show(); }));
        Ui.item(c, "Zeitraum", "Nächste " + days + " Tage", null, () -> Ui.choose(this, "Zeitraum", Arrays.asList(dn), -1, k -> { days = d[k]; show(); }));
        Ui.item(c, "Tageszeit", S.num("freeFrom", 8) + " bis " + S.num("freeTo", 22) + " Uhr", null, () -> { String[] n = {"Ganzer Tag, 8 bis 22 Uhr", "Vormittags, 8 bis 12 Uhr", "Nachmittags, 12 bis 18 Uhr", "Abends, 17 bis 23 Uhr"}; int[][] v = {{8, 22}, {8, 12}, {12, 18}, {17, 23}}; Ui.choose(this, "Tageszeit", Arrays.asList(n), -1, k -> { S.put("freeFrom", v[k][0]); S.put("freeTo", v[k][1]); show(); }); });
        List<long[]> f = Repo.free(this, LocalDate.now(), days, len);
        Ui.header(this, l, "Freie Lücken");
        c = Ui.card(this, l);
        StringBuilder s = new StringBuilder("Hier hätte ich Zeit:");
        for (long[] x : f) {
            LocalDate day = Instant.ofEpochMilli(x[0]).atZone(ZoneId.systemDefault()).toLocalDate();
            s.append("\n• ").append(Fmt.shortDay(day)).append(", ").append(Fmt.time(x[0])).append(" – ").append(Fmt.time(x[1]));
            Ui.item(c, Fmt.shortDay(day), Fmt.time(x[0]) + " – " + Fmt.time(x[1]), Ui.icon(this, R.drawable.ic_add, "Termin eintragen", Ui.readable(Ui.accent(), Ui.dark(this)), () -> startActivity(new Intent(this, EditActivity.class).putExtra("start", x[0]))), null);
        }
        if (f.isEmpty()) Ui.item(c, "Keine passende Lücke", "Kürzere Dauer oder längeren Zeitraum wählen", null, null);
        else l.addView(Ui.button(this, "Als Vorschlag verschicken", true, () -> tryStart(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.toString()), "Vorschlag senden"))), Ui.lp(this, -1, -2, 14, 10, 14, 0));
    }
}
