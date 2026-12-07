/* Read the live course slot for the exact ARM64 Speediance 3.15.02 build. */
#include <math.h>
#include <fcntl.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#define MAX_MAPS 8192
#define MAX_PORTS 4096
#define MAX_ISOLATES 64
struct region { uintptr_t start, end; int engine; int execute; };
static struct region mappings[MAX_MAPS];
static size_t map_count;
static uintptr_t app_base, engine_base;
static int mem = -1;
static const unsigned char expected_engine[] = {
    0x5c,0x0a,0x94,0x1b,0xda,0x2b,0x55,0xbf,0xb6,0x8e,0x94,0xa2,0x7d,0x70,0x3b,0x0b,0x75,0xa2,0x4c,0x0c
};
static const unsigned char expected_app[] = {
    0xb2,0xc4,0x93,0x6c,0xaa,0x7d,0xc5,0x87,0x26,0xcc,0xd6,0x7a,0x86,0x3a,0x81,0x64
};
static int range(uintptr_t from, size_t count, int engine, int exec) {
  if (!from || !count || from + count < from) return 0;
  size_t lo = 0, hi = map_count;
  while (lo < hi) {
    size_t i = lo + (hi - lo) / 2;
    const struct region *r = &mappings[i];
    if (from < r->start) hi = i;
    else if (from >= r->end) lo = i + 1;
    else return from + count <= r->end && (!engine || r->engine) && (!exec || r->execute);
  }
  return 0;
}
static int read_at(uintptr_t from, void *target, size_t count) {
  return range(from,count,0,0) && count <= 16 &&
    pread64(mem,target,count,(off64_t)from) == (ssize_t)count;
}
static int word(uintptr_t from, uintptr_t *out) { return read_at(from,out,sizeof(*out)); }
static unsigned class_id(uintptr_t object) {
  uint32_t header;
  return (object&1u) && read_at(object-1,&header,sizeof(header)) ? (header>>12)&0xfffffu : 0;
}
static uintptr_t compressed_child(uintptr_t object, size_t offset) {
  uint32_t value;
  if (!read_at(object+offset,&value,sizeof(value)) || (value&1u)==0) return 0;
  uintptr_t result=(object & UINT64_C(0xffffffff00000000)) | value;
  return class_id(result) ? result : 0;
}

static uintptr_t heap_reference(uintptr_t object, uint32_t value) {
  return value&1u ? (object & UINT64_C(0xffffffff00000000)) | value : 0;
}

#define TREE_LIMIT 2048
static const unsigned elements[] = {7765,8186,8190,8191,8192,8193,8194,8198,8199,8200,8201,8202,8203,8204,8205,8206,13257,13258,13259,13261,13262,13263,13264,13265,13267,13268,13269,13270,13271,13272,13273,13274,13276,13277,13278,13281,13282,13283,13286,13290,13292,13293,13296,13297,13299,13300,13301,13304,13305,13306,13307,13308,13309,13311,13312,13313,13314,13315,14452};
static int element_type(unsigned typ) {
  for (size_t i=0;i<sizeof(elements)/sizeof(*elements);i++) if (elements[i]==typ) return 1;
  return 0;
}

#define SCOPE_LIMIT 32
static uintptr_t scopes[SCOPE_LIMIT];
static unsigned scope_count;
static uintptr_t watched_providers[3];

