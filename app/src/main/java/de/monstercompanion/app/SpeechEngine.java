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

  public SpeechEngine(Context c) {
    context = c.getApplicationContext();
  }

  public void prepare(Listener l) {
    worker.execute(
        () -> {
          try {
            l.status("Deutsches Modell wird geladen …");
            copyModel();
            if (closed) return;
            if (model == null)
              model =
                  new Model(
                      new File(context.getFilesDir(), "models/vosk-model-small-de-0.15").getPath());
            ready = true;
            l.status("Spracherkennung bereit");
          } catch (Exception | LinkageError e) {
            l.status("Modellfehler: " + e.getMessage());
          } finally {
            l.done();
          }
        });
  }

  private void copyModel() throws IOException {
    File parent = new File(context.getFilesDir(), "models");
    parent.mkdirs();
    File marker = new File(parent, "ready-de-0.15");
    if (marker.exists()) return;
    try (ZipInputStream zip = new ZipInputStream(context.getAssets().open("model-de.zip"))) {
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

  public void start(int inputMode, Listener l) {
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
            if (model == null) {
              l.status("Deutsches Modell wird geladen …");
              copyModel();
              if (closed || !listening) return;
              model =
                  new Model(
                      new File(context.getFilesDir(), "models/vosk-model-small-de-0.15").getPath());
            }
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
              l.status("Headset-Mikrofon wird verbunden …");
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
            PcmSpeechGate gate=new PcmSpeechGate();SpeechEndpoint endpoint=new SpeechEndpoint(android.os.SystemClock.elapsedRealtime());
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
                l.status(
                    bluetooth
                        ? "Sprich jetzt · AirPods/Headset"
                        : inputMode == INPUT_USB
                            ? "Sprich jetzt · USB-Mikrofon"
                            : "Sprich jetzt · Gerätemikrofon");
              }
              long audioNow=android.os.SystemClock.elapsedRealtime();gate.process(buffer,n,audioNow);
              if (recognizer.acceptWaveForm(buffer, n)) {
                JSONObject segment=new JSONObject(recognizer.getResult());
                if(gate.voiced())deliver(segment,l);recognizer.reset();gate.reset();endpoint.reset(audioNow);previousPartial="";
              } else {
                String t=new JSONObject(recognizer.getPartialResult()).optString("partial");long now=System.nanoTime();endpoint.partial(t,audioNow);
                if(PcmSpeechGate.meaningfulPartial(t)&&!t.equals(previousPartial)&&now-partialAt>=TimeUnit.MILLISECONDS.toNanos(250)){previousPartial=t;partialAt=now;l.partial(t);}
                if(gate.quiet(audioNow)||endpoint.fastWeightEnd(audioNow,gate.lastVoiceAt)||endpoint.finish(audioNow)){JSONObject finalSegment=new JSONObject(recognizer.getFinalResult());if(gate.voiced())deliver(finalSegment,l);recognizer.reset();gate.reset();endpoint.reset(audioNow);previousPartial="";}
              }
            }
            // Manual stop, unplugging and shutdown discard any unfinished utterance.
          } catch (Exception | LinkageError e) {
            failed = true;
            l.status(
                "Spracheingabe: "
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
            else if (!closed && !failed) l.status("Mikrofon ausgeschaltet");
            l.done();
          }
        });
  }

  static void deliver(JSONObject decoded,Listener listener)throws Exception {
    long recognizedAt=android.os.SystemClock.elapsedRealtime();
    String text=decoded.optString("text").trim();if(text.isEmpty()||text.length()>160)return;
    CommandParser.Command command=CommandParser.parse(text);
    if(command.action.equals("none"))return;
    listener.decision("final_received",command);
    if(CommandParser.trainingAction(command.action)){
      org.json.JSONArray words=decoded.optJSONArray("result");boolean confident=words!=null&&words.length()>0;double threshold=command.action.equals("load_on")?.90:.80;
      if(words!=null)for(int i=0;i<words.length();i++)if(words.getJSONObject(i).optDouble("conf",0)<threshold)confident=false;
      if(!confident){listener.decision("rejected_confidence",command);listener.status(CommandFeedback.format(text,"Trainingsbefehl nicht sicher verstanden · keine Aktion"));return;}
    }
    listener.decision("accepted_final",command);listener.result(text,recognizedAt);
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
