package de.monstercompanion.app;

import android.content.Context;
import java.io.File;
import java.util.UUID;
import java.math.BigDecimal;
import org.json.*;

/** Durable, signed explicit adult review. No manufacturer requests on Android. */
final class ImportRequestStore {
  final Context context;final File root;
  ImportRequestStore(Context c){this(c,DevicePlanning.enabled(c)?"import-device-requests":"import-requests");}
  ImportRequestStore(Context c,String namespace){context=c;root=new File(c.getFilesDir(),namespace);root.mkdirs();}
  static String weight(String value){
    try {BigDecimal n=new BigDecimal(value.trim().replace(',','.'));
      if(n.signum()<=0||n.compareTo(new BigDecimal("220"))>0||n.multiply(new BigDecimal("2")).stripTrailingZeros().scale()>0)throw new IllegalArgumentException();
      return n.stripTrailingZeros().toPlainString();
    }catch(Exception invalid){throw new IllegalArgumentException("Bitte 0,5 bis 220 kg in 0,5-kg-Schritten eingeben.");}
  }
  JSONArray requests()throws Exception {File f=new File(root,"outbox.json");return f.exists()?new JSONArray(ParentStore.read(f)):new JSONArray();}
  JSONObject claim(JSONObject envelope)throws Exception {return new JSONObject(envelope.getString("payload")).getJSONObject("request");}
  boolean same(JSONObject a,JSONObject b)throws Exception {return a.getString("profile_id").equals(b.getString("profile_id"))&&a.getString("plan_id").equals(b.getString("plan_id"))&&a.getInt("version")==b.getInt("version")&&a.getString("content_hash").equals(b.getString("content_hash"))&&a.getString("constraints_hash").equals(b.getString("constraints_hash"))&&a.optString("configuration_hash").equals(b.optString("configuration_hash"));}
  JSONObject local(JSONObject review)throws Exception {
    JSONArray rows=requests();for(int i=rows.length()-1;i>=0;i--){JSONObject req=claim(rows.getJSONObject(i));if(same(req.getJSONObject("review"),review))return req;}return null;
  }
  JSONObject remote(JSONObject review)throws Exception {
    File f=DevicePlanning.file(context,"import-status.json");if(!f.exists())return null;
    JSONArray rows=new JSONObject(ParentStore.read(f)).getJSONArray("requests");
    for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(review.getString("profile_id").equals(row.optString("profile_id"))&&review.getString("plan_id").equals(row.optString("plan_id"))&&(review.getInt("version")==row.optInt("source_version")||review.getInt("version")==row.optInt("confirmed_version"))){JSONObject src=row.optJSONObject("review");if(src!=null&&(review.getInt("version")==row.optInt("source_version")?!same(src,review):!src.optString("constraints_hash").equals(review.optString("constraints_hash"))))continue;return row;}}return null;
  }
  boolean connected(){try{return Math.abs(System.currentTimeMillis()/1000-new JSONObject(ParentStore.read(DevicePlanning.file(context,"import-status.json"))).getLong("updated_at_epoch"))<45;}catch(Exception e){return false;}}
  JSONObject enqueue(JSONObject review,JSONObject weights,String day,ParentStore parent)throws Exception {
    if(!review.optBoolean("eligible")||!"adult".equals(review.optString("role")))throw new SecurityException("Diese Vorschau kann nicht übernommen werden.");
    JSONObject existing=remote(review),local=local(review);
    if(local!=null&&(existing==null||!"rejected".equals(existing.optString("status"))))throw new IllegalStateException("Die vorhandene Übernahme bitte zuerst abschließen oder prüfen.");
    JSONObject clean=new JSONObject();java.util.Iterator<String> keys=weights.keys();while(keys.hasNext()){String k=keys.next();clean.put(k,weight(weights.getString(k)));}
    java.time.LocalDate date=java.time.LocalDate.parse(day);java.time.LocalDate today=java.time.LocalDate.now(java.time.ZoneId.of("Europe/Berlin"));if(date.isBefore(today)||date.isAfter(today.plusDays(365)))throw new IllegalArgumentException("Bitte ein Datum ab heute wählen.");
    JSONObject req=new JSONObject().put("request_id",UUID.randomUUID().toString()).put("review",new JSONObject(review.toString())).put("weights",clean).put("date",day).put("reviewed",true);
    JSONArray rows=requests();if(rows.length()>=500)throw new IllegalStateException("Bitte bestehende Übernahmen zuerst abgleichen.");
    record(rows,parent.signImport(req));return req;
  }
  void reconcile(JSONObject review,ParentStore parent)throws Exception {
    JSONObject remote=remote(review);if(remote==null)throw new IllegalStateException("Übernahme noch nicht abgeglichen.");
    JSONArray rows=requests();JSONObject original=null;
    for(int i=0;i<rows.length();i++){JSONObject req=claim(rows.getJSONObject(i));if(remote.getString("request_id").equals(req.getString("request_id"))){original=req;break;}}
    if(original==null)throw new IllegalStateException("Ursprüngliche Bestätigung fehlt.");
    JSONObject retry=new JSONObject(original.toString()).put("request_id",UUID.randomUUID().toString()).put("reconcile_of",original.getString("request_id"));
    record(rows,parent.signImport(retry));
  }
  private void record(JSONArray rows,JSONObject authorization)throws Exception{
    rows.put(authorization);ParentStore.write(new File(root,"outbox.json"),rows.toString());
    if(DevicePlanning.enabled(context))DevicePlanning.submit(context,"import",authorization);else export();
  }
  boolean export(){if(DevicePlanning.enabled(context))return true;try{ParentStore.writeIfChanged(new File(context.getExternalFilesDir(null),"import-requests.json"),requests().toString());return true;}catch(Exception error){return false;}}
}