static unsigned small_size(uintptr_t object) {
  uint32_t header;
  return object && read_at(object-1,&header,sizeof(header)) ? ((header>>8)&15u)*16 : 0;
}
static uintptr_t typed_field(uintptr_t object, unsigned wanted) {
  unsigned size=small_size(object);
  uintptr_t result=0;
  if (size<16 || size>192) return 0;
  for (unsigned offset=7;offset+4<=size-1;offset+=4) {
    uintptr_t field=compressed_child(object,offset);
    if (class_id(field)!=wanted) continue;
    if (result && result!=field) return 0;
    result=field;
  }
  return result;
}
static void remember_scope(uintptr_t container) {
  if (class_id(container)!=1593) return;
  for (unsigned i=0;i<scope_count;i++) if (scopes[i]==container) return;
  if (scope_count<SCOPE_LIMIT) scopes[scope_count++]=container;
}
static uintptr_t existing_pointer(uintptr_t map, uintptr_t wanted, unsigned *errors) {
  uintptr_t array=compressed_child(map,0x13);
  unsigned type=class_id(array);
  uint32_t size;
  if ((type!=90 && type!=91) || !read_at(array+0xb,&size,4) || (size&1u) || size>16384) {
    ++*errors; return 0;
  }
  uintptr_t result=0;
  unsigned visited=0;
  for (unsigned i=0;i<size/2;i++) {
    uintptr_t link=compressed_child(array,0xf+i*4);
    while (class_id(link)==13769) {
      if (++visited>8192) { ++*errors; return 0; }
      if (compressed_child(link,0x7)==wanted) {
        uintptr_t found=compressed_child(link,0xb);
        if (class_id(found)!=1596 || (result && result!=found)) {
          ++*errors; return 0;
        }
        result=found;
        break;
      }
      uintptr_t next=compressed_child(link,0x17);
      if (next==link) { ++*errors; return 0; }
      link=next;
    }
  }
  if (compressed_child(map,0x13)!=array) { ++*errors; return 0; }
  return result;
}
static int is_wrapper(unsigned type) {
  return type==1781 || type==1778 || type==9157 || type==67;
}
static void find_notifier(uintptr_t object, unsigned wanted, unsigned depth, uintptr_t *found,
                          unsigned *ambiguous) {
  unsigned size=small_size(object);
  if (!depth || size<16 || size>192) return;
  for (unsigned offset=7;offset+4<=size-1;offset+=4) {
    uintptr_t next=compressed_child(object,offset);
    unsigned type=class_id(next);
    if (type==wanted) {
      if (*found && *found!=next) *ambiguous=1;
      *found=next;
    } else if (is_wrapper(type)) {
      find_notifier(next,wanted,depth-1,found,ambiguous);
    }
  }
}
static uintptr_t model_of(uintptr_t element, unsigned wanted) {
  uintptr_t result=0;
  unsigned ambiguous=0;
  find_notifier(element,wanted,4,&result,&ambiguous);
  return ambiguous ? 0 : result;
}

