package de.monstercompanion.app;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;

/** Observes available inputs without opening them or changing the Bluetooth route. */
final class MicrophoneMonitor {
  private final Context context;
  private final AudioManager audio;
  private final Runnable changed;
  private final AudioDeviceCallback callback =
      new AudioDeviceCallback() {
        @Override
        public void onAudioDevicesAdded(AudioDeviceInfo[] devices) {
          changed.run();
        }

        @Override
        public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) {
          changed.run();
        }
      };

  MicrophoneMonitor(Context context, Runnable changed) {
    this.context = context;
    this.changed = changed;
    audio = context.getSystemService(AudioManager.class);
  }

  void start() {
    audio.registerAudioDeviceCallback(callback, new Handler(Looper.getMainLooper()));
  }

  void close() {
    audio.unregisterAudioDeviceCallback(callback);
  }

  boolean permitted() {
    return context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED;
  }

  AudioDeviceInfo find(int mode) {
    try {
      AudioDeviceInfo[] devices =
          mode == SpeechEngine.INPUT_BLUETOOTH && Build.VERSION.SDK_INT >= 31
              ? audio.getAvailableCommunicationDevices().toArray(new AudioDeviceInfo[0])
              : audio.getDevices(AudioManager.GET_DEVICES_INPUTS);
      for (AudioDeviceInfo d : devices) {
        int t = d.getType();
        if (mode == SpeechEngine.INPUT_USB
            && (t == AudioDeviceInfo.TYPE_USB_DEVICE
                || t == AudioDeviceInfo.TYPE_USB_HEADSET
                || t == AudioDeviceInfo.TYPE_USB_ACCESSORY)) return d;
        if (mode == SpeechEngine.INPUT_BUILTIN && t == AudioDeviceInfo.TYPE_BUILTIN_MIC) return d;
        if (mode == SpeechEngine.INPUT_BLUETOOTH
            && Build.VERSION.SDK_INT >= 31
            && (t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == AudioDeviceInfo.TYPE_BLE_HEADSET))
          return d;
      }
    } catch (SecurityException ignored) {
    }
    return null;
  }

  String describe(int mode) {
    return describe(mode,false);
  }

  String describe(int mode,boolean english) {
    if (!permitted()) return english?"Microphone permission needed · open settings":"Mikrofonfreigabe fehlt · App-Einrichtung öffnen";
    AudioDeviceInfo device = find(mode);
    String source =
        mode == SpeechEngine.INPUT_USB
            ? (english?"USB microphone":"USB-Mikrofon")
            : mode == SpeechEngine.INPUT_BUILTIN ? (english?"Device microphone":"Gerätemikrofon") : (english?"Headset microphone":"Headset-Mikrofon");
    if (device == null) return source + (english?" unavailable · check the connection":" fehlt · Verbindung prüfen");
    String name =
        mode == SpeechEngine.INPUT_USB ? String.valueOf(device.getProductName()).trim() : source;
    if (name.isEmpty()) name = source;
    return name
        + (english?" · connected":" · verbunden")
        + (mode == SpeechEngine.INPUT_BLUETOOTH ? (english?" · music may switch to mono":" · Musik kann auf Mono wechseln") : "");
  }
}
