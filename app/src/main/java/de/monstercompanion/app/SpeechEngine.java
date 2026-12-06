package de.monstercompanion.app;

import android.content.Context;
import android.media.*;
import android.os.Build;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/** Continuous local recognition. Audio stays in RAM; one final segment per command. */
public final class SpeechEngine {
  public static final int INPUT_USB = 0;
  public static final int INPUT_BUILTIN = 1;
  public static final int INPUT_BLUETOOTH = 2;

  public interface Listener {
    void status(String s);

    void partial(String s);

    void result(String s);

    default void result(String s,long recognizedAt){result(s);}

    void done();

    default void decision(String stage,CommandParser.Command command) {}
  }

  private final Context context;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private volatile boolean listening, running, closed, ready;
  private volatile String cancellation;
  private volatile AudioRecord recorder;
  private Model model;
  private boolean modelEnglish;

  public SpeechEngine(Context c) {
    context = c.getApplicationContext();
  }

  public void prepare(Listener l) {
    prepare(false,l);
  }

  void prepare(boolean english,Listener l) {
    ready=false;
    worker.execute(
        () -> {
          try {
            loadModel(english,l);
            if(!closed)l.status(english?"Voice recognition ready":"Spracherkennung bereit");
          } catch (Exception | LinkageError e) {
            l.status((english?"Speech model unavailable: ":"Modellfehler: ") + e.getMessage());
          } finally {
            l.done();
          }
        });
  }

  private void loadModel(boolean english,Listener listener)throws IOException{
    if(closed)return;
    if(model!=null&&modelEnglish==english){ready=true;return;}
    ready=false;
    listener.status(english?"Loading English voice recognition …":"Deutsches Sprachmodell wird geladen …");
    if(model!=null){model.close();model=null;}
    File directory=copyModel(english);
    if(closed)return;
    model=new Model(directory.getPath());
    modelEnglish=english;
    ready=true;
  }

  private File copyModel(boolean english) throws IOException {
    File parent = new File(context.getFilesDir(), "models");
    parent.mkdirs();
    String locale=english?"en":"de";
    File modelDirectory=new File(parent,english?"vosk-model-small-en-us-0.15":"vosk-model-small-de-0.15");
    File marker = new File(parent, "ready-"+locale+"-0.15");
    if (marker.exists()&&modelDirectory.isDirectory()) return modelDirectory;
    try (ZipInputStream zip = new ZipInputStream(context.getAssets().open("model-"+locale+".zip"))) {
      ZipEntry e;
      byte[] buffer = new byte[32768];
      while ((e = zip.getNextEntry()) != null) {
        File f = new File(parent, e.getName());
        if (!f.getCanonicalPath().startsWith(parent.getCanonicalPath() + File.separator))
          throw new IOException("Ungültiger Modellpfad");
        if (e.isDirectory()) {
          f.mkdirs();
          continue;
        }
        f.getParentFile().mkdirs();
        try (OutputStream out = new FileOutputStream(f)) {
          int n;
          while ((n = zip.read(buffer)) != -1) out.write(buffer, 0, n);
        }
      }
    }
    marker.createNewFile();
    return modelDirectory;
  }

  public boolean isListening() {
    return running;
  }

  public boolean isReady() {
    return ready;
  }

  public void cancel(String reason) {
    cancellation = reason;
    listening = false;
  }

  public void stop() {
    listening = false;
  }

