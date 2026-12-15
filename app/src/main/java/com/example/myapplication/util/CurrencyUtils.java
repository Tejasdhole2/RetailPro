package com.example.myapplication.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class CurrencyUtils {
    private static final Locale INDIA_LOCALE = Locale.forLanguageTag("en-IN");

    private CurrencyUtils() {}

    public static String format(double amount) {
        return format(amount, "₹");
    }

    public static String format(double amount, String symbol) {
        String prefix = "₹";
        if (symbol != null && !symbol.trim().isEmpty()) {
            String trimmed = symbol.trim();
            if ("₹".equals(trimmed) || "$".equals(trimmed) || "€".equals(trimmed)
                    || "£".equals(trimmed) || "Rs.".equals(trimmed) || "INR ".equals(trimmed)) {
                prefix = trimmed;
            }
        }
        boolean negative = amount < 0;
        double abs = Math.abs(amount);

        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.US);
        DecimalFormat plain = new DecimalFormat("0.00", symbols);
        String raw = plain.format(abs);
        int dotIdx = raw.indexOf('.');
        String intPart = raw.substring(0, dotIdx);
        String decPart = raw.substring(dotIdx);

        String grouped;
        if (intPart.length() <= 3) {
            grouped = intPart;
        } else {
            String lastThree = intPart.substring(intPart.length() - 3);
            String rest = intPart.substring(0, intPart.length() - 3);
            StringBuilder sb = new StringBuilder();
            for (int i = rest.length() - 1, count = 0; i >= 0; i--, count++) {
                if (count > 0 && count % 2 == 0) {
                    sb.append(',');
                }
                sb.append(rest.charAt(i));
            }
            grouped = sb.reverse().toString() + "," + lastThree;
        }

        return (negative ? "-" : "") + prefix + grouped + decPart;
    }

    public static String formatCompact(double amount) {
        if (amount >= 10000000) {
            return String.format(INDIA_LOCALE, "₹%.2fCr", amount / 10000000.0);
        }
        if (amount >= 100000) {
            return String.format(INDIA_LOCALE, "₹%.2fL", amount / 100000.0);
        }
        return format(amount);
    }
}
