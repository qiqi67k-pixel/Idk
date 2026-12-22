package com.donuttracker;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The mod's GUI. Four tabs, all drawn with rounded black "pills" on a dark grey panel:
 * Overlay (texts on your screen), Overview (total graph), Sessions (per-session graph), Settings (controls).
 */
public class MainScreen extends Screen {
    private static final int PW = 480;
    private static final int PH = 300;

    /** All dates and times in the GUI use GMT+13. */
    private static final ZoneOffset ZONE = ZoneOffset.ofHours(13);
    private static final DateTimeFormatter F_DATE = fmt("d/M/yy");
    private static final DateTimeFormatter F_DATE_TIME = fmt("d/M/yy HH:mm");
    private static final DateTimeFormatter F_HM = fmt("HH:mm");
    private static final DateTimeFormatter F_HMS = fmt("HH:mm:ss");
    private static final DateTimeFormatter F_DM = fmt("d/M");

    private static DateTimeFormatter fmt(String pattern) {
        return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(ZONE);
    }

    private static final int BG = 0xFF333333;
    private static final int BLACK = 0xFF050505;
    private static final int DARK = 0xFF161616;
    private static final int LIGHT = 0xFF8F8F8F;
    private static final int LIGHT_SEL = 0xFFBDBDBD;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int LABEL = 0xFFDDDDDD;
    private static final int DIM = 0xFF9A9A9A;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int BLUE = 0xFF4A7DF0;

    private static final int[] SWATCHES = {
            0xFFFFFF, 0xFF5555, 0xFFAA00, 0xFFFF55, 0x55FF55, 0x00AA00, 0x55FFFF, 0x5555FF};
    private static final String[] DATE_PRESETS = {"All time", "Today", "Last 7 days", "Last 30 days"};

    private static final String[] TAB_NAMES = {"Overlay", "Overview", "Sessions", "Settings"};
    private static final int[] TAB_WIDTHS = {110, 110, 110, 80};
    private static final int TAB_H = 24;
    private static final int TAB_GAP = 14;

    private static final int TEXT_ROWS = 7;
    private static final int SESSION_ROWS = 5;

    private static int lastTab = 1;

    /** A clickable rounded pill drawn by this screen. */
    private static final class Btn {
        int x, y, w, h;
        Supplier<String> label;
        Runnable action;
        int fill = BLACK;
        int textColor = DIM;
        boolean bold;
        boolean enabled = true;
    }

    private final Screen parent;
    private int tab = lastTab;
    private int selectedText = 0;
    private int textScroll = 0;
    private int sessionScroll = 0;
    private int datePreset = 0;
    /** null = follow the latest session. */
    private Config.Session selSession = null;
    private int px, py;
    private String statusMsg = "";
    private long statusUntil = 0;

    private final List<Btn> btns = new ArrayList<>();
    private final List<int[]> fieldPills = new ArrayList<>();
    private final Map<TextFieldWidget, String> hints = new LinkedHashMap<>();
    private TextFieldWidget hexField, manualField, balanceField, nameField, profitField;

    public MainScreen(Screen parent) {
        super(Text.literal("Donut Tracker"));
        this.parent = parent;
    }

    // ================================================================ setup

    private Config cfg() {
        return Config.INSTANCE;
    }

    private Config.HudText cur() {
        List<Config.HudText> l = cfg().texts;
        if (l.isEmpty()) return null;
        clampSelected();
        return l.get(selectedText);
    }

    private void clampSelected() {
        int n = cfg().texts.size();
        selectedText = n == 0 ? 0 : Math.max(0, Math.min(selectedText, n - 1));
    }

    private void rebuild() {
        clearChildren();
        init();
    }

    private void flash(String msg) {
        statusMsg = msg;
        statusUntil = System.currentTimeMillis() + 3500;
    }

    @Override
    protected void init() {
        px = (width - PW) / 2;
        py = (height - PH) / 2;
        btns.clear();
        fieldPills.clear();
        hints.clear();
        hexField = manualField = balanceField = nameField = profitField = null;

        switch (tab) {
            case 0 -> initOverlay();
            case 1 -> initOverview();
            case 2 -> initSessions();
            default -> initSettings();
        }
    }

    // ----------------------------------------------------------- widget helpers

    private Btn pill(int x, int y, int w, int h, Supplier<String> label, Runnable action) {
        Btn b = new Btn();
        b.x = x;
        b.y = y;
        b.w = w;
        b.h = h;
        b.label = label;
        b.action = action;
        btns.add(b);
        return b;
    }

    private Btn pill(int x, int y, int w, int h, String label, Runnable action) {
        return pill(x, y, w, h, () -> label, action);
    }

    private Btn toggle(int x, int y, int w, String label, BooleanSupplier get, Consumer<Boolean> set) {
        return pill(x, y, w, 20, () -> label + " : " + (get.getAsBoolean() ? "On" : "Off"),
                () -> set.accept(!get.getAsBoolean()));
    }

    private Btn doneButton() {
        return pill(px + PW - 114, py + PH - 38, 100, 24, "Done", this::close);
    }

