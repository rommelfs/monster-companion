package de.monstercompanion.app;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** App-side set/update contract. The production Speediance binding is unavailable.
 * The only executable backend is final, in-memory and incapable of device I/O.
 */
final class ManufacturerWeightTransaction {
  static final String BUILD="233d8d31dee7fc475dd0c449eeec84ca5d3ae43b94f08565f6a87d0c84e453d8";
  enum Status { BLOCKED, UNAVAILABLE, REJECTED, UNCONFIRMED, SIMULATED_APP_CONFIGURATION_VERIFIED }
  enum Origin { WHEEL, MANUFACTURER_CONFIGURATION }
  interface Clock { long now(); }
  static final class Result {
    final Status status; final String message; final boolean applyAttempted;
    Result(Status s,String m,boolean a){status=s;message=m;applyAttempted=a;}
    // No simulation result can become a production success/activation permit.
    boolean authorizesDeviceControl(){return false;}
  }
  static Result production(){
    if(WeightControlSafety.blocked("weight_set"))return new Result(Status.BLOCKED,WeightControlSafety.message(),false);
    return new Result(Status.UNAVAILABLE,"Gewichts-Setzweg noch nicht angebunden · keine Änderung",false);
  }
  static final class Binding {
    final String build,boot,profile,owner,mode,unit,side;
    final int pid,region; final long user;
    Binding(String b,String ab,int p,String id,int r,long u,String o,String m,String un,String s){
      build=b;boot=ab;pid=p;profile=id;region=r;user=u;owner=o;mode=m;unit=un;side=s;
    }
    boolean same(Binding b){return b!=null&&pid==b.pid&&region==b.region&&user==b.user&&
      Objects.equals(build,b.build)&&Objects.equals(boot,b.boot)&&Objects.equals(profile,b.profile)&&
      Objects.equals(owner,b.owner)&&Objects.equals(mode,b.mode)&&Objects.equals(unit,b.unit)&&Objects.equals(side,b.side);}
    boolean supported(){return BUILD.equals(build)&&pid>0&&region>0&&user>0&&present(boot)&&present(profile)&&present(owner)&&
      "free".equals(mode)&&"kg".equals(unit)&&"both".equals(side);}
  }
  static final class Request {
    final String id; final Binding binding; final BigDecimal target; final long deadline;
    Request(String i,Binding b,BigDecimal t,long d){id=i;binding=b;target=t;deadline=d;}
  }
  static final class Configuration {
    final Binding binding; final Origin origin; final BigDecimal weight,min,max,step;
    final boolean loadOff; final long readAt,revision;
    Configuration(Binding b,Origin o,BigDecimal w,BigDecimal lo,BigDecimal hi,BigDecimal st,boolean off,long at,long rev){
      binding=b;origin=o;weight=w;min=lo;max=hi;step=st;loadOff=off;readAt=at;revision=rev;
    }
  }
  private static boolean present(String s){return s!=null&&!s.trim().isEmpty();}
  private static void require(boolean value,String reason){if(!value)throw new IllegalArgumentException(reason);}
  private static void live(Request r,Clock clock){require(clock.now()>=0&&clock.now()<r.deadline,"deadline_expired");}
  private static void fresh(long at,long now){require(at>=0&&at<=now&&now-at<=1500,"stale_or_future_observation");}
  private static boolean equal(BigDecimal a,BigDecimal b){return a!=null&&b!=null&&a.compareTo(b)==0;}
  private static void context(Request r,Configuration c,Clock clock){
    require(c!=null&&r.binding.same(c.binding),"configuration_context_changed");
    require(c.origin==Origin.MANUFACTURER_CONFIGURATION,"wheel_is_not_configuration");
    require(c.loadOff,"load_off_not_proven");
    require(c.revision>=0,"configuration_revision_missing");
    fresh(c.readAt,clock.now());
  }
  private static void grid(Request r,Configuration c){
    require(r.target!=null&&c.weight!=null&&c.min!=null&&c.max!=null&&c.step!=null,"weight_or_grid_missing");
    require(c.min.signum()>0&&c.max.compareTo(c.min)>=0&&c.max.compareTo(new BigDecimal("110"))<=0,"unsupported_range");
    require(equal(c.step,new BigDecimal("0.5"))||equal(c.step,BigDecimal.ONE),"ambiguous_grid");
    require(r.target.compareTo(c.min)>=0&&r.target.compareTo(c.max)<=0,"target_outside_range");
    require(r.target.subtract(c.min).remainder(c.step).signum()==0,"target_off_grid");
    require(c.weight.compareTo(c.min)>=0&&c.weight.compareTo(c.max)<=0&&c.weight.subtract(c.min).remainder(c.step).signum()==0,"stored_weight_off_grid");
  }
  /** Explicitly simulation-only: the concrete backend has no callbacks or I/O. */
  static Result simulate(Request r,MemoryBackend backend,Clock clock){
    if(backend==null)return new Result(Status.REJECTED,"manufacturer_contract_unavailable",false);
    synchronized(backend){return simulateLocked(r,backend,clock);}
  }
  private static Result simulateLocked(Request r,MemoryBackend backend,Clock clock){
    boolean attempted=false;
    try{
      require(r!=null&&r.binding!=null&&r.binding.supported(),"unsupported_binding");
      require(r.id!=null&&r.id.matches("[0-9a-f]{24}"),"invalid_request_id");live(r,clock);
      require(backend.contractAvailable,"manufacturer_contract_unavailable");
      require(backend.seen.add(r.id),"duplicate_request");
      Configuration before=backend.before();context(r,before,clock);grid(r,before);
      // Re-read immediately before apply; never reuse an old prepared state.
      Configuration immediate=backend.preApply();context(r,immediate,clock);grid(r,immediate);
      require(equal(before.weight,immediate.weight)&&before.revision==immediate.revision&&
        equal(before.min,immediate.min)&&equal(before.max,immediate.max)&&equal(before.step,immediate.step)&&
        immediate.readAt>=before.readAt,"configuration_changed_before_apply");
      live(r,clock);long appliedAfter=clock.now();attempted=true;
      backend.applyAndUpdate(r); // one scoped operation; no coordinator/restore/resend fallback
      live(r,clock);Configuration after=backend.after();context(r,after,clock);grid(r,after);
      require(after.readAt>=appliedAfter&&after.revision>=before.revision,"configuration_read_not_current");
      require(equal(before.min,after.min)&&equal(before.max,after.max)&&equal(before.step,after.step),"grid_changed_during_apply");
      require(equal(after.weight,r.target),"stored_weight_mismatch");
      require(equal(before.weight,r.target)||after.revision>before.revision,"configuration_revision_not_advanced");
      live(r,clock);
      return new Result(Status.SIMULATED_APP_CONFIGURATION_VERIFIED,"Simulation: Vorgabe in der App-Konfiguration geprüft",true);
    }catch(Exception e){return new Result(attempted?Status.UNCONFIRMED:Status.REJECTED,e.getMessage(),attempted);}
  }
  /** Test state machine, not a model of undocumented Dart or firmware behavior. */
  static final class MemoryBackend {
    final Configuration initial,immediate,readback;
    final List<String> operations=new ArrayList<>();boolean contractAvailable=true,failApply,failUpdate;
    final java.util.Set<String> seen=new java.util.HashSet<>();
    BigDecimal storedWeight;int applies,updates;
    MemoryBackend(Configuration a,Configuration b,Configuration c){initial=a;immediate=b;readback=c;storedWeight=a==null?null:a.weight;}
    Configuration before(){operations.add("read_configuration");return initial;}
    Configuration preApply(){operations.add("recheck_configuration");return immediate;}
    void applyAndUpdate(Request r){
      operations.add("dart_apply_configuration_keep_load_off");applies++;
      if(failApply)throw new IllegalStateException("apply_failed");storedWeight=r.target;
      operations.add("dart_update_without_load_restore");updates++;
      if(failUpdate)throw new IllegalStateException("update_failed");
    }
    Configuration after(){operations.add("read_configuration_after_update");return readback;}
  }
}
