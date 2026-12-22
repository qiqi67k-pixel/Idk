package com.donuttracker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the player's money from the sidebar scoreboard (or from a "Balance: $..." chat message). */
public final class BalanceReader {
    // Anchored to the start of the message so other players typing "balance 5" in chat can't spoof it.
    private static final Pattern CHAT = Pattern.compile(
            "(?i)^\\W{0,6}(?:your\\s+)?(?:current\\s+)?(?:balance|money)\\b[^0-9$\\-]{0,20}"
                    + "(\\$?\\s*[0-9][0-9,]*(?:\\.[0-9]+)?\\s*[kmbt]?)(?![a-z])");

    // DonutSMP's /bal reply: "You have $ 330,496,203"
    private static final Pattern YOU_HAVE = Pattern.compile(
            "(?i)^you have \\$\\s?([0-9][0-9,]*(?:\\.[0-9]+)?[kmbt]?)\\s*[.!]?$");

    private BalanceReader() {}

    public static Long fromScoreboard(MinecraftClient mc, String keyword) {
        if (mc.world == null) return null;
        Scoreboard sb = mc.world.getScoreboard();
        ScoreboardObjective obj = sb.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        if (obj == null) return null;

        List<ScoreboardEntry> entries = new ArrayList<>(sb.getScoreboardEntries(obj));
        entries.sort((a, b) -> {
            int c = Integer.compare(b.value(), a.value());
            return c != 0 ? c : a.owner().compareToIgnoreCase(b.owner());
        });

        List<String> lines = new ArrayList<>();
        for (ScoreboardEntry e : entries) {
            Team team = sb.getScoreHolderTeam(e.owner());
            lines.add(Team.decorateName(team, e.name()).getString());
        }

        String kw = keyword == null ? "" : keyword.toLowerCase(Locale.ROOT).trim();
        if (kw.isEmpty()) kw = "money";

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int idx = line.toLowerCase(Locale.ROOT).indexOf(kw);
            if (idx < 0) continue;

            Long v = Money.parseAfter(line, kw);                       // "Money $1.2M"
            if (v == null && idx > 0) v = Money.parse(line.substring(0, idx)); // "$1.2M Money"
            if (v == null && i + 1 < lines.size()) v = Money.parse(lines.get(i + 1)); // value on next line
            if (v != null && v >= 0) return v;
        }
        return null;
    }

    public static Long fromChat(String message) {
        if (message == null) return null;
        String msg = message.trim();
        Matcher m = YOU_HAVE.matcher(msg);
        if (!m.find()) m = CHAT.matcher(msg);
        if (!m.find()) return null;
        Long v = Money.parse(m.group(1));
        return v != null && v >= 0 ? v : null;
    }
}
