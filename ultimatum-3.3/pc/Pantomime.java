package de.ultimatum.app;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Collections;
import org.json.JSONObject;

/** Kategorie „Pantomime“ (Kartentyp M, Spielart 9): Begriff heimlich ansehen, 60 Sekunden vorspielen. */
final class Pantomime {
    static final String TYPE = "M";
    static final int MODE = 9;
    static final int SECONDS = 60;
    private static final String[] TYPES = {TYPE};
    private static final double WEIGHT = 1.3d;
    /** Mitspieler am eigenen Handy, der den Begriff gerade geschickt bekommen hat. */
    private static String roleOwner;

    private Pantomime() {
    }

    /** Wird am Anfang jedes persönlichen Zugs gefragt. true = die Runde ist jetzt Pantomime. */
    static boolean tryStart(MainActivity a) {
        if (!a.modes[MODE] || a.players.size() < 2) {
            return false;
        }
        double others = (a.modes[0] ? 6.0d : 0) + (a.modes[4] ? 1.3d : 0) + (a.modes[7] ? 1.0d : 0);
        if (a.rnd.nextDouble() * (others + WEIGHT) >= WEIGHT) {
            return false;
        }
        Player p = a.players.get(a.current);
        Deck.Card card = MainActivity.p$draw(a, TYPES, p);
        if (card == null) {
            return false;
        }
        a.swapsLeft = 2;
        intro(a, card, p);
        return true;
    }

    /** Räumt auf, wenn das Spiel mitten in der Runde beendet wird. */
    static void reset(MainActivity a) {
        a.mirrorPrivate = null;
        clearRole(a);
    }

    private static int color() {
        return Deck.COLORS[Deck.typeIndex(TYPE)];
    }

    private static void intro(final MainActivity a, final Deck.Card card, final Player p) {
        begin(a, p);
        final boolean remote = p.remote != null;
        if (remote) {
            sendRole(a, p, card);
        }
        LinearLayout col = MainActivity.p$gameColumn(a);
        col.addView(MainActivity.p$topBar(a));
        header(a, col);
        col.addView(MainActivity.p$flex(a));
        LinearLayout mid = MainActivity.p$column(a);
        mid.setGravity(1);
        mid.addView(MainActivity.p$avatar(a, p, 110));
        col.addView(mid, MainActivity.p$matchWrap(a));
        String say = Tr.f("panto_intro", p.name);
        centered(a, col, say, 24.0f, MainActivity.TEXT, true, 16, 10);
        centered(a, col, remote ? Tr.s("panto_remote") : Tr.f("imp_pass_sub", p.name), 16.0f, MainActivity.MUTED, false, 0, 0);
        col.addView(MainActivity.p$flex(a));
        if (remote) {
            swapButton(a, col, card, p);
        }
        button(a, col, Tr.s(remote ? "panto_go" : "panto_show"), color(), MainActivity.BG, new Runnable() {
            @Override
            public void run() {
                if (remote) {
                    act(a, card, p);
                } else {
                    reveal(a, card, p);
                }
            }
        });
        MainActivity.p$show(a, col);
        MainActivity.p$speak(a, say);
    }

    private static void reveal(final MainActivity a, final Deck.Card card, final Player p) {
        begin(a, p);
        // Solange der Begriff zu sehen ist, bekommen die anderen Handys nur einen Hinweis.
        a.mirrorPrivate = Tr.f("panto_private", p.name);
        LinearLayout col = MainActivity.p$gameColumn(a);
        col.addView(MainActivity.p$topBar(a, card, new Runnable() {
            @Override
            public void run() {
                Deck.Card next = MainActivity.p$draw(a, TYPES, p);
                if (next != null) {
                    reveal(a, next, p);
                } else {
                    a.mirrorPrivate = null;
                    MainActivity.p$advance(a);
                }
            }
        }, new Runnable() {
            @Override
            public void run() {
                reveal(a, card, p);
            }
        }));
        header(a, col);
        col.addView(MainActivity.p$flex(a));
        centered(a, col, Tr.s("panto_word"), 18.0f, MainActivity.MUTED, true, 0, 10);
        centered(a, col, card.text, 42.0f, color(), true, 0, 0);
        col.addView(MainActivity.p$flex(a));
        swapButton(a, col, card, p);
        button(a, col, Tr.s("panto_go"), color(), MainActivity.BG, new Runnable() {
            @Override
            public void run() {
                act(a, card, p);
            }
        });
        MainActivity.p$show(a, col);
    }

