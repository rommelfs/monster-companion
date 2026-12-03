package de.monstercompanion.app;
/** 16-bit mono PCM gate: DC-corrected energy, no audio storage and no decoder-partial execution. */
final class PcmSpeechGate {
  long voicedSamples,lastVoiceAt;double rms;
  void process(byte[] data,int length,long now){int count=length/2;if(count==0)return;double sum=0,squares=0;for(int i=0;i<count;i++){int sample=(short)((data[2*i]&255)|(data[2*i+1]<<8));sum+=sample;squares+=(double)sample*sample;}double mean=sum/count;rms=Math.sqrt(Math.max(0,squares/count-mean*mean));
    if(rms<80){java.util.Arrays.fill(data,0,length,(byte)0);return;}
    voicedSamples+=count;lastVoiceAt=now;
    for(int i=0;i<count;i++){int sample=(short)((data[2*i]&255)|(data[2*i+1]<<8));int value=(int)Math.max(-32768,Math.min(32767,Math.round(sample-mean)));data[2*i]=(byte)value;data[2*i+1]=(byte)(value>>8);}
  }
  boolean voiced(){return voicedSamples>=2400;}
  boolean quiet(long now){return lastVoiceAt>0&&now-lastVoiceAt>=650;}
  void reset(){voicedSamples=0;lastVoiceAt=0;}
  static boolean meaningfulPartial(String text){String s=CommandParser.normalize(text);return !CommandParser.parse(s).action.equals("none")||s.matches("^(gewicht|last|musik|spotify|bildschirm|pause) .{2,100}$");}
}
