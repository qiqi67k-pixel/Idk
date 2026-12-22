package com.donuttracker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

import java.util.Locale;

/** Keeps track of the live balance and the current session's profit/loss. */
public final class Tracker {
    /** Last known balance, or -1 if it hasn't been read yet. */
    public static long balance = -1;
    public static String status = "Waiting for balance...";
    public static String lastPayment = "none seen yet";

    private static long lastScoreboardRead = 0;
    private static int ticks = 0;
    private static boolean suppressAuto = false;

    private Tracker() {}

    private static Config cfg() {
        return Config.INSTANCE;
    }

    public static boolean isDonut(MinecraftClient mc) {
        ServerInfo info = mc.getCurrentServerEntry();
        return info != null && info.address != null
                && info.address.toLowerCase(Locale.ROOT).contains("donut");
    }

    // ---------------------------------------------------------------- events

    public static void tick(MinecraftClient mc) {
        if (mc.world == null || mc.player == null) return;
        ticks++;
        if (ticks % 600 == 0 && cfg().active != null) Config.save();
        if (ticks % 10 != 0) return;

        if (cfg().onlyOnDonut && !isDonut(mc)) {
            status = "Not on DonutSMP - tracking paused (see 'Only on DonutSMP')";
            return;
        }
        Long b = BalanceReader.fromScoreboard(mc, cfg().keyword);
        if (b != null) {
            lastScoreboardRead = System.currentTimeMillis();
            status = "Reading balance from the scoreboard";
            applyBalance(b);
        } else if (System.currentTimeMillis() - lastScoreboardRead > 10_000) {
            status = balance >= 0
                    ? "Scoreboard line not found - using last known balance"
                    : "No balance found - check the scoreboard word below";
        }
    }

    public static void onChat(Text message) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (cfg().onlyOnDonut && !isDonut(mc)) return;
        String msg = message.getString();

        if (cfg().payTracking) {
            PayParser.Payment p = PayParser.parse(msg, cfg().countTax);
            if (p != null) {
                onPayment(p.amount, p.received);
                return;
            }
        }

        // A /bal reply always sets the balance (it's exact, and you asked for it).
        Long b = BalanceReader.fromChat(msg);
        if (b != null) {
            status = "Balance read from /bal";
            applyBalance(b);
        }
    }

    public static void onJoin() {
        suppressAuto = false;
        balance = -1;
        lastScoreboardRead = 0;
        status = "Waiting for balance...";
    }

    public static void onDisconnect() {
        stopSession();
        balance = -1;
    }

    public static void onShutdown() {
        stopSession();
        Config.save();
    }

    // -------------------------------------------------------------- balance

    private static void applyBalance(long b) {
        balance = b;
        Config.Session s = cfg().active;
        if (s == null && cfg().autoSession && !suppressAuto) {
            startSession();
            s = cfg().active;
        }
        if (s != null) {
            if (s.startBalance < 0) s.startBalance = b;
            s.endBalance = b;
            s.record();
        }
    }

    /** A /pay was seen in chat: received adds to the session, sent subtracts. */
    private static void onPayment(long amount, boolean received) {
        Config.Session s = cfg().active;
        if (s == null && cfg().autoSession && !suppressAuto) {
            startSession();
            s = cfg().active;
        }
        lastPayment = (received ? "+" : "-") + "$" + Money.compact(amount) + (s == null ? "  (no active session)" : "");
        if (s == null) return;
        if (received) s.received += amount;
        else s.sent += amount;
        s.record();
        // Keep the shown balance in step between /bal checks.
        if (balance >= 0) applyBalance(Math.max(0, balance + (received ? amount : -amount)));
        Config.save();
    }

    /** Turn chat tracking on/off; the running session switches over too. */
    public static void setPayTracking(boolean on) {
        cfg().payTracking = on;
        if (cfg().active != null) cfg().active.chatMode = on;
        Config.save();
    }

    /** Manually tell the tracker what your balance is (useful if it can't be read automatically). */
    public static void setBalanceManual(long b) {
        applyBalance(b);
        status = "Balance set manually";
    }

    // ------------------------------------------------------------- sessions

    public static void startSession() {
        suppressAuto = false;
        if (cfg().active != null) return;
        Config.Session s = new Config.Session();
        s.name = "Session " + (++cfg().sessionCounter);
        s.chatMode = cfg().payTracking;
        s.startTime = System.currentTimeMillis();
        s.startBalance = balance;
        s.endBalance = balance;
        s.record();
        cfg().active = s;
        Config.save();
    }

    public static void stopSession() {
        Config.Session s = cfg().active;
        if (s == null) return;
        s.endTime = System.currentTimeMillis();
        if (balance >= 0) s.endBalance = balance;
        s.record();
        cfg().active = null;
        suppressAuto = true;
        // Don't clutter the history with sessions that lasted a few seconds and changed nothing.
        if (s.endTime - s.startTime >= 5_000 || s.adjust != 0) {
            cfg().sessions.add(s);
        }
        Config.save();
    }

    public static void resetSession() {
        Config.Session s = cfg().active;
        if (s == null) return;
        s.startTime = System.currentTimeMillis();
        s.startBalance = balance;
        s.endBalance = balance;
        s.adjust = 0;
        s.received = 0;
        s.sent = 0;
        if (s.points != null) s.points.clear();
        s.record();
        Config.save();
    }

    /** Manually add a win (positive) or loss (negative) to the current session. */
    public static void addAdjust(long amount) {
        if (cfg().active == null) startSession();
        cfg().active.adjust += amount;
        cfg().active.record();
        Config.save();
    }

    public static long activeProfit() {
        Config.Session s = cfg().active;
        return s == null ? 0 : s.profit();
    }

    public static long totalProfit() {
        long sum = activeProfit();
        for (Config.Session s : cfg().sessions) sum += s.profit();
        return sum;
    }

    public static long sessionMillis() {
        Config.Session s = cfg().active;
        return s == null ? 0 : System.currentTimeMillis() - s.startTime;
    }

    // --------------------------------------------------------- HUD helpers

    /** Replaces {balance} {profit} {total} {session} {received} {sent} in an overlay's text. */
    public static String fill(String t) {
        if (t == null) return "";
        if (t.indexOf('{') < 0) return t;
        Config.Session a = cfg().active;
        return t.replace("{balance}", balance >= 0 ? "$" + Money.compact(balance) : "?")
                .replace("{received}", "$" + Money.compact(a == null ? 0 : a.received))
                .replace("{sent}", "$" + Money.compact(a == null ? 0 : a.sent))
                .replace("{profit}", Money.signed(activeProfit()))
                .replace("{total}", Money.signed(totalProfit()))
                .replace("{session}", Money.clock(sessionMillis()));
    }

    /** Green/red/white depending on whether the value the text shows is up, down or flat. */
    public static int profitColor(String raw) {
        boolean total = raw != null && raw.contains("{total}") && !raw.contains("{profit}");
        return Money.profitColor(total ? totalProfit() : activeProfit());
    }
}
