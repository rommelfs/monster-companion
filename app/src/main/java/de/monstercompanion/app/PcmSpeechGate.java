package de.monstercompanion.app;
/** 16-bit mono PCM gate: DC-corrected energy, no audio storage and no decoder-partial execution. */
final class PcmSpeechGate {
  private final boolean usb;
  long voicedSamples,lastVoiceAt;
  double rms,gain=1;

  PcmSpeechGate(){this(false);}
  PcmSpeechGate(boolean usb){this.usb=usb;}

  void process(byte[] data,int length,long now){
    int count=length/2;
    if(count==0)return;
    double sum=0,squares=0;
    for(int i=0;i<count;i++){
      int sample=(short)((data[2*i]&255)|(data[2*i+1]<<8));
      sum+=sample;
      squares+=(double)sample*sample;
    }
    double mean=sum/count;
    rms=Math.sqrt(Math.max(0,squares/count-mean*mean));
    if(rms>=80){
      voicedSamples+=count;
      lastVoiceAt=now;
      if(usb){
        double target=Math.max(1,Math.min(2,700/rms));
        gain=target<gain?target:gain+.3*(target-gain);
      }
    }else if(!usb||lastVoiceAt==0||now-lastVoiceAt>220){
      java.util.Arrays.fill(data,0,length,(byte)0);
      return;
    }
    // Keep soft consonants inside a BOYA utterance without making silence eligible as speech.
    for(int i=0;i<count;i++){
      int sample=(short)((data[2*i]&255)|(data[2*i+1]<<8));
      int value=(int)Math.max(-32768,Math.min(32767,Math.round((sample-mean)*gain)));
      data[2*i]=(byte)value;
      data[2*i+1]=(byte)(value>>8);
    }
  }
  boolean voiced(){return voicedSamples>=2400;}
  boolean quiet(long now){return quiet(now, 650);}
  boolean quiet(long now, long silenceMs){return lastVoiceAt>0&&now-lastVoiceAt>=silenceMs;}
  void reset(){voicedSamples=0;lastVoiceAt=0;gain=1;}
  static boolean meaningfulPartial(String text){return meaningfulPartial(text,false);}
  static boolean meaningfulPartial(String text,boolean english){String s=CommandParser.normalize(text);return !CommandParser.parse(s,english).action.equals("none")||s.matches((english?"^(weight|load|music|spotify|screen|pause)":"^(gewicht|last|musik|spotify|bildschirm|pause)")+" .{2,100}$");}
}
