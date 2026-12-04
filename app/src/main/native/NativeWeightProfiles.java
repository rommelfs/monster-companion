package de.monstercompanion.nativebridge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Already signature-verified family candidates; never a cached active identity. */
public final class NativeWeightProfiles {
  public static final class Entry {
    public final long user;public final int region;public final String id;
    Entry(long user,int region,String id){this.user=user;this.region=region;this.id=id;}
  }
  private final List<Entry> rows=new ArrayList<>();
  public NativeWeightProfiles(String encoded){
    if(encoded==null||encoded.length()>1800)throw new IllegalArgumentException("profile_candidates_invalid");
    String[] entries=encoded.split(",",-1);if(entries.length<1||entries.length>16)throw new IllegalArgumentException("profile_candidates_invalid");
    Set<String> ids=new HashSet<>(),keys=new HashSet<>();
    for(String entry:entries){
      String[] p=entry.split(":",-1);
      if(p.length!=3||!p[0].matches("[1-9][0-9]{0,8}")||!p[1].matches("[1-9][0-9]{0,17}")||
          !p[2].matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))throw new IllegalArgumentException("profile_candidates_invalid");
      int region=Integer.parseInt(p[0]);long user=Long.parseLong(p[1]);
      if(!ids.add(p[2])||!keys.add(region+":"+user))throw new IllegalArgumentException("profile_candidates_ambiguous");
      rows.add(new Entry(user,region,p[2]));
    }
  }
  public Entry resolve(long user,int region){
    for(Entry entry:rows)if(entry.user==user&&entry.region==region)return entry;
    throw new IllegalArgumentException("profile_not_authorized");
  }
}