    private TextFieldWidget pillField(int x, int y, int w, int h, int labelPad, String value, int max,
                                      Consumer<String> onChange) {
        fieldPills.add(new int[]{x, y, w, h});
        TextFieldWidget f = new TextFieldWidget(textRenderer, x + 8 + labelPad, y + (h - 10) / 2,
                w - 16 - labelPad, 10, Text.empty());
        f.setDrawsBackground(false);
        f.setMaxLength(max);
        f.setText(value);
        if (onChange != null) f.setChangedListener(onChange);
        return addDrawableChild(f);
    }

    private static String hex(int color) {
        return String.format(Locale.ROOT, "%06X", color & 0xFFFFFF);
    }

    private static Integer parseHex(String s) {
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (h.length() != 6) return null;
        try {
            return Integer.parseInt(h, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ================================================================ Overlay tab

    private int swatchX(int i) {
        return px + 156 + 124 + i * 17;
    }

    private void initOverlay() {
        List<Config.HudText> list = cfg().texts;
        clampSelected();
        int maxScroll = Math.max(0, list.size() - TEXT_ROWS);
        textScroll = Math.max(0, Math.min(textScroll, maxScroll));

        int lx = px + 14, ly = py + 46;
        for (int i = 0; i < TEXT_ROWS; i++) {
            final int idx = textScroll + i;
            if (idx >= list.size()) break;
            String raw = list.get(idx).text;
            String label = textRenderer.trimToWidth(raw == null || raw.isEmpty() ? "(empty)" : raw, 82);
            Btn b = pill(lx + 10, ly + 26 + i * 24, 96, 20, label, () -> {
                selectedText = idx;
                rebuild();
            });
            b.fill = idx == selectedText ? LIGHT_SEL : LIGHT;
            b.textColor = 0xFF1A1A1A;
            b.bold = idx == selectedText;
        }
        Btn add = pill(lx + 10, ly + 212, 52, 20, "Add", () -> {
            Config.HudText n = new Config.HudText();
            n.text = "New text";
            n.x = 10;
            n.y = 10 + list.size() * 12;
            list.add(n);
            selectedText = list.size() - 1;
            textScroll = Math.max(0, list.size() - TEXT_ROWS);
            rebuild();
        });
        add.fill = DARK;
        Btn del = pill(lx + 68, ly + 212, 52, 20, "Delete", () -> {
            if (list.size() > 1) list.remove(selectedText);
            clampSelected();
            rebuild();
        });
        del.fill = DARK;
        del.enabled = list.size() > 1;

        final Config.HudText t = cur();
        if (t == null) {
            doneButton();
            return;
        }
        int x0 = px + 156;

        pillField(x0, py + 46, 310, 24, 44, t.text, 120, s -> t.text = s);

        hexField = pillField(x0 + 54, py + 82, 62, 20, 0, hex(t.color), 7, s -> {
            Integer c = parseHex(s);
            if (c != null) t.color = c;
        });

        int ty = py + 136;
        toggle(x0, ty, 72, "Visible", () -> t.visible, v -> t.visible = v);
        toggle(x0 + 74, ty, 72, "Shadow", () -> t.shadow, v -> t.shadow = v);
        toggle(x0 + 148, ty, 90, "Background", () -> t.background, v -> t.background = v);
        toggle(x0 + 240, ty, 68, "Rainbow", () -> t.rainbow, v -> t.rainbow = v);

        ty = py + 164;
        toggle(x0, ty, 150, "Green / red by profit", () -> t.profitColor, v -> t.profitColor = v);
        pill(x0 + 158, ty, 20, 20, "-", () -> t.scale = Math.max(0.5f, Math.round((t.scale - 0.1f) * 10f) / 10f));
        pill(x0 + 180, ty, 58, 20, () -> "Scale : " + String.format(Locale.ROOT, "%.1f", t.scale), () -> { });
        pill(x0 + 240, ty, 20, 20, "+", () -> t.scale = Math.min(5.0f, Math.round((t.scale + 0.1f) * 10f) / 10f));

        ty = py + 192;
        pill(x0, ty, 130, 24, "Move on screen", () -> client.setScreen(new EditHudScreen(this, selectedText)));
        toggle(x0 + 138, ty, 110, "Overlay", () -> cfg().hudEnabled, v -> cfg().hudEnabled = v).h = 24;

        doneButton();
    }

    private void drawOverlay(DrawContext ctx) {
        List<Config.HudText> list = cfg().texts;
        roundRect(ctx, px + 14, py + 46, 130, 240, 12, BLACK);
        centerText(ctx, "Texts", px + 14 + 65, py + 46 + 9, WHITE);
        scrollbar(ctx, px + 14 + 130 - 13, py + 46 + 30, 164, textScroll, list.size(), TEXT_ROWS);

        Config.HudText t = cur();
        if (t == null) return;
        int x0 = px + 156;

        ctx.drawText(textRenderer, "Text:", x0 + 14, py + 46 + 8, WHITE, false);
        ctx.drawText(textRenderer, "Colour :", x0, py + 88, WHITE, false);

        for (int i = 0; i < SWATCHES.length; i++) {
            int x = swatchX(i), y = py + 85;
            boolean on = SWATCHES[i] == t.color && !t.rainbow;
            roundRect(ctx, x - 1, y - 1, 16, 16, 5, on ? WHITE : BLACK);
            roundRect(ctx, x, y, 14, 14, 4, 0xFF000000 | SWATCHES[i]);
        }
        int preview = HudRenderer.colorOf(t);
        roundRect(ctx, x0 + 268, py + 85, 42, 14, 5, 0xFF000000 | preview);

        roundRect(ctx, x0, py + 110, 310, 18, 9, BLACK);
        centerText(ctx, "{profit} {total} {balance} {session} {received} {sent}", x0 + 155, py + 115, GRAY);

        ctx.drawText(textRenderer, "Position: " + t.x + ", " + t.y, x0, py + 224, GRAY, false);
    }

    // ================================================================ Overview tab

    private void initOverview() {
        pill(px + 320, py + 46, 146, 28, () -> {
            long from = rangeFrom();
            long to = System.currentTimeMillis();
            long shownFrom = datePreset == 0 ? earliestStart(to) : from;
            return "Date: " + F_DATE.format(Instant.ofEpochMilli(shownFrom)) + " - " + F_DATE.format(Instant.ofEpochMilli(to));
        }, () -> datePreset = (datePreset + 1) % DATE_PRESETS.length);
    }

    private long rangeFrom() {
        long now = System.currentTimeMillis();
        return switch (datePreset) {
            case 1 -> LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant().toEpochMilli();
            case 2 -> now - 7L * 86_400_000L;
            case 3 -> now - 30L * 86_400_000L;
            default -> 0L;
        };
    }

    private long earliestStart(long fallback) {
        long e = Long.MAX_VALUE;
        for (Config.Session s : allSessions()) e = Math.min(e, s.startTime);
        return e == Long.MAX_VALUE ? fallback : e;
    }

    private void drawOverview(DrawContext ctx) {
        long now = System.currentTimeMillis();
        long[] total = new long[1];
        List<long[]> pts = overviewPoints(rangeFrom(), now + 60_000L, total);

        // "Total Made : +100B"
        roundRect(ctx, px + 14, py + 46, 120, 28, 12, BLACK);
        String l = "Total Made : ";
        String v = Money.signedPlain(total[0]);
        int w = textRenderer.getWidth(l) + textRenderer.getWidth(v);
        int tx = px + 14 + (120 - w) / 2;
        ctx.drawText(textRenderer, l, tx, py + 56, LABEL, false);
        ctx.drawText(textRenderer, v, tx + textRenderer.getWidth(l), py + 56, 0xFF000000 | Money.profitColor(total[0]), false);

        // title pill
        roundRect(ctx, px + 142, py + 49, 170, 22, 11, BLACK);
        centerText(ctx, "Graph of total money made", px + 142 + 85, py + 56, DIM);

        // Date pill is a button (drawn with the other buttons); hint underneath
        ctx.drawText(textRenderer, DATE_PRESETS[datePreset] + " (click to change)", px + 320 + 4, py + 75, 0xFF777777, false);

        drawGraph(ctx, px + 14, py + 86, 452, 200, pts, 0);
    }

    /** Running total of money made across all sessions inside [from, to]. */
    private List<long[]> overviewPoints(long from, long to, long[] totalOut) {
        long now = System.currentTimeMillis();
        List<long[]> events = new ArrayList<>();
        long earliest = Long.MAX_VALUE;
        for (Config.Session s : allSessions()) {
            long sEnd = s == cfg().active ? now : (s.endTime > 0 ? s.endTime : s.startTime);
            boolean any = false;
            for (long[] e : deltas(s, sEnd)) {
                if (e[0] >= from && e[0] <= to) {
                    events.add(e);
                    any = true;
                }
            }
            if (any) earliest = Math.min(earliest, s.startTime);
        }
        List<long[]> pts = new ArrayList<>();
        if (events.isEmpty()) return pts;
        events.sort(Comparator.comparingLong(e -> e[0]));
        long first = events.get(0)[0];
        long base = Math.min(from > 0 ? from : earliest, first - 60_000L);
        pts.add(new long[]{base, 0});
        long sum = 0;
        for (long[] e : events) {
            sum += e[1];
            pts.add(new long[]{e[0], sum});
        }
        if (now > pts.get(pts.size() - 1)[0]) pts.add(new long[]{now, sum});
        totalOut[0] = sum;
        return pts;
    }

    /** The changes in profit of one session as {time, delta} events. */
    private static List<long[]> deltas(Config.Session s, long sEnd) {
        List<long[]> out = new ArrayList<>();
        if (!s.manual && s.points != null && s.points.size() >= 2) {
            long prev = s.points.get(0)[1];
            for (int i = 1; i < s.points.size(); i++) {
                long[] p = s.points.get(i);
                if (p[1] != prev) out.add(new long[]{p[0], p[1] - prev});
                prev = p[1];
            }
            long fin = s.profit();
            if (fin != prev) out.add(new long[]{sEnd, fin - prev});
        } else {
            long p = s.profit();
            if (p != 0) out.add(new long[]{s.manual ? s.startTime : sEnd, p});
        }
        return out;
    }

    // ================================================================ Sessions tab

    /** Live session first (if any), then saved sessions newest-first. */
    private List<Config.Session> rows() {
        List<Config.Session> rows = new ArrayList<>();
        if (cfg().active != null) rows.add(cfg().active);
        List<Config.Session> saved = cfg().sessions;
        for (int i = saved.size() - 1; i >= 0; i--) rows.add(saved.get(i));
        return rows;
    }

    private List<Config.Session> allSessions() {
        return rows();
    }

    /** The session whose graph is shown: the one you clicked, otherwise the latest. */
    private Config.Session sessionShown() {
        List<Config.Session> rows = rows();
        if (rows.isEmpty()) return null;
        if (selSession != null && rows.contains(selSession)) return selSession;
        selSession = null;
        return rows.get(0);
    }

    private void initSessions() {
        List<Config.Session> rows = rows();
        sessionScroll = Math.max(0, Math.min(sessionScroll, Math.max(0, rows.size() - SESSION_ROWS)));
        Config.Session shown = sessionShown();

        int lx = px + 14, ly = py + 46;
        for (int i = 0; i < SESSION_ROWS; i++) {
            int idx = sessionScroll + i;
            if (idx >= rows.size()) break;
            final Config.Session s = rows.get(idx);
            String label = s.name + " : " + Money.signedPlain(s.profit());
            Btn b = pill(lx + 12, ly + 30 + i * 32, 112, 24, label, () -> {
                selSession = s;
                rebuild();
            });
            b.fill = s == shown ? LIGHT_SEL : LIGHT;
            b.textColor = 0xFF1A1A1A;
            b.bold = s == shown;
        }
        Btn del = pill(lx + 12, ly + 240 - 30, 112, 20, "Delete session", () -> {
            Config.Session sel = sessionShown();
            if (sel != null && sel != cfg().active) {
                cfg().sessions.remove(sel);
                selSession = null;
                Config.save();
                rebuild();
            }
        });
        del.fill = DARK;
        del.enabled = shown != null && shown != cfg().active;

        doneButton();
    }

    private void drawSessions(DrawContext ctx) {
        List<Config.Session> rows = rows();
        roundRect(ctx, px + 14, py + 46, 150, 240, 12, BLACK);
        centerText(ctx, "Sessions", px + 14 + 75, py + 46 + 9, WHITE);
        scrollbar(ctx, px + 14 + 150 - 14, py + 46 + 34, 152, sessionScroll, rows.size(), SESSION_ROWS);
        if (rows.isEmpty()) {
            centerText(ctx, "No sessions yet", px + 14 + 75, py + 46 + 100, GRAY);
        }

        roundRect(ctx, px + 211, py + 46, 220, 24, 12, BLACK);
        centerText(ctx, "Money made over time", px + 211 + 110, py + 53, DIM);

        Config.Session s = sessionShown();
        List<long[]> pts = s == null ? new ArrayList<>() : sessionPoints(s);
        drawGraph(ctx, px + 176, py + 76, 290, 176, pts, 14);
        if (s != null) {
            int pw = 120;
            int gx = px + 176 + (290 - pw) / 2;
            roundRect(ctx, gx, py + 76 + 8, pw, 16, 8, LIGHT_SEL);
            String name = s.name + (s == cfg().active ? " (live)" : "");
            centerText(ctx, textRenderer.trimToWidth(name, pw - 10), gx + pw / 2, py + 76 + 12, 0xFF1A1A1A);

            long end = s == cfg().active ? System.currentTimeMillis() : s.endTime;
            String info = s.manual ? "Added " + F_DATE_TIME.format(Instant.ofEpochMilli(s.startTime))
                    : "Started " + F_DATE_TIME.format(Instant.ofEpochMilli(s.startTime)) + "  -  " + Money.duration(end - s.startTime);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(info, 180), px + 176, py + 270, GRAY, false);
        }
    }

    /** {time, profit} points of one session, for its graph. */
    private List<long[]> sessionPoints(Config.Session s) {
        boolean live = s == cfg().active;
        long now = System.currentTimeMillis();
        long profit = s.profit();
        List<long[]> out = new ArrayList<>();
        if (!s.manual && s.points != null && s.points.size() >= 2) {
            out.addAll(s.points);
            long[] last = out.get(out.size() - 1);
            if (live) {
                if (now > last[0]) out.add(new long[]{now, profit});
            } else if (last[1] != profit) {
                out.add(new long[]{Math.max(s.endTime, last[0] + 1), profit});
            }
        } else if (s.manual) {
            out.add(new long[]{s.startTime - 1_800_000L, 0});
            out.add(new long[]{s.startTime, profit});
        } else {
            out.add(new long[]{s.startTime, 0});
            long end = live ? now : Math.max(s.endTime, s.startTime + 1);
            out.add(new long[]{end, profit});
        }
        return out;
    }

    // ================================================================ Settings tab

    private void initSettings() {
        int x0 = px + 14;

        toggle(x0, py + 116, 150, "Track /pay from chat", () -> cfg().payTracking, Tracker::setPayTracking);
        toggle(x0 + 156, py + 116, 100, "Count tax", () -> cfg().countTax, v -> cfg().countTax = v);
        toggle(x0 + 262, py + 116, 120, "Auto session", () -> cfg().autoSession, v -> cfg().autoSession = v);

        pill(x0, py + 140, 110, 20, () -> cfg().active != null ? "Stop session" : "Start session", () -> {
            if (cfg().active != null) Tracker.stopSession();
            else Tracker.startSession();
        });
        pill(x0 + 116, py + 140, 100, 20, "Reset session", () -> {
            Tracker.resetSession();
            flash("Session reset - profit is back to $0");
        });
        toggle(x0 + 222, py + 140, 170, "Only on DonutSMP", () -> cfg().onlyOnDonut, v -> cfg().onlyOnDonut = v);

        pillField(x0 + 104, py + 164, 100, 20, 0, cfg().keyword, 20, s -> cfg().keyword = s);

        manualField = pillField(x0 + 104, py + 188, 100, 20, 0, "", 16, null);
        hints.put(manualField, "-500k or +2.5M");
        pill(x0 + 210, py + 188, 50, 20, "Add", () -> {
            Long v = Money.parse(manualField.getText());
            if (v == null) {
                flash("Couldn't read that amount");
                return;
            }
            Tracker.addAdjust(v);
            manualField.setText("");
            flash("Added " + Money.signedPlain(v) + " to this session");
        });

        balanceField = pillField(x0 + 104, py + 212, 100, 20, 0, "", 16, null);
        hints.put(balanceField, "e.g. 1.5M");
        pill(x0 + 210, py + 212, 50, 20, "Set", () -> {
            Long v = Money.parse(balanceField.getText());
            if (v == null || v < 0) {
                flash("Couldn't read that balance");
                return;
            }
            Tracker.setBalanceManual(v);
            balanceField.setText("");
            flash("Balance set to $" + Money.compact(v));
        });

        nameField = pillField(x0 + 104, py + 236, 96, 20, 0, "", 24, null);
        hints.put(nameField, "Session name");
        profitField = pillField(x0 + 204, py + 236, 76, 20, 0, "", 16, null);
        hints.put(profitField, "+/- amount");
        pill(x0 + 284, py + 236, 90, 20, "Add session", () -> {
            Long v = Money.parse(profitField.getText());
            if (v == null) {
                flash("Couldn't read that profit/loss amount");
                return;
            }
            Config.Session s = new Config.Session();
            String n = nameField.getText().trim();
            s.name = n.isEmpty() ? "Manual session" : n;
            s.manual = true;
            s.adjust = v;
            s.startTime = System.currentTimeMillis();
            s.endTime = s.startTime;
            cfg().sessions.add(s);
            Config.save();
            nameField.setText("");
            profitField.setText("");
            flash("Added session: " + Money.signedPlain(v));
        });

        doneButton();
    }

    private void drawSettings(DrawContext ctx) {
        int x = px + 14;
        ctx.drawText(textRenderer, "Balance: " + (Tracker.balance >= 0 ? "$" + Money.compact(Tracker.balance) : "unknown (type /bal)"),
                x, py + 46, WHITE, false);

        Config.Session a = cfg().active;
        if (a != null) {
            long p = Tracker.activeProfit();
            ctx.drawText(textRenderer, "This session: " + Money.signed(p) + "   (" + Money.duration(Tracker.sessionMillis()) + ")",
                    x, py + 57, 0xFF000000 | Money.profitColor(p), false);
            ctx.drawText(textRenderer, "Received $" + Money.compact(a.received) + "   Sent $" + Money.compact(a.sent)
                    + (a.chatMode ? "   (profit = received - sent)" : "   (profit = balance change)"), x, py + 68, GRAY, false);
        } else {
            ctx.drawText(textRenderer, "No active session", x, py + 57, GRAY, false);
        }
        long total = Tracker.totalProfit();
        ctx.drawText(textRenderer, "All-time: " + Money.signed(total) + "  over " + cfg().sessions.size() + " saved sessions",
                x, py + 79, 0xFF000000 | Money.profitColor(total), false);
        ctx.drawText(textRenderer, "Last /pay seen: " + Tracker.lastPayment, x, py + 90, GRAY, false);
        ctx.drawText(textRenderer, Tracker.status, x, py + 101, GRAY, false);

        ctx.drawText(textRenderer, "Scoreboard word:", x, py + 170, LABEL, false);
        ctx.drawText(textRenderer, "Manual win/loss:", x, py + 194, LABEL, false);
        ctx.drawText(textRenderer, "(use - for a loss)", x + 266, py + 194, GRAY, false);
        ctx.drawText(textRenderer, "Set balance:", x, py + 218, LABEL, false);
        ctx.drawText(textRenderer, "(or just type /bal)", x + 266, py + 218, GRAY, false);
        ctx.drawText(textRenderer, "Add past session:", x, py + 242, LABEL, false);
    }

    // ================================================================ graph

    private void drawGraph(DrawContext ctx, int gx, int gy, int gw, int gh, List<long[]> pts, int topPad) {
        roundRect(ctx, gx, gy, gw, gh, 12, BLACK);
        int left = gx + 48, right = gx + gw - 24, top = gy + 16 + topPad, bottom = gy + gh - 26;

        if (pts.isEmpty()) {
            centerText(ctx, "No data yet - make or receive a payment", gx + gw / 2, gy + gh / 2 - 4, DIM);
            return;
        }

        long minT = pts.get(0)[0];
        long maxT = pts.get(pts.size() - 1)[0];
        if (maxT <= minT) maxT = minT + 3_600_000L;
        long minV = 0, maxV = 0;
        for (long[] p : pts) {
            minV = Math.min(minV, p[1]);
            maxV = Math.max(maxV, p[1]);
        }
        if (minV == maxV) maxV = minV + 100;

        long step = niceStep((maxV - minV) / 4.0);
        long tickMin = Math.floorDiv(minV, step) * step;
        long tickMax = -Math.floorDiv(-maxV, step) * step;
        if (tickMax == tickMin) tickMax = tickMin + step;

        int guard = 0;
        for (long v = tickMin; v <= tickMax && guard < 14; v += step, guard++) {
            int y = yOf(v, tickMin, tickMax, top, bottom);
            hline(ctx, left, right, y, v == 0 ? 0xFF3A3A3A : 0xFF1C1C1C);
            String label = Money.compact(v);
            ctx.drawText(textRenderer, label, left - 6 - textRenderer.getWidth(label), y - 4, WHITE, false);
        }

        long span = maxT - minT;
        DateTimeFormatter xf = span < 600_000L ? F_HMS : span <= 36L * 3_600_000L ? F_HM : F_DM;
        for (int i = 0; i <= 4; i++) {
            long t = minT + span * i / 4;
            int x = left + (right - left) * i / 4;
            String label = xf.format(Instant.ofEpochMilli(t));
            ctx.drawText(textRenderer, label, x - textRenderer.getWidth(label) / 2, bottom + 9, WHITE, false);
        }

        // Screen positions, merging points that land on the same pixel column.
        int n = 0;
        double[] xs = new double[pts.size()];
        double[] ys = new double[pts.size()];
        for (long[] p : pts) {
            int x = left + (int) ((p[0] - minT) * (right - left) / (double) (maxT - minT));
            int y = yOf(p[1], tickMin, tickMax, top, bottom);
            if (n > 0 && (int) xs[n - 1] == x) {
                ys[n - 1] = y;
            } else {
                xs[n] = x;
                ys[n] = y;
                n++;
            }
        }
        drawCurve(ctx, xs, ys, n, BLUE);
        if (n <= 30) {
            for (int i = 0; i < n; i++) disc(ctx, xs[i] + 0.5, ys[i] + 0.5, 2.6, BLUE);
        }
    }

    private static int yOf(long v, long tickMin, long tickMax, int top, int bottom) {
        return bottom - (int) Math.round((v - tickMin) * (bottom - top) / (double) (tickMax - tickMin));
    }

    private static long niceStep(double raw) {
        if (raw <= 1) return 1;
        double pow = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / pow;
        double nf = f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10;
        return Math.max(1, (long) (nf * pow));
    }

    /** Smooth (monotone cubic) anti-aliased line through the points (GUI coordinates). */
    private static void drawCurve(DrawContext ctx, double[] gx, double[] gy, int n, int color) {
        if (n < 2) return;
        final double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = gx[i] * S;
            ys[i] = gy[i] * S;
        }
        final double half = 0.8 * S; // half the line thickness, in screen pixels
        phys(ctx, () -> {
            double[] d = new double[n - 1];
            double[] m = new double[n];
            for (int i = 0; i < n - 1; i++) d[i] = (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i]);
            m[0] = d[0];
            m[n - 1] = d[n - 2];
            for (int i = 1; i < n - 1; i++) m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2;
            for (int i = 0; i < n - 1; i++) {
                if (d[i] == 0) {
                    m[i] = 0;
                    m[i + 1] = 0;
                } else {
                    double a = m[i] / d[i], b = m[i + 1] / d[i];
                    double sq = a * a + b * b;
                    if (sq > 9) {
                        double t = 3 / Math.sqrt(sq);
                        m[i] = t * a * d[i];
                        m[i + 1] = t * b * d[i];
                    }
                }
            }
            int seg = 0;
            boolean havePrev = false;
            double prevY = 0;
            for (int x = (int) Math.ceil(xs[0]); x <= (int) Math.floor(xs[n - 1]); x++) {
                while (seg < n - 2 && x > xs[seg + 1]) seg++;
                double h = xs[seg + 1] - xs[seg];
                double t = (x + 0.5 - xs[seg]) / h;
                t = Math.max(0, Math.min(1, t));
                double t2 = t * t, t3 = t2 * t;
                double y = (2 * t3 - 3 * t2 + 1) * ys[seg] + (t3 - 2 * t2 + t) * h * m[seg]
                        + (-2 * t3 + 3 * t2) * ys[seg + 1] + (t3 - t2) * h * m[seg + 1];
                double lo = (havePrev ? Math.min(prevY, y) : y) - half;
                double hi = (havePrev ? Math.max(prevY, y) : y) + half;
                int top = (int) Math.floor(lo), bot = (int) Math.floor(hi);
                if (top == bot) {
                    ctx.fill(x, top, x + 1, top + 1, withCov(color, hi - lo));
                } else {
                    ctx.fill(x, top, x + 1, top + 1, withCov(color, top + 1 - lo));
                    if (bot - top > 1) ctx.fill(x, top + 1, x + 1, bot, color);
                    ctx.fill(x, bot, x + 1, bot + 1, withCov(color, hi - bot));
                }
                prevY = y;
                havePrev = true;
            }
        });
    }

