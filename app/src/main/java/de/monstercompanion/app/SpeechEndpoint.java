package de.monstercompanion.app;

/** Finalize the decoder under continuous gym noise; never executes a partial.
 * The resulting FINAL transcript must still pass the normal confidence guards.
 */
final class SpeechEndpoint {
  long start,changedAt;String partial="";
  SpeechEndpoint(long now){reset(now);}
  void reset(long now){start=now;changedAt=now;partial="";}
  void partial(String value,long now){if(!value.equals(partial)){partial=value;changedAt=now;}}
  boolean finish(long now){
    // Do not cut a still-growing number or incomplete/negated command short.
    boolean complete=!CommandParser.parse(partial).action.equals("none");
    return now-start>=10000||(complete&&now-changedAt>=1200);
  }
}