/* These are the layouts used by the matched app's own current-slot getters. */
static uintptr_t compact_lookup(uintptr_t map, int64_t key) {
  unsigned type=class_id(map);
  if ((type!=86 && type!=87) || key<0 || key>1023) return 0;
  uintptr_t data=compressed_child(map,0xf);
  unsigned array_type=class_id(data);
  uint32_t used=0, size=0, again=0;
  if ((array_type!=90 && array_type!=91) ||
      !read_at(map+0x13,&used,4) || (used&3u) || used>4096 ||
      !read_at(data+0xb,&size,4) || (size&1u) || size<used) return 0;
  uintptr_t result=0;
  for (unsigned i=0;i<used/2;i+=2) {
    uint32_t key_value;
    if (!read_at(data+0xf+i*4,&key_value,4)) return 0;
    if (key_value!=(uint32_t)key*2) continue;
    if (result) return 0;
    result=compressed_child(data,0xf+(i+1)*4);
    if (!result || result==data) return 0;
  }
  return compressed_child(map,0xf)==data && read_at(map+0x13,&again,4) && again==used ? result : 0;
}
static uintptr_t active_action(uintptr_t actions, int64_t wanted) {
  unsigned type=class_id(actions);
  if ((type!=90 && type!=91 && type!=92) || wanted<0 || wanted>1023) return 0;
  uint32_t length=0, size=0, again=0;
  uintptr_t data=type==92 ? compressed_child(actions,0xf) : actions;
  unsigned array_type=class_id(data);
  if ((array_type!=90 && array_type!=91) ||
      !read_at(actions+0xb,&length,4) || (length&1u) || length>2048 ||
      !read_at(data+0xb,&size,4) || (size&1u) || size<length) return 0;
  uintptr_t result=0;
  for (unsigned i=0;i<length/2;i++) {
    uintptr_t action=compressed_child(data,0xf+i*4);
    if (class_id(action)!=6268) return 0;
    uintptr_t skip=compressed_child(action,0xa3);
    if (class_id(skip)!=63) return 0;
    /* The compiled where predicate negates the flag by toggling bit 4. */
    if (!(skip&16u)) continue;
    if (wanted--==0) { result=action; break; }
  }
  if (!read_at(actions+0xb,&again,4) || again!=length ||
      (type==92 && compressed_child(actions,0xf)!=data)) return 0;
  return result;
}
/* The normal course reader uses FinishedRepEntity.mainWeight (0x2019904). */
static int read_rep_number(uintptr_t rep, double *value, unsigned *tag) {
  uint32_t raw;
  if (class_id(rep)!=6267 || !read_at(rep+0x167,&raw,4)) return 0;
  *tag=0;
  if (!(raw&1u)) *value=(int32_t)raw/2;
  else {
    uintptr_t field=compressed_child(rep,0x167);
    *tag=class_id(field);
    if (*tag==62) {
      if (!read_at(field+0x7,value,8)) return 0;
    } else if (*tag==61) {
      int64_t number;
      if (!read_at(field+0x7,&number,8)) return 0;
      *value=(double)number;
    } else return 0;
  }
  return isfinite(*value) && *value>=0 && *value<=120;
}
struct slot {
  uintptr_t user_map,user,player,actions,action,reps,rep;
  int64_t index,exercise,group,action_id;
  double kg;
  unsigned value_type;
  unsigned stage;
  int paused;
};
/* Mirrors the active-user, filtered-action and active-set getters. */
static struct slot current_slot(uintptr_t notifier) {
  struct slot state={0};
  state.user_map=compressed_child(notifier,0x3b);
  if (!read_at(notifier+0x33,&state.index,8)) return state;
  state.stage=1;
  state.user=compact_lookup(state.user_map,state.index);
  if (class_id(state.user)!=5935) return state;
  state.stage=2;
  state.player=compressed_child(state.user,0x7);
  if ((class_id(state.player)!=8634 && class_id(state.player)!=8584) ||
      !read_at(state.player+0x3f,&state.exercise,8) ||
      !read_at(state.player+0x47,&state.group,8)) return state;
  state.stage=3;
  state.actions=compressed_child(state.user,0x83);
  state.action=active_action(state.actions,state.exercise);
  if (class_id(state.action)!=6268 || !read_at(state.action+0x7,&state.action_id,8)) return state;
  state.stage=4;
  state.reps=compressed_child(state.action,0x87);
  state.rep=compact_lookup(state.reps,state.group);
  if (class_id(state.rep)!=6267) return state;
  state.stage=5;
  if (read_rep_number(state.rep,&state.kg,&state.value_type)) state.stage=6;
  return state;
}
static int stable_slot(const struct slot *a,const struct slot *b) {
  return a->stage==6 && b->stage==6 && a->user_map==b->user_map && a->user==b->user &&
    a->player==b->player && a->actions==b->actions && a->action==b->action &&
    a->reps==b->reps && a->rep==b->rep && a->index==b->index &&
    a->exercise==b->exercise && a->group==b->group && a->action_id==b->action_id &&
    a->value_type==b->value_type && a->kg==b->kg;
}
/* The course pause button branches on CourseProgressNotifier at 0x3904844. */
static int paused_course(uintptr_t map, uintptr_t scope) {
  if (!watched_providers[2]) return -1;
  unsigned errors=0;
  uintptr_t pointer=existing_pointer(map,watched_providers[2],&errors);
  if (!pointer || errors || typed_field(pointer,1593)!=scope) return -1;
  uintptr_t element=typed_field(pointer,8206);
  uintptr_t progress=model_of(element,8643);
  if (!progress) return -1;
  uintptr_t paused=compressed_child(progress,0x57);
  if (class_id(paused)!=63 || compressed_child(progress,0x57)!=paused ||
      model_of(element,8643)!=progress || typed_field(pointer,8206)!=element) return -1;
  return (paused&16u)==0;
}
/* Verify that the two live notifiers still belong to this mounted scope. */
static int inspect_scope(uintptr_t scope, struct slot *result) {
  uintptr_t manager=compressed_child(scope,0x27);
  if (class_id(manager)!=1594) return 0;
  uintptr_t directory=typed_field(manager,1595);
  uintptr_t map=typed_field(directory,13825);
  if (!map) return 0;
  unsigned errors=0;
  uintptr_t device_pointer=existing_pointer(map,watched_providers[0],&errors);
  uintptr_t player_pointer=existing_pointer(map,watched_providers[1],&errors);
  if (errors || !device_pointer || !player_pointer ||
      typed_field(device_pointer,1593)!=scope || typed_field(player_pointer,1593)!=scope)
    return 0;
  uintptr_t device_element=typed_field(device_pointer,8206);
  uintptr_t player_element=typed_field(player_pointer,8206);
  uintptr_t device=model_of(device_element,8641);
  uintptr_t player=model_of(player_element,8584);
  if (!device || !player) return 0;
  uintptr_t config=compressed_child(device,0x33);
  double before, after;
  if (class_id(config)!=5929 || !read_at(config+0x33,&before,8)) return 0;
  struct slot first=current_slot(player);
  struct slot second=current_slot(player);
  if (!stable_slot(&first,&second) || first.action_id<=0 ||
      !read_at(config+0x33,&after,8) || before!=first.kg || after!=first.kg ||
      compressed_child(device,0x33)!=config || model_of(device_element,8641)!=device ||
      model_of(player_element,8584)!=player || typed_field(device_pointer,8206)!=device_element ||
      typed_field(player_pointer,8206)!=player_element || typed_field(directory,13825)!=map ||
      typed_field(manager,1595)!=directory || compressed_child(scope,0x27)!=manager ||
      existing_pointer(map,watched_providers[0],&errors)!=device_pointer ||
      existing_pointer(map,watched_providers[1],&errors)!=player_pointer || errors)
    return 0;
  first.paused=paused_course(map,scope);
  *result=first;
  return 1;
}
struct element_link {
  uintptr_t object;
  unsigned parent;
};
static struct element_link tree[TREE_LIMIT];
static unsigned tree_count;
static void attach_element(uintptr_t object, unsigned parent) {
  if (tree_count >= TREE_LIMIT || !element_type(class_id(object)) ||
      compressed_child(object,0x7)!=tree[parent].object) return;
  for (unsigned i=0;i<tree_count;i++) if (tree[i].object==object) return;
  tree[tree_count++]=(struct element_link){object,parent};
}
static int verify_ancestry(unsigned element) {
  unsigned n=0;
  while (element && n++ < TREE_LIMIT) {
    unsigned p=tree[element].parent;
    if (p>=element || compressed_child(tree[element].object,0x7)!=tree[p].object)
      return 0;
    element=p;
  }
  return !element;
}
static int course_tree(uintptr_t root, struct slot *result) {
  tree_count=1;
  tree[0]=(struct element_link){root,0};
  scope_count=0;
  for (unsigned i=0;i<tree_count && tree_count<TREE_LIMIT;i++) {
    uintptr_t object=tree[i].object, widget=compressed_child(object,0x17);
    unsigned widget_cid=class_id(widget);
    if ((widget_cid==13166 || widget_cid==12049 || widget_cid==12050) && verify_ancestry(i)) {
      remember_scope(typed_field(widget,1593));
      if (widget_cid==12050) remember_scope(typed_field(typed_field(object,9645),1593));
    }
    uint32_t header;
    if (!read_at(object-1,&header,sizeof(header))) continue;
    size_t bytes=((header>>8)&15u)*16;
    unsigned char fields[192];
    if (bytes<32 || bytes>sizeof(fields) || !range(object-1,bytes,0,0) ||
        pread64(mem,fields,bytes,(off64_t)(object-1))!=(ssize_t)bytes ||
        memcmp(fields,&header,sizeof(header))) continue;
    for (size_t off=0x1b;off+4<=bytes-1;off+=4) {
      uint32_t raw;
      memcpy(&raw,fields+off+1,sizeof(raw));
      uintptr_t item=heap_reference(object,raw);
      unsigned kind=class_id(item);
      if (element_type(kind)) { attach_element(item,i); continue; }
      if (kind!=90 && kind!=91 && kind!=92) continue;
      uint32_t length;
      if (!read_at(item+0xb,&length,sizeof(length)) || (length&1u) || length>256) continue;
      uintptr_t array=kind==92 ? compressed_child(item,0xf) : item;
      unsigned array_kind=class_id(array);
      if (array_kind!=90 && array_kind!=91) continue;
      uint32_t capacity;
      if (!read_at(array+0xb,&capacity,sizeof(capacity)) || (capacity&1u) || capacity<length) continue;
      for (unsigned j=0;j<length/2;j++) {
        uintptr_t element=compressed_child(array,0xf+j*4);
        if (element) attach_element(element,i);
      }
    }
  }
  if (tree_count==TREE_LIMIT || scope_count==SCOPE_LIMIT) return 0;
  unsigned matching=0;
  for (unsigned j=0;j<scope_count;j++) {
    struct slot slot={0};
    if (inspect_scope(scopes[j],&slot)) {
      if (++matching>1) return 0;
      *result=slot;
    }
  }
  return matching==1;
}

