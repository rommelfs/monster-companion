package de.monstercompanion.app;

import ai.moonshine.voice.JNI;
import ai.moonshine.voice.TranscriberOption;
import ai.moonshine.voice.Transcript;
import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class MoonshineSpeech implements AutoCloseable {
  private static final int RATE = 16000;
  private static final int UPDATE_SAMPLES = RATE / 2;
  private final int handle;
  private int stream = -1;
  private int pending;
  private String partial = "";

  MoonshineSpeech(Context context) throws IOException {
    File directory = modelDirectory(context);
    JNI.ensureLibraryLoaded();
    handle = checked(JNI.moonshineLoadTranscriberFromFiles(directory.getPath(),
        JNI.MOONSHINE_MODEL_ARCH_SMALL_STREAMING, new TranscriberOption[0]));
  }

  private static int checked(int result) throws IOException {
    if (result < 0) throw new IOException("Moonshine: " + JNI.moonshineErrorToString(result));
    return result;
  }

  String feed(byte[] pcm, int length) throws IOException {
    if (stream < 0) {
      stream = checked(JNI.moonshineCreateStream(handle, 0));
      checked(JNI.moonshineStartStream(handle, stream));
    }
    float[] samples = new float[length / 2];
    for (int i = 0; i < samples.length; i++) {
      samples[i] = (short) ((pcm[2 * i] & 255) | (pcm[2 * i + 1] << 8)) / 32768f;
    }
    checked(JNI.moonshineAddAudioToStream(handle, stream, samples, RATE, 0));
    pending += samples.length;
    if (pending >= UPDATE_SAMPLES) {
      partial = text(0);
      pending %= UPDATE_SAMPLES;
    }
    return partial;
  }

  String finish() throws IOException {
    if (stream < 0) return "";
    try {
      checked(JNI.moonshineStopStream(handle, stream));
      return text(JNI.MOONSHINE_FLAG_FORCE_UPDATE);
    } finally {
      reset();
    }
  }

  private String text(int flags) throws IOException {
    Transcript result = JNI.moonshineTranscribeStream(handle, stream, flags);
    if (result == null) throw new IOException("Moonshine hat kein Transkript geliefert");
    return result.text().trim();
  }

  void reset() {
    if (stream >= 0) JNI.moonshineFreeStream(handle, stream);
    stream = -1;
    pending = 0;
    partial = "";
  }

  @Override public void close() {
    reset();
    JNI.moonshineFreeTranscriber(handle);
  }

  private static File modelDirectory(Context context) throws IOException {
    File directory = new File(context.getFilesDir(), "models/moonshine-de-26_08_24");
    File ready = new File(directory, ".ready");
    if (ready.isFile()) return directory;
    if (!directory.mkdirs() && !directory.isDirectory()) throw new IOException("Modellordner fehlt");
    try (ZipInputStream archive = new ZipInputStream(context.getAssets().open("moonshine-de.zip"))) {
      byte[] buffer = new byte[32768];
      for (ZipEntry entry; (entry = archive.getNextEntry()) != null;) {
        if (entry.isDirectory() || !entry.getName().matches("[a-z_]+(?:\\.(?:model|weights))?\\.(?:ort|json|bin)"))
          throw new IOException("Ungültige Moonshine-Modelldatei");
        try (FileOutputStream out = new FileOutputStream(new File(directory, entry.getName()))) {
          for (int n; (n = archive.read(buffer)) != -1;) out.write(buffer, 0, n);
        }
      }
    }
    ready.createNewFile();
    return directory;
  }
}
