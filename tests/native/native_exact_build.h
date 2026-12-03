/* Exact-build ELF image guards shared by the opt-in agents. */
struct module { uintptr_t base; const ElfW(Phdr) *phdr; size_t count; };
struct modules { struct module app, engine; int duplicate; };
static int image(struct dl_phdr_info *i, size_t size, void *data) {
    (void)size;
    struct modules *m = data;
    const char *name = strrchr(i->dlpi_name, '/');
    name = name ? name + 1 : i->dlpi_name;
    struct module *target = strcmp(name, "libapp.so") == 0 ? &m->app :
        strcmp(name, "libflutter.so") == 0 ? &m->engine : NULL;
    if (target) {
        if (target->base) { m->duplicate = 1; return 0; }
        target->base = i->dlpi_addr; target->phdr = i->dlpi_phdr;
        target->count = i->dlpi_phnum;
    }
    return 0;
}
static int within(const struct module *m, uintptr_t p, size_t size, int flags) {
    if (p + size < p) return 0;
    for (size_t n = 0; n < m->count; n++) {
        const ElfW(Phdr) *h = m->phdr + n;
        uintptr_t start = m->base + h->p_vaddr;
        if (h->p_type == PT_LOAD && (h->p_flags & flags) == (unsigned)flags &&
            p >= start && p + size <= start + h->p_memsz) return 1;
    }
    return 0;
}
static int build(const struct module *m, const unsigned char *expected, size_t len) {
    if (!m->base) return 0;
    for (size_t n = 0; n < m->count; n++) {
        const ElfW(Phdr) *h = m->phdr + n;
        if (h->p_type != PT_NOTE || h->p_memsz > 65536) continue;
        uintptr_t p = m->base + h->p_vaddr, end = p + h->p_memsz;
        if (!within(m, p, h->p_memsz, PF_R)) return 0;
        while (p + 12 <= end) {
            uint32_t ns, ds, type;
            memcpy(&ns, (void *)p, 4); memcpy(&ds, (void *)(p+4), 4);
            memcpy(&type, (void *)(p+8), 4); p += 12;
            if (ns > 65536 || ds > 65536) return 0;
            uintptr_t desc = p + ((ns + 3u) & ~3u);
            uintptr_t next = desc + ((ds + 3u) & ~3u);
            if (desc < p || next < desc || next > end) return 0;
            if (type == 3 && ns == 4 && ds == len &&
                memcmp((void *)p, "GNU\0", 4) == 0)
                return memcmp((void *)desc, expected, len) == 0;
            p = next;
        }
    }
    return 0;
}
static int native_exact_build(struct modules *m) {
    memset(m, 0, sizeof(*m)); dl_iterate_phdr(image, m);
    const unsigned char app[] = {0xb2,0xc4,0x93,0x6c,0xaa,0x7d,0xc5,0x87,
        0x26,0xcc,0xd6,0x7a,0x86,0x3a,0x81,0x64};
    const unsigned char engine[] = {0x5c,0x0a,0x94,0x1b,0xda,0x2b,0x55,0xbf,
        0xb6,0x8e,0x94,0xa2,0x7d,0x70,0x3b,0x0b,0x75,0xa2,0x4c,0x0c};
    return !m->duplicate && build(&m->app, app, sizeof(app)) && build(&m->engine, engine, sizeof(engine));
}