    // ================================================================ drawing helpers

    /** Screen pixels per GUI unit. Drawing on this finer grid keeps edges smooth instead of blocky. */
    private static double S = 2.0;

    /** Runs the drawing in real screen pixels instead of GUI units. */
    private static void phys(DrawContext ctx, Runnable r) {
        var m = ctx.getMatrices();
        m.pushMatrix();
        m.scale((float) (1.0 / S), (float) (1.0 / S));
        r.run();
        m.popMatrix();
    }

    private static int withCov(int color, double cov) {
        int a = (int) Math.round(((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, cov)));
        return (a << 24) | (color & 0xFFFFFF);
    }

    /** Filled rectangle with smooth (anti-aliased) rounded corners. */
    private static void roundRect(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        final int X = (int) Math.round(x * S), Y = (int) Math.round(y * S);
        final int W = (int) Math.round(w * S), H = (int) Math.round(h * S);
        final int R = Math.min((int) Math.round(r * S), Math.min(W, H) / 2);
        phys(ctx, () -> roundRectPhys(ctx, X, Y, W, H, R, color));
    }

    private static void roundRectPhys(DrawContext ctx, int x, int y, int w, int h, int r, int color) {
        if (r <= 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        ctx.fill(x, y + r, x + w, y + h - r, color);
        double[] xl = new double[4];
        for (int dy = 0; dy < r; dy++) {
            double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
            for (int k = 0; k < 4; k++) {
                double yc = r - (dy + (k + 0.5) / 4.0);
                double half = Math.sqrt(Math.max(0, (double) r * r - yc * yc));
                xl[k] = r - half;
                mn = Math.min(mn, xl[k]);
                mx = Math.max(mx, xl[k]);
            }
            int xmin = (int) Math.floor(mn), xfull = (int) Math.ceil(mx);
            for (int xx = xmin; xx < xfull; xx++) {
                double cov = 0;
                for (int k = 0; k < 4; k++) cov += Math.max(0, Math.min(1, xx + 1 - xl[k]));
                cov /= 4;
                if (cov <= 0) continue;
                int c = withCov(color, cov);
                ctx.fill(x + xx, y + dy, x + xx + 1, y + dy + 1, c);
                ctx.fill(x + w - xx - 1, y + dy, x + w - xx, y + dy + 1, c);
                ctx.fill(x + xx, y + h - dy - 1, x + xx + 1, y + h - dy, c);
                ctx.fill(x + w - xx - 1, y + h - dy - 1, x + w - xx, y + h - dy, c);
            }
            if (xfull < w - xfull) {
                ctx.fill(x + xfull, y + dy, x + w - xfull, y + dy + 1, color);
                ctx.fill(x + xfull, y + h - dy - 1, x + w - xfull, y + h - dy, color);
            }
        }
    }

    /** Smooth filled circle (GUI coordinates). */
    private static void disc(DrawContext ctx, double cx, double cy, double rad, int color) {
        final double CX = cx * S, CY = cy * S, R = rad * S;
        phys(ctx, () -> {
            int y0 = (int) Math.floor(CY - R - 1), y1 = (int) Math.ceil(CY + R + 1);
            for (int yy = y0; yy < y1; yy++) {
                double dy = yy + 0.5 - CY;
                double inner = R - 0.8;
                int sa = Integer.MAX_VALUE, sb = Integer.MIN_VALUE;
                if (inner > Math.abs(dy)) {
                    double ih = Math.sqrt(inner * inner - dy * dy);
                    int a = (int) Math.ceil(CX - ih), b = (int) Math.floor(CX + ih);
                    if (b > a) {
                        ctx.fill(a, yy, b, yy + 1, color);
                        sa = a;
                        sb = b;
                    }
                }
                double outer = R + 0.8;
                if (outer <= Math.abs(dy)) continue;
                double oh = Math.sqrt(outer * outer - dy * dy);
                int xl = (int) Math.floor(CX - oh), xr = (int) Math.ceil(CX + oh);
                for (int xx = xl; xx < xr; xx++) {
                    if (xx >= sa && xx < sb) continue;
                    int hit = 0;
                    for (int i = 0; i < 4; i++) {
                        for (int j = 0; j < 4; j++) {
                            double ddx = xx + (i + 0.5) / 4 - CX, ddy = yy + (j + 0.5) / 4 - CY;
                            if (ddx * ddx + ddy * ddy <= R * R) hit++;
                        }
                    }
                    if (hit > 0) ctx.fill(xx, yy, xx + 1, yy + 1, withCov(color, hit / 16.0));
                }
            }
        });
    }

    /** One-screen-pixel-thick horizontal line (GUI coordinates). */
    private static void hline(DrawContext ctx, int x0, int x1, int y, int color) {
        final int a = (int) Math.round(x0 * S), b = (int) Math.round(x1 * S);
        final int yy = (int) Math.round((y + 0.5) * S);
        phys(ctx, () -> ctx.fill(a, yy, b, yy + 1, color));
    }

    private void centerText(DrawContext ctx, String s, int cx, int y, int color) {
        ctx.drawText(textRenderer, s, cx - textRenderer.getWidth(s) / 2, y, color, false);
    }

    private static int lighten(int c, int amt) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + amt);
        int g = Math.min(255, ((c >> 8) & 0xFF) + amt);
        int b = Math.min(255, (c & 0xFF) + amt);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Vertical line with a ring at each end and a thumb showing the scroll position. */
    private static void scrollbar(DrawContext ctx, int x, int y, int h, int scroll, int total, int visible) {
        roundRect(ctx, x, y, 2, h, 1, WHITE);
        ring(ctx, x + 1, y);
        ring(ctx, x + 1, y + h);
        if (total > visible) {
            int th = Math.max(12, h * visible / total);
            int ty = y + (int) ((h - th) * (scroll / (double) (total - visible)));
            roundRect(ctx, x - 1, ty, 4, th, 2, WHITE);
        }
    }

