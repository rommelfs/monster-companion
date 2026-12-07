package de.monstercompanion.app;

/** Finalize the decoder under continuous gym noise; never executes a partial.
 * The resulting FINAL transcript must still pass the normal confidence guards.
 */
final class SpeechEndpoint {
  long start,changedAt;String partial="",action="none";
  private final boolean english;
  SpeechEndpoint(long now){this(now,false);}
  SpeechEndpoint(long now,boolean english){this.english=english;reset(now);}
  void reset(long now){start=now;changedAt=now;partial="";action="none";}
  void partial(String value,long now){if(!value.equals(partial)){partial=value;action=CommandParser.parse(value,english).action;changedAt=now;}}
  boolean incompleteGermanWeight() {
    return action.equals("none") && !english && CommandParser.normalize(partial)
        .matches("^(?:bitte )?(?:gewicht|last|erhohe|senke|reduziere|verringere|stell|stelle|setz|setze)(?: .*)?$");
  }

  boolean finish(long now, boolean finishingWeight) {
    if (finishingWeight && now - changedAt < 1750 && now - start < 12000) return false;
    return finish(now);
  }

  boolean finish(long now){
    // Do not cut a still-growing number or incomplete/negated command short.
    boolean complete=!action.equals("none");
    return now-start>=10000||(complete&&now-changedAt>=1200);
  }
}
