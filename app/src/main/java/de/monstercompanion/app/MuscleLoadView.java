package de.monstercompanion.app;

import android.content.Context;
import android.graphics.*;
import android.util.Xml;
import android.view.View;
import android.view.MotionEvent;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import org.xmlpull.v1.XmlPullParser;

/** Original Speediance textures/regions read from its installed APK; never bundled or uploaded. */
final class MuscleLoadView extends View {
  interface Assets {InputStream open(String name)throws IOException;}
  static final String PREFIX="flutter_assets/packages/speediance_health_satellite/assets/muscle_load/muscle_man_v2/";
  static final class Region {final int code;final Path path;Region(int c,Path p){code=c;path=p;}}
  static final class Figure {Bitmap[] images=new Bitmap[4];ArrayList<Region> regions=new ArrayList<>();}
  static final class Library {
    final Figure[] figures={new Figure(),new Figure()};
    static Library load(Assets assets)throws Exception {
      Library lib=new Library();String[] sides={"front","back"},colors={"base","green","yellow","red"};
      for(int side=0;side<2;side++){
        Figure f=lib.figures[side];
        for(int i=0;i<4;i++)try(InputStream input=assets.open(PREFIX+sides[side]+"_"+colors[i]+".webp")){
          f.images[i]=BitmapFactory.decodeStream(input);if(f.images[i]==null||f.images[i].getWidth()>2048||f.images[i].getHeight()>4096)throw new IOException("Unsupported muscle texture");
          if(i>0&&(f.images[i].getWidth()!=f.images[0].getWidth()||f.images[i].getHeight()!=f.images[0].getHeight()))throw new IOException("Texture sizes disagree");
        }
        try(InputStream input=assets.open(PREFIX+sides[side]+"_paths.svg")){
          byte[] bytes=read(input);XmlPullParser parser=Xml.newPullParser();parser.setInput(new ByteArrayInputStream(bytes),"UTF-8");int code=0;
          for(int event=parser.getEventType();event!=XmlPullParser.END_DOCUMENT;event=parser.next()){
            if(event==XmlPullParser.DOCDECL)throw new IOException("Unsupported declaration");
            if(event==XmlPullParser.START_TAG){
              if(parser.getName().equals("svg")&&!"0 0 275 698".equals(parser.getAttributeValue(null,"viewBox")))throw new IOException("Unsupported figure coordinates");
              if(parser.getName().equals("g")){String raw=parser.getAttributeValue(null,"data-muscle-codes");code=raw==null?0:Integer.parseInt(raw);if(code<0||code>64)throw new IOException("Invalid muscle code");}
              if(parser.getName().equals("path")){if(code==0)throw new IOException("Region without muscle code");Path region=path(parser.getAttributeValue(null,"d"));translate(region,parser.getAttributeValue(null,"transform"));f.regions.add(new Region(code,region));}
            }else if(event==XmlPullParser.END_TAG&&parser.getName().equals("g"))code=0;
          }
        }
        if(f.regions.isEmpty()||f.regions.size()>100)throw new IOException("Unsupported muscle regions");
      }
      return lib;
    }
  }
  static byte[] read(InputStream input)throws IOException {
    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[8192];int count;
    while((count=input.read(buffer))!=-1){if(out.size()+count>262144)throw new IOException("Muscle asset exceeds limit");out.write(buffer,0,count);}return out.toByteArray();
  }
  static void translate(Path path,String value)throws IOException {
    if(value==null||value.trim().isEmpty())return;
    Matcher m=Pattern.compile("translate\\(\\s*([-+0-9.eE]+)[,\\s]+([-+0-9.eE]+)\\s*\\)").matcher(value);
    if(!m.matches())throw new IOException("Unsupported region transform");
    try{float x=Float.parseFloat(m.group(1)),y=Float.parseFloat(m.group(2));if(!Float.isFinite(x)||!Float.isFinite(y)||Math.abs(x)>100000||Math.abs(y)>100000)throw new NumberFormatException();path.offset(x,y);}catch(NumberFormatException e){throw new IOException("Invalid region transform");}
  }
  /** Restricted to the verified absolute M/L/Q/Z command set, fails closed on other SVG syntax. */
  static Path path(String d)throws IOException {
    if(d==null||d.length()>100000)throw new IOException("Invalid region path");
    Matcher matcher=Pattern.compile("[MLQZ]|[-+]?(?:[0-9]*\\.[0-9]+|[0-9]+\\.?)(?:[eE][-+]?[0-9]+)?").matcher(d);
    ArrayList<String> tokens=new ArrayList<>();int end=0;
    while(matcher.find()){if(!d.substring(end,matcher.start()).replace(",","").trim().isEmpty())throw new IOException("Unsupported SVG command");tokens.add(matcher.group());end=matcher.end();}
    if(!d.substring(end).replace(",","").trim().isEmpty()||tokens.size()>20000)throw new IOException("Invalid region tokens");
    Path result=new Path();char command=0;int index=0;
    while(index<tokens.size()){
      String token=tokens.get(index);if(token.length()==1&&"MLQZ".contains(token)){command=token.charAt(0);index++;}
      if(command=='Z'){result.close();command=0;continue;}
      int count=command=='Q'?4:(command=='M'||command=='L'?2:0);
      if(count==0||index+count>tokens.size())throw new IOException("Incomplete region command");
      float[] n=new float[count];for(int i=0;i<count;i++){try{n[i]=Float.parseFloat(tokens.get(index++));}catch(NumberFormatException e){throw new IOException("Invalid path number");}if(!Float.isFinite(n[i])||Math.abs(n[i])>100000)throw new IOException("Invalid path coordinate");}
      if(command=='M'){result.moveTo(n[0],n[1]);command='L';}else if(command=='L')result.lineTo(n[0],n[1]);else result.quadTo(n[0],n[1],n[2],n[3]);
    }
    return result;
  }
  interface SelectionListener {void onMuscle(int code);}
  SelectionListener selectionListener;Set<Integer> selected=Collections.emptySet(),blocked=Collections.emptySet(),available=Collections.emptySet();
  float downX,downY;boolean dragging;
  void selection(Set<Integer> chosen,Set<Integer> excluded,Set<Integer> allowed,SelectionListener listener){selected=chosen;blocked=excluded;available=allowed;selectionListener=listener;setClickable(true);invalidate();}
  float figureScale(){return Math.min((getWidth()-NativeFlow.dp(getContext(),16))/550f,getHeight()/698f);}
  int muscleAt(float x,float y){
    if(library==null)return 0;float scale=figureScale(),gap=NativeFlow.dp(getContext(),16);if(scale<=0)return 0;
    float left=(getWidth()-(550*scale+gap))/2,top=(getHeight()-698*scale)/2;
    for(int side=0;side<2;side++){float rx=(x-left-side*(275*scale+gap))/scale,ry=(y-top)/scale;if(rx<0||rx>=275||ry<0||ry>=698)continue;
      for(Region part:library.figures[side].regions){android.graphics.Region hit=new android.graphics.Region();hit.setPath(part.path,new android.graphics.Region(0,0,275,698));if(hit.contains((int)rx,(int)ry))return part.code;}
    }return 0;
  }
  @Override public boolean onTouchEvent(MotionEvent event){
    if(selectionListener==null)return super.onTouchEvent(event);
    if(event.getActionMasked()==MotionEvent.ACTION_DOWN){downX=event.getX();downY=event.getY();dragging=false;return true;}
    if(event.getActionMasked()==MotionEvent.ACTION_MOVE){if(Math.hypot(event.getX()-downX,event.getY()-downY)>android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop())dragging=true;return true;}
    if(event.getActionMasked()==MotionEvent.ACTION_UP){if(!dragging){int code=muscleAt(event.getX(),event.getY());if(code>0&&available.contains(code))selectionListener.onMuscle(code);performClick();}return true;}
    return true;
  }
  @Override public boolean performClick(){return super.performClick();}
  Library library;final HashMap<Integer,Integer> statuses=new HashMap<>();final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  MuscleLoadView(Context c){super(c);setContentDescription("Speediance-Muskelgrafik, Vorder- und Rückseite. Messzeitpunkt unbekannt.");
    try{android.content.res.AssetManager assets=c.createPackageContext("com.speediance.faraday",0).getAssets();library=Library.load(assets::open);}catch(Exception unavailable){library=null;}
  }
  void update(JSONObject value){statuses.clear();JSONArray rows=value==null?null:value.optJSONArray("muscles");if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null)statuses.put(row.optInt("muscle_config_id"),row.optInt("raw_status",0));}invalidate();}
  @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);
    if(library==null){paint.setColor(NativeFlow.MUTED);paint.setTextSize(NativeFlow.dp(getContext(),12));canvas.drawText("Originalgrafik am Gerät laden",NativeFlow.dp(getContext(),8),getHeight()/2f,paint);return;}
    float gap=NativeFlow.dp(getContext(),16),scale=Math.min((getWidth()-gap)/550f,getHeight()/698f);
    float left=(getWidth()-(550*scale+gap))/2,top=(getHeight()-698*scale)/2;
    for(int side=0;side<2;side++){
      Figure f=library.figures[side];int saved=canvas.save();canvas.translate(left+side*(275*scale+gap),top);canvas.scale(scale,scale);RectF target=new RectF(0,0,275,698);
      canvas.drawBitmap(f.images[0],null,target,paint);
      for(Region region:f.regions){Integer raw=statuses.get(region.code);int color=raw==null?0:raw==3?1:raw==4?2:raw==5?3:0;if(color==0)continue;int clip=canvas.save();canvas.clipPath(region.path);canvas.drawBitmap(f.images[color],null,target,paint);canvas.restoreToCount(clip);}
      if(selectionListener!=null)for(Region region:f.regions){
        if(blocked.contains(region.code)){paint.setColor(0x99202127);paint.setStyle(Paint.Style.FILL);canvas.drawPath(region.path,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.2f/scale);paint.setColor(0xff777782);canvas.drawPath(region.path,paint);}
        else if(selected.contains(region.code)){paint.setStyle(Paint.Style.FILL);paint.setColor(0x486fdacb);canvas.drawPath(region.path,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.2f/scale);paint.setColor(0xfff4f3fc);canvas.drawPath(region.path,paint);}
        paint.setStyle(Paint.Style.FILL);
      }
      canvas.restoreToCount(saved);
    }
  }
}