    private static void ring(DrawContext ctx, int cx, int cy) {
        disc(ctx, cx, cy, 3.6, WHITE);
        disc(ctx, cx, cy, 1.6, BLACK);
    }

    // ================================================================ tab bar

    private int tabX(int i) {
        int total = TAB_GAP * (TAB_NAMES.length - 1);
        for (int w : TAB_WIDTHS) total += w;
        int x = px + (PW - total) / 2;
        for (int k = 0; k < i; k++) x += TAB_WIDTHS[k] + TAB_GAP;
        return x;
    }

    private boolean overTab(int i, double mx, double my) {
        int x = tabX(i), y = py + 10;
        return mx >= x && mx < x + TAB_WIDTHS[i] && my >= y && my < y + TAB_H;
    }

    private void drawTabs(DrawContext ctx, int mouseX, int mouseY) {
        for (int i = 0; i < TAB_NAMES.length; i++) {
            int x = tabX(i), y = py + 10, w = TAB_WIDTHS[i];
            roundRect(ctx, x, y, w, TAB_H, TAB_H / 2, BLACK);
            boolean active = i == tab;
            boolean hover = overTab(i, mouseX, mouseY);
            int color = active ? WHITE : hover ? 0xFFDDDDDD : DIM;
            String label = TAB_NAMES[i];
            int tw = textRenderer.getWidth(label);
            int tx = x + (w - tw) / 2;
            int ty = y + (TAB_H - textRenderer.fontHeight) / 2 + 1;
            ctx.drawText(textRenderer, label, tx, ty, color, false);
            if (active) ctx.fill(tx, ty + textRenderer.fontHeight + 1, tx + tw, ty + textRenderer.fontHeight + 2, BLUE);
        }
    }