  void start(int inputMode,boolean english,Listener l) {
    if (running || closed) return;
    cancellation = null;
    running = true;
    listening = true;
    worker.execute(
        () -> {
          boolean bluetooth = inputMode == INPUT_BLUETOOTH;
          AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
          int previousMode = audio.getMode();
          boolean communicationChanged = false;
          Recognizer recognizer = null;
          AudioRecord record = null;
          boolean failed = false;
          try {
            loadModel(english,l);
            if (!listening || closed) return;
            AudioDeviceInfo preferred = null;
            if (bluetooth) {
              if (Build.VERSION.SDK_INT < 31)
                throw new IOException("Bluetooth-Mikrofon benötigt Android 12+");
              for (AudioDeviceInfo d : audio.getAvailableCommunicationDevices())
                if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                    || d.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                  preferred = d;
                  break;
                }
              if (preferred == null) throw new IOException("Kein Headset-Mikrofon verfügbar");
              audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
              communicationChanged = true;
              if (!audio.setCommunicationDevice(preferred))
                throw new IOException("Headset-Audioroute nicht verfügbar");
              l.status(english?"Connecting headset microphone …":"Headset-Mikrofon wird verbunden …");
              long routeDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
              boolean routed = false;
              while (listening && !closed && System.nanoTime() < routeDeadline) {
                AudioDeviceInfo actual = audio.getCommunicationDevice();
                if (actual != null && actual.getType() == preferred.getType()) {
                  routed = true;
                  break;
                }
                Thread.sleep(100);
              }
              if (!listening || closed) return;
              if (!routed)
                throw new IOException("Headset-Mikrofon verbindet nicht · erneut versuchen");
            }
            if (!bluetooth) {
              for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                if (inputMode == INPUT_USB
                    && (d.getType() == AudioDeviceInfo.TYPE_USB_DEVICE
                        || d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET
                        || d.getType() == AudioDeviceInfo.TYPE_USB_ACCESSORY)) preferred = d;
                if (inputMode == INPUT_BUILTIN && d.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC)
                  preferred = d;
              }
              if (preferred == null)
                throw new IOException(
                    inputMode == INPUT_USB
                        ? "USB-Mikrofon nicht erkannt · Empfänger prüfen"
                        : "Gerätemikrofon nicht verfügbar");
            }
            int min =
                AudioRecord.getMinBufferSize(
                    16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) throw new IOException("16-kHz-Aufnahme nicht verfügbar");
            record =
                new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min * 2, 8192));
            recorder = record;
            if (record.getState() != AudioRecord.STATE_INITIALIZED)
              throw new IOException("Mikrofon konnte nicht geöffnet werden");
            if (!bluetooth) {
              if (!record.setPreferredDevice(preferred))
                throw new IOException("Ausgewähltes Mikrofon nicht verfügbar");
            }
            recognizer = new Recognizer(model, 16000f);
            recognizer.setWords(true);
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
              throw new IOException("Aufnahme konnte nicht gestartet werden");
            byte[] buffer = new byte[2048];

