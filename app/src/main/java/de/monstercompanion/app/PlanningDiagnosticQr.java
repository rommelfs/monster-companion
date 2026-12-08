package de.monstercompanion.app;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.net.URLEncoder;
import java.util.EnumMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Offline mail draft for a short, readable subset of the existing diagnostics. */
final class PlanningDiagnosticQr {
  static final String RECIPIENT="companion@rommelfangen.de";
  private static final String SUBJECT="Monster Companion beta diagnostics";
  static final int EVENT_LIMIT=8;

  private PlanningDiagnosticQr() {}

  static String mailto(String report)throws Exception {
    JSONObject details=new JSONObject(report);
    JSONArray events=details.getJSONArray("events");
    int first=Math.max(0,events.length()-EVENT_LIMIT);
    StringBuilder body=new StringBuilder("Problem description: \r\n\r\nMonster Companion ")
        .append(details.getString("app_version")).append(" | Android API ")
        .append(details.getInt("android_api")).append("\r\n")
        .append("Recent planning events (").append(events.length()-first).append('/')
        .append(events.length()).append(", UTC epoch):\r\n");
    for(int i=first;i<events.length();i++){
      JSONObject event=events.getJSONObject(i);
      body.append(event.getLong("utc_epoch")).append(' ')
          .append(event.getString("provider")).append(' ')
          .append(event.getString("stage")).append(' ')
          .append(event.getString("result")).append(' ')
          .append(event.getLong("elapsed_ms")).append("ms\r\n");
    }
    return "mailto:"+RECIPIENT+"?subject="+encode(SUBJECT)+"&body="+encode(body.toString());
  }

  private static String encode(String value)throws Exception {
    return URLEncoder.encode(value,"UTF-8").replace("+","%20");
  }

  static BitMatrix matrix(String report,int side)throws Exception {
    EnumMap<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);
    hints.put(EncodeHintType.ERROR_CORRECTION,ErrorCorrectionLevel.M);
    hints.put(EncodeHintType.MARGIN,4);
    return new QRCodeWriter().encode(mailto(report),BarcodeFormat.QR_CODE,side,side,hints);
  }
}