    private void drawButtons(DrawContext ctx, int mx, int my) {
        for (Btn b : btns) {
            boolean hover = b.enabled && mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
            int fill = hover ? lighten(b.fill, 0x1C) : b.fill;
            roundRect(ctx, b.x, b.y, b.w, b.h, Math.min(b.h / 2, 10), fill);
            String s = textRenderer.trimToWidth(b.label.get(), b.w - 8);
            Text txt = b.bold ? Text.literal(s).styled(st -> st.withBold(true)) : Text.literal(s);
            int tw = textRenderer.getWidth(txt);
            int color = b.enabled ? b.textColor : 0xFF555555;
            ctx.drawText(textRenderer, txt, b.x + (b.w - tw) / 2, b.y + (b.h - 8) / 2 + 1, color, false);
        }
    }

    // ================================================================ rendering

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Drawn manually in render() so the panel isn't blurred.
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        S = Math.max(1.0, client.getWindow().getScaleFactor());
        ctx.fill(0, 0, width, height, 0x99000000);
        roundRect(ctx, px, py, PW, PH, 14, BG);
        drawTabs(ctx, mouseX, mouseY);

        for (int[] p : fieldPills) roundRect(ctx, p[0], p[1], p[2], p[3], Math.min(p[3] / 2, 10), BLACK);

