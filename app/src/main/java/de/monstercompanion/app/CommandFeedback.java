package de.monstercompanion.app;

/** Text feedback is ephemeral; it never claims an unverified device change. */
public final class CommandFeedback {
  public static String format(String heard, String outcome) {
    if (heard == null || heard.trim().isEmpty()) return outcome;
    String text = heard.replaceAll("[\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
    if (text.length() > 100) text = text.substring(0, 100) + "…";
    return "„" + text + "“\n" + outcome;
  }
}
