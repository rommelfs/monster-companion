package de.monstercompanion.app;

/** Observed request stages only; model work has no measurable percentage. */
final class PlanningProgress {
  static boolean finished(String stage){return "draft_ready".equals(stage)||"error".equals(stage)||"blocked".equals(stage)||"awaiting_owner_authorization".equals(stage);}
  static String label(String stage,boolean connected){
    if(!connected)return "Verbindung unterbrochen · vorhandene Anfrage wartet auf Rückmeldung.";
    if("generating".equals(stage))return "ChatGPT erstellt und prüft deinen Entwurf …";
    if("awaiting_context".equals(stage))return "Profil-Ausschlüsse werden abgeglichen …";
    if("awaiting_planning".equals(stage))return "Anfrage angekommen · Erstellung wird vorbereitet …";
    if("awaiting_delivery".equals(stage))return "Anfrage wird übertragen · bitte warten …";
    return "Erstellung läuft · Rückmeldung wird erwartet …";
  }
}