static int exact_note(uintptr_t from, const unsigned char *want, size_t count) {
  unsigned char value[20];
  return count >= 16 && count <= sizeof(value) && read_at(from,value,16) &&
      (count == 16 || read_at(from + 16,value + 16,count - 16)) && !memcmp(want,value,count);
}
static int proc_maps(const char *path) {
  FILE *fp = fopen(path,"r");
  if (!fp) return 0;
  char line[1024], perms[5];
  uintptr_t lo, hi, offset;
  while (fgets(line,sizeof(line),fp)) {
    if (sscanf(line,"%" SCNxPTR "-%" SCNxPTR " %4s %" SCNxPTR,&lo,&hi,perms,&offset) != 4 ||
        hi <= lo || perms[0] != 'r') continue;
    if (map_count >= MAX_MAPS || (map_count && lo < mappings[map_count-1].end)) { fclose(fp); return 0; }
    size_t n = strlen(line);
    if (n && line[n-1] == '\n') line[--n] = 0;
    int engine = n >= 14 && !strcmp(line+n-14,"/libflutter.so");
    int app = n >= 10 && !strcmp(line+n-10,"/libapp.so");
    if (offset == 0 && engine) {
      if (engine_base) { fclose(fp); return 0; }
      engine_base = lo;
    }
    if (offset == 0 && app) {
      if (app_base) { fclose(fp); return 0; }
      app_base = lo;
    }
    mappings[map_count++] = (struct region){lo,hi,engine,perms[2]=='x'};
  }
  fclose(fp);
  return app_base && engine_base;
}
int main(int argc, char **argv) {
  char *end = NULL; long pid;
  if (getuid()!=0 || argc != 2 || (pid=strtol(argv[1],&end,10)) <= 1 || pid > 4000000 || *end) return 10;
  alarm(3);
  char path[64], command[64] = {0};
  snprintf(path,sizeof(path),"/proc/%ld/cmdline",pid);
  int fd=open(path,O_RDONLY|O_CLOEXEC);
  if (fd < 0 || read(fd,command,sizeof(command)-1) < 1 || strcmp(command,"com.speediance.faraday")) return 11;
  close(fd);
  snprintf(path,sizeof(path),"/proc/%ld/maps",pid);
  if (!proc_maps(path)) return 12;
  snprintf(path,sizeof(path),"/proc/%ld/mem",pid);
  mem=open(path,O_RDONLY|O_CLOEXEC);
  if (mem < 0) return 13;
  if (!exact_note(engine_base+0x2e0,expected_engine,sizeof(expected_engine)) ||
      !exact_note(app_base+0x1d8,expected_app,sizeof(expected_app))) return 14;

  uintptr_t ports=0, entries=0, count=0;
  if (!word(engine_base+0xb5e4a0,&ports) || !word(ports,&entries) ||
      !word(ports+8,&count) || !count || count > MAX_PORTS || !range(entries,count*16,0,0)) return 15;
  uintptr_t candidates[MAX_ISOLATES], tables[MAX_ISOLATES], arrays[MAX_ISOLATES];
  unsigned valid=0, main_with_table=0;
  for (uintptr_t n=0;n<count;n++) {
    uintptr_t record=entries+n*16, key, handler, vtable, getter, isolate, main_port, owner;
    uint32_t instructions[2];
    unsigned char is_pinned;
    if (!word(record,&key) || !key || (int64_t)key < 0 ||
        !word(record+8,&handler) || !word(handler,&vtable) ||
        !range(vtable+0x20,8,1,0) || !word(vtable+0x20,&getter) ||
        !range(getter,sizeof(instructions),1,1) || !read_at(getter,instructions,sizeof(instructions)) ||
        (instructions[0] & 0xffc003ffu) != 0xf9400000u || instructions[1] != 0xd65f03c0u ||
        !word(handler+(((instructions[0]>>10)&4095u)*8),&isolate) ||
        !word(isolate+0x78,&main_port) || main_port != key ||
        !word(isolate+0xf8,&owner) || !owner ||
        !read_at(isolate+0x100,&is_pinned,1) || is_pinned!=1) continue;
    uintptr_t again[2];
    if (!read_at(record,again,sizeof(again)) || again[0]!=key || again[1]!=handler) return 16;
    unsigned i=0;
    for (;i<valid;i++) if (candidates[i]==isolate) break;
    if (i<valid) continue;
    if (valid>=MAX_ISOLATES) return 17;
    candidates[valid++]=isolate;
    uintptr_t name, table, top, capacity, values, belongs;
    char label[16] = {0};
    if (word(isolate+0x70,&name) && read_at(name,label,15) &&
        (!memcmp(label,"main.dart$main",14) || !memcmp(label,"main-",5) || !memcmp(label,"main\0",5)) &&
        word(isolate+0x10,&table) && word(table,&top) && word(table+8,&capacity) &&
        word(table+0x18,&values) && word(table+0x28,&belongs) && belongs==isolate &&
        top>783 && top<=capacity && capacity<=65536 && range(values+783*8,8,0,0)) {
      tables[main_with_table]=table;
      arrays[main_with_table++]=values;
    }
  }
  uintptr_t check_ports, check_entries, check_count;
  if (!word(engine_base+0xb5e4a0,&check_ports) || check_ports!=ports ||
      !word(ports,&check_entries) || check_entries!=entries ||
      !word(ports+8,&check_count) || check_count!=count) return 18;
  struct slot result={0};
  int matched=0;
  for (unsigned k=0;k<main_with_table;k++) {
    uintptr_t table=tables[k], values=arrays[k], binding, confirm;
    const unsigned indices[]={783,781,785}; /* deviceInteractions, playerStatus, course. */
    uintptr_t refs[3]={0};
    if (!word(values+indices[0]*8,&refs[0]) || !word(values+indices[1]*8,&refs[1]) ||
        class_id(refs[0])!=1750 || class_id(refs[1])!=1750) continue;
    if (!word(values+0x990,&binding)) return 19;
    if (!range(values+indices[2]*8,8,0,0) || !word(values+indices[2]*8,&refs[2]) ||
        class_id(refs[2])!=1750) refs[2]=0;
    unsigned binding_class=class_id(binding);
    if (binding_class!=9098 && binding_class!=9100) continue;
    uintptr_t root=compressed_child(binding,0x103);
    if (class_id(root)!=13290) continue;
    memcpy(watched_providers,refs,sizeof(refs));
    struct slot slot={0};
    if (!course_tree(root,&slot)) continue;
    if (!word(table+0x18,&confirm) || confirm!=values ||
        !word(values+0x990,&confirm) || confirm!=binding ||
        compressed_child(binding,0x103)!=root) return 20;
    for (unsigned j=0;j<3;j++)
      if (refs[j]&&(!word(values+indices[j]*8,&confirm) || confirm!=refs[j])) return 20;
    if (matched++) return 21;
    result=slot;
  }
  close(mem);
  if (!matched) return 22;
  printf("MC_COURSE_WEIGHT_V2 %ld %" PRId64 " %" PRId64 " %" PRId64 " %.9g %d\n",
         pid,result.exercise,result.action_id,result.group+1,result.kg,result.paused);
  return 0;
}
