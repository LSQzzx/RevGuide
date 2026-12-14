typedef struct { char magic[4]; unsigned short version, flags; unsigned size; } Header;
__attribute__((noinline,visibility("default"))) int inspect_header(const Header *h) {
    if (__builtin_memcmp(h->magic, "DEMO", 4)) return -1;
    return h->version == 1 && h->flags & 1 ? h->size : 0;
}
int main(int argc, char **argv) {
    Header h = {{'D','E','M','O'},1,1,42};
    return inspect_header(&h);
}

const char *volatile sample_label = "DEMO";