    private static void act(final MainActivity a, final Deck.Card card, final Player p) {
        begin(a, p);
        LinearLayout col = MainActivity.p$gameColumn(a);
        col.addView(MainActivity.p$topBar(a));
        header(a, col);
        col.addView(MainActivity.p$flex(a));
        centered(a, col, "🤐", 84.0f, MainActivity.TEXT, false, 0, 0);
        String say = Tr.f("panto_act", p.name);
        centered(a, col, say, 24.0f, MainActivity.TEXT, true, 6, 14);
        TextView clock = centered(a, col, "⏱  " + SECONDS + " s", 40.0f, MainActivity.GOLD, true, 0, 0);
        col.addView(MainActivity.p$flex(a));
        button(a, col, Tr.s("panto_yes"), MainActivity.GREEN, MainActivity.BG, new Runnable() {
            @Override
            public void run() {
                resolve(a, card, p, true);
            }
        });
        button(a, col, Tr.s("panto_no"), MainActivity.HOT, MainActivity.TEXT, new Runnable() {
            @Override
            public void run() {
                resolve(a, card, p, false);
            }
        });
        MainActivity.p$show(a, col);
        MainActivity.p$speak(a, say);
        MainActivity.p$startTimer(a, clock, SECONDS);
    }

    private static void resolve(final MainActivity a, final Deck.Card card, final Player p, final boolean guessed) {
        clearRole(a);
        final int sips = Deck.defaultSips(card);
        final Runnable next = new Runnable() {
            @Override
            public void run() {
                MainActivity.p$advance(a);
            }
        };
        p.skipStreak = 0;
        if (guessed) {
            p.done++;
        }
        String word = Tr.f("panto_reveal", card.text);
        MainActivity.p$showMessage(a, guessed ? "🎉" : "🤐", Tr.s(guessed ? "panto_yes" : "panto_no"), word, color(), word, new Runnable() {
            @Override
            public void run() {
                if (guessed) {
                    MainActivity.p$showSelect(a, Tr.f("panto_give", p.name), "", sips, true, next);
                } else {
                    MainActivity.p$drink(a, Collections.singletonList(p), sips, next);
                }
            }
        });
    }

    private static void begin(MainActivity a, Player p) {
        a.screen = 1;
        a.turn = p;
        a.mirrorPrivate = null;
    }

    private static void header(MainActivity a, LinearLayout col) {
        TextView t = MainActivity.p$text(a, Deck.BADGES[Deck.typeIndex(TYPE)], 16.0f, color(), true);
        t.setLetterSpacing(0.06f);
        t.setPadding(0, MainActivity.p$dp(a, 18.0f), 0, MainActivity.p$dp(a, 10.0f));
        col.addView(t);
    }

    private static TextView centered(MainActivity a, LinearLayout col, String s, float size, int color, boolean bold, int top, int bottom) {
        TextView t = MainActivity.p$text(a, s, size, color, bold);
        t.setGravity(17);
        t.setPadding(0, MainActivity.p$dp(a, top), 0, MainActivity.p$dp(a, bottom));
        col.addView(t, MainActivity.p$matchWrap(a));
        return t;
    }

    private static void button(MainActivity a, LinearLayout col, String s, int bg, int fg, final Runnable r) {
        TextView b = MainActivity.p$button(a, s, bg, fg);
        b.setTextSize(2, 19.0f);
        b.setPadding(0, MainActivity.p$dp(a, 17.0f), 0, MainActivity.p$dp(a, 17.0f));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        });
        col.addView(b, MainActivity.p$lp(a, 0, 10, 0, 0));
    }

    private static void swapButton(final MainActivity a, LinearLayout col, final Deck.Card card, final Player p) {
        if (a.swapsLeft <= 0) {
            return;
        }
        LinearLayout row = MainActivity.p$row(a);
        row.setGravity(17);
        TextView b = MainActivity.p$smallButton(a, Tr.f("swap_card", a.swapsLeft));
        b.setTextColor(MainActivity.CYAN);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Deck.Card next = MainActivity.p$draw(a, TYPES, p);
                if (next == null || next == card) {
                    MainActivity.p$toast(a, Tr.s("no_swap"));
                    return;
                }
                a.swapsLeft--;
                if (p.remote != null) {
                    intro(a, next, p);
                } else {
                    reveal(a, next, p);
                }
            }
        });
        row.addView(b);
        col.addView(row, MainActivity.p$lp(a, 0, 0, 0, 4));
    }

    /** Gleiches Format wie beim Imposter, deshalb können es auch Gäste mit Version 3.2 lesen. */
    private static void sendRole(MainActivity a, Player p, Deck.Card card) {
        if (a.room == null || !a.room.host) {
            return;
        }
        try {
            a.room.sendRole(p.remote, new JSONObject().put("id", System.currentTimeMillis()).put("n", p.name)
                    .put("imp", false).put("w", card.text).toString());
            roleOwner = p.remote;
        } catch (Exception ignored) {
        }
    }

    private static void clearRole(MainActivity a) {
        if (roleOwner != null && a.room != null && a.room.host) {
            a.room.sendRole(roleOwner, "");
        }
        roleOwner = null;
    }
}
