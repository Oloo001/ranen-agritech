package com.ranen.ranen.calendar;

public record AdviceMessage(int templateId, String language, String crop, String milestone,
                            String message, boolean reviewed, boolean exists, String reviewedBy) {

    public int length() {
        return message.length();
    }

    // Curly quotes pasted from Word are the usual cause: they can switch an SMS to a shorter, costlier encoding.
    public boolean hasNonAscii() {
        return message.chars().anyMatch(c -> c > 127);
    }

    public String status() {
        if (!exists) {
            return "missing";
        }
        if (language.equals("en")) {
            return "source text";
        }
        return reviewed ? "approved" : "needs review";
    }
}
