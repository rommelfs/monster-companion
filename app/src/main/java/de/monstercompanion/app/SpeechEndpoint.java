package de.monstercompanion.app;

/** Finalize the decoder under continuous gym noise; never executes a partial.
 * The resulting FINAL transcript must still pass the normal confidence guards.
 */
final class SpeechEndpoint {
  long start,changedAt;String partial="",action="none";
  SpeechEndpoint(long now){reset(now);}
  void reset(long now){start=now;changedAt=now;partial="";action="none";}
  void partial(String value,long now){if(!value.equals(partial)){partial=value;action=CommandParser.parse(value).action;changedAt=now;}}
  boolean fastWeightEnd(long now,long lastVoiceAt){
    // Only an explicit absolute weight with its complete kg unit. The FINAL
    // decoder result, confidence checks and load-OFF guards still decide.
    return lastVoiceAt>0&&now-lastVoiceAt>=180&&now-changedAt>=64&&action.equals("weight_set");
  }
  boolean finish(long now){
    // Do not cut a still-growing number or incomplete/negated command short.
    boolean complete=!action.equals("none");
    return now-start>=10000||(complete&&now-changedAt>=1200);
  }
}