            boolean inputChecked = false;
            PcmSpeechGate gate=new PcmSpeechGate(inputMode==INPUT_USB);SpeechEndpoint endpoint=new SpeechEndpoint(android.os.SystemClock.elapsedRealtime(),english);
            String previousPartial = "";
            long partialAt = 0;
            while (listening && !closed) {
              int n = record.read(buffer, 0, buffer.length, AudioRecord.READ_NON_BLOCKING);
              if (n < 0) throw new IOException("Audioeingabe unterbrochen (" + n + ")");
              if (n == 0) { Thread.sleep(10); continue; }
              // Validate every buffer: disconnects must never silently select another input.
              AudioDeviceInfo actual = record.getRoutedDevice();
              if (bluetooth
                  && (actual == null
                      || (actual.getType() != AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                          && actual.getType() != AudioDeviceInfo.TYPE_BLE_HEADSET)))
                throw new IOException("Audioaufnahme nutzt nicht das Headset · erneut versuchen");
              if (!bluetooth && (actual == null || actual.getId() != preferred.getId()))
                throw new IOException("Audioaufnahme nutzt nicht das ausgewählte Mikrofon");
              if (!inputChecked) {
                inputChecked = true;
                String inputName=bluetooth?"AirPods / headset":inputMode==INPUT_USB
                    ?(english?"USB microphone":"USB-Mikrofon"):(english?"Device microphone":"Gerätemikrofon");
                l.status((english?"Listening · ":"Sprich jetzt · ")+inputName);
              }
              long audioNow=android.os.SystemClock.elapsedRealtime();gate.process(buffer,n,audioNow);
              if (recognizer.acceptWaveForm(buffer, n)) {
                JSONObject segment=new JSONObject(recognizer.getResult());
                if(gate.voiced()&&listening&&!closed)deliver(segment,l,english);recognizer.reset();gate.reset();endpoint.reset(audioNow);previousPartial="";
              } else {
                String t=new JSONObject(recognizer.getPartialResult()).optString("partial");long now=System.nanoTime();endpoint.partial(t,audioNow);
                if(PcmSpeechGate.meaningfulPartial(t,english)&&!t.equals(previousPartial)&&now-partialAt>=TimeUnit.MILLISECONDS.toNanos(250)){previousPartial=t;partialAt=now;l.partial(t);}
                if(gate.quiet(audioNow)||endpoint.finish(audioNow)){JSONObject finalSegment=new JSONObject(recognizer.getFinalResult());if(gate.voiced()&&listening&&!closed)deliver(finalSegment,l,english);recognizer.reset();gate.reset();endpoint.reset(audioNow);previousPartial="";}
              }
            }
            // Manual stop, unplugging and shutdown discard any unfinished utterance.
          } catch (Exception | LinkageError e) {
            failed = true;
            l.status(
                (english?"Voice input: ":"Spracheingabe: ")
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
          } finally {
            listening = false;
            recorder = null;
            if (record != null) {
              try {
                record.stop();
              } catch (Exception ignored) {
              }
              record.release();
            }
            if (recognizer != null) recognizer.close();
            if (communicationChanged) {
              try {
                audio.clearCommunicationDevice();
                audio.setMode(previousMode);
              } catch (Exception ignored) {
              }
            }
            running = false;
            if (!closed && cancellation != null) l.status(cancellation);
            else if (!closed && !failed) l.status(english?"Microphone off":"Mikrofon ausgeschaltet");
            l.done();
          }
        });
  }

  static void deliver(JSONObject decoded,Listener listener)throws Exception {
    deliver(decoded,listener,false);
  }

  static void deliver(JSONObject decoded,Listener listener,boolean english)throws Exception {
    long recognizedAt=android.os.SystemClock.elapsedRealtime();
    String text=decoded.optString("text").trim();if(text.isEmpty()||text.length()>160)return;
    CommandParser.Command command=CommandParser.parse(text,english);
    if(command.action.equals("none")){
      String normalized=CommandParser.normalize(text);
      if(normalized.matches(english?"^(?:set )?(?:weight|load) to .{2,100}$":"^(?:gewicht|last) (?:auf|um|ziffern) .{2,100}$"))
        listener.status(CommandFeedback.format(text,english?"Weight command unclear · please repeat":"Gewichtsansage unklar · bitte wiederholen"));
      return;
    }
    listener.decision("final_received",command);
    if(CommandParser.trainingAction(command.action)&&!confidentTraining(decoded,text,command.action,english)){
      listener.decision("rejected_confidence",command);listener.status(CommandFeedback.format(text,english?"Training command unclear · no action":"Trainingsbefehl nicht sicher verstanden · keine Aktion"));return;
    }
    listener.decision("accepted_final",command);listener.result(text,recognizedAt);
  }
  /** Tolerate function words, never guess a number. Require aligned final word scores. */
  static boolean confidentWeight(JSONObject decoded,String text)throws Exception {
    return confidentTraining(decoded,text,"weight_set",false);
  }
  private static boolean confidentTraining(JSONObject decoded,String text,String action,boolean english)throws Exception {
    String[] tokens=CommandParser.normalize(text).split(" ");
    org.json.JSONArray words=decoded.optJSONArray("result");
    if(words==null||words.length()!=tokens.length)return false;
    boolean weight=CommandParser.weightChange(action);
    double threshold=action.equals("load_on")?.90:.80;
    boolean explicitOff=action.equals("load_off")&&java.util.Arrays.stream(tokens)
        .anyMatch(token->token.matches("abschalten|ausschalten|deaktivieren"));
    double sum=0;
    for(int i=0;i<tokens.length;i++){
      JSONObject word=words.getJSONObject(i);
      if(!CommandParser.normalize(word.optString("word")).equals(tokens[i]))return false;
      double score=word.optDouble("conf",-1);
      if(Double.isNaN(score)||Double.isInfinite(score)||score<0||score>1)return false;
      // All numbers, units, verbs and direction words retain the previous .80 floor.
      // Only a closed set of semantically optional/function words gets .50.
      boolean function=tokens[i].matches(english?"please|the|now":"bitte|mal|doch|eben|kurz|jetzt|die|das|den|der")
          ||(weight&&tokens[i].equals("auf"));
      double floor=function?.50:threshold;
      if(action.equals("load_on")&&tokens[i].matches("schalt|schalte|mach|mache"))floor=.80;
      if(explicitOff){
        if(tokens[i].matches("gewicht|last"))floor=.65;
        if(tokens[i].matches("abschalten|ausschalten|deaktivieren"))floor=.90;
      }
      if(score<floor)return false;
      sum+=score;
    }
    return !weight||sum/tokens.length>=.80;
  }
  public void close() {
    closed = true;
    listening = false;
    worker.execute(
        () -> {
          if (model != null) {
            model.close();
            model = null;
          }
        });
    worker.shutdown();
  }
}
