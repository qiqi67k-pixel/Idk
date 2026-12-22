package com.donuttracker;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads DonutSMP payment messages:
 * <pre>
 *   Steve paid you $ 7.4M
 *   You were paid $ 60K by Steve
 *   You were paid $ 4.8M while you were away
 *   You paid Steve $ 6M (+$ 120K tax)
 * </pre>
 * Every pattern must match the WHOLE message, so a player typing something similar in chat
 * (which arrives with a name prefix) can't fake a payment.
 */
public final class PayParser {
    public static final class Payment {
        public final long amount;
        public final boolean received;

        Payment(long amount, boolean received) {
            this.amount = amount;
            this.received = received;
        }
    }

    private static final String NAME = "\\.?[A-Za-z0-9_]{1,16}";
    private static final String AMT = "\\$\\s?([0-9][0-9,]*(?:\\.[0-9]+)?[kKmMbBtT]?)";
    private static final String END = "\\s*[.!]?\\s*$";

    private static final Pattern RECEIVED = Pattern.compile("^(" + NAME + ") paid you " + AMT + END);
    private static final Pattern PAID_BY = Pattern.compile("^You were paid " + AMT + " by (" + NAME + ")" + END);
    private static final Pattern AWAY = Pattern.compile("^You were paid " + AMT + " while you were away" + END);
    private static final Pattern SENT = Pattern.compile(
            "^You paid (" + NAME + ") " + AMT + "(?:\\s*\\(\\+\\s*" + AMT + "\\s*tax\\))?" + END);

    private PayParser() {}

    /** Returns the payment this message describes, or null if it isn't one. */
    public static Payment parse(String message, boolean countTax) {
        if (message == null) return null;
        String msg = message.trim();
        if (msg.isEmpty() || msg.length() > 200) return null;

        Matcher m = SENT.matcher(msg);
        if (m.find()) {
            Long amount = Money.parse(m.group(2));
            if (amount == null) return null;
            if (countTax && m.group(3) != null) {
                Long tax = Money.parse(m.group(3));
                if (tax != null) amount += tax;
            }
            return new Payment(amount, false);
        }

        m = RECEIVED.matcher(msg);
        if (m.find()) return of(Money.parse(m.group(2)));

        m = PAID_BY.matcher(msg);
        if (m.find()) return of(Money.parse(m.group(1)));

        m = AWAY.matcher(msg);
        if (m.find()) return of(Money.parse(m.group(1)));

        return null;
    }

    private static Payment of(Long amount) {
        return amount == null ? null : new Payment(amount, true);
    }
}
