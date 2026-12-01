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

/** Local, bounded capture. No audio files, networking or continuous listening. */
public final class SpeechEngine {
  public interface Listener {
    void status(String s);

    void partial(String s);

    void result(String s);

    void done();
  }

  private final Context context;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private volatile boolean listening, closed;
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
            l.status("Bereit · Tippe auf Mikrofon");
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
    return listening;
  }

  public void stop() {
    listening = false;
  }

  public void start(boolean bluetooth, Listener l) {
    if (listening || closed) return;
    listening = true;
    worker.execute(
        () -> {
          AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
          int previousMode = audio.getMode();
          boolean communicationChanged = false;
          Recognizer recognizer = null;
          AudioRecord record = null;
          String finalText = "";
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
              Thread.sleep(700);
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
              AudioDeviceInfo builtin = null, usb = null;
              for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_MIC) builtin = d;
                if (d.getType() == AudioDeviceInfo.TYPE_USB_DEVICE
                    || d.getType() == AudioDeviceInfo.TYPE_USB_HEADSET) usb = d;
              }
              preferred = usb != null ? usb : builtin;
              if (preferred == null || !record.setPreferredDevice(preferred))
                throw new IOException("Geräte-/USB-Mikrofon nicht verfügbar");
            }
            recognizer = new Recognizer(model, 16000f);
            record.startRecording();
            if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
              throw new IOException("Aufnahme konnte nicht gestartet werden");
            l.status(bluetooth ? "Sprich jetzt · Headset-Mikrofon" : "Sprich jetzt · Gerät/USB");
            byte[] buffer = new byte[4096];
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
            while (listening && !closed && System.nanoTime() < end) {
              int n = record.read(buffer, 0, buffer.length);
              if (n < 0) throw new IOException("Audioeingabe unterbrochen (" + n + ")");
              if (n == 0) continue;
              if (recognizer.acceptWaveForm(buffer, n)) {
                String t = new JSONObject(recognizer.getResult()).optString("text");
                if (!t.trim().isEmpty()) {
                  finalText = t;
                  break;
                }
              } else {
                String t = new JSONObject(recognizer.getPartialResult()).optString("partial");
                if (!t.isEmpty()) l.partial(t);
              }
            }
            if (finalText.isEmpty())
              finalText = new JSONObject(recognizer.getFinalResult()).optString("text");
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
            if (!closed && !finalText.trim().isEmpty()) l.result(finalText);
            else if (!closed && !failed) l.status("Keine Sprache erkannt · erneut versuchen");
            l.done();
          }
        });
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
