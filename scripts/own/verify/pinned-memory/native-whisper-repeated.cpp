// Actual packaged whisper.cpp fallback's file loader and context release on a Linux host.
// This does not load Cohere, use a mic, run inference or assert Android allocator behavior.
#include "whisper.h"
#include <cassert>
#include <chrono>
#include <cstdio>
#include <malloc.h>

struct Sample{long rss=-1,pss=-1;};
static Sample memory(){
    FILE *f=fopen("/proc/self/smaps_rollup","r");assert(f);Sample r;char line[256];
    while(fgets(line,sizeof line,f)) {long n;if(sscanf(line,"Rss: %ld kB",&n)==1)r.rss=n;
        if(sscanf(line,"Pss: %ld kB",&n)==1)r.pss=n;}
    fclose(f);assert(r.rss>0&&r.pss>=0);return r;
}
int main(int argc,char **argv){
    assert(argc==2);whisper_log_set([](ggml_log_level,const char*,void*){},nullptr);
    for(int i=1;i<=5;i++){
        malloc_trim(0);Sample before=memory();auto start=std::chrono::steady_clock::now();
        auto options=whisper_context_default_params();options.use_gpu=false;
        auto *ctx=whisper_init_from_file_with_params(argv[1],options);
        assert(ctx);auto loaded=std::chrono::steady_clock::now();Sample ready=memory();
        whisper_free(ctx);Sample closed=memory();malloc_trim(0);Sample trimmed=memory();
        double ms=std::chrono::duration<double,std::milli>(loaded-start).count();
        printf("cycle=%d open_ready=1 elapsed_ms=%.2f before_rss_kib=%ld before_pss_kib=%ld ready_rss_kib=%ld ready_pss_kib=%ld closed_rss_kib=%ld closed_pss_kib=%ld trimmed_rss_kib=%ld trimmed_pss_kib=%ld\n",
            i,ms,before.rss,before.pss,ready.rss,ready.pss,closed.rss,closed.pss,trimmed.rss,trimmed.pss);fflush(stdout);
        assert(ready.rss>before.rss&&trimmed.rss<ready.rss);
    }
}