        switch (tab) {
            case 0 -> drawOverlay(ctx);
            case 1 -> drawOverview(ctx);
            case 2 -> drawSessions(ctx);
            default -> drawSettings(ctx);
        }
        drawButtons(ctx, mouseX, mouseY);

        super.render(ctx, mouseX, mouseY, delta); // the text boxes

        for (Map.Entry<TextFieldWidget, String> e : hints.entrySet()) {
            TextFieldWidget f = e.getKey();
            if (f.getText().isEmpty() && !f.isFocused()) {
                ctx.drawText(textRenderer, e.getValue(), f.getX(), f.getY() + 1, 0xFF707070, false);
            }
        }

        if (!statusMsg.isEmpty() && System.currentTimeMillis() < statusUntil) {
            ctx.drawText(textRenderer, statusMsg, px + 14, py + PH - 30, 0xFFFFD27F, false);
        }
    }

    // ================================================================ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        if (click.button() == 0) {
            for (int i = 0; i < TAB_NAMES.length; i++) {
                if (overTab(i, mx, my)) {
                    if (tab != i) {
                        tab = i;
                        lastTab = i;
                        rebuild();
                    }
                    return true;
                }
            }
            for (int i = btns.size() - 1; i >= 0; i--) {
                Btn b = btns.get(i);
                if (b.enabled && mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) {
                    b.action.run();
                    return true;
                }
            }
        }
        if (super.mouseClicked(click, doubled)) return true;
        if (tab == 0 && click.button() == 0) {
            Config.HudText t = cur();
            if (t != null) {
                for (int i = 0; i < SWATCHES.length; i++) {
                    int x = swatchX(i), y = py + 85;
                    if (mx >= x && mx < x + 14 && my >= y && my < y + 14) {
                        t.color = SWATCHES[i];
                        t.rainbow = false;
                        t.profitColor = false;
                        rebuild();
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        int dir = vertical > 0 ? -1 : 1;
        if (tab == 0 && mx >= px + 14 && mx < px + 144) {
            textScroll += dir;
            rebuild();
            return true;
        }
        if (tab == 2 && mx >= px + 14 && mx < px + 164) {
            sessionScroll += dir;
            rebuild();
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public void close() {
        client.setScreen(parent);
    }
}
