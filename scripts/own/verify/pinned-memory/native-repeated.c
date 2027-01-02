/* Exact Blood STT host loader, existing public Tiny and its pinned detectors.
 * No audio samples, decoding, microphone or Android memory claim. */
#define _GNU_SOURCE
#include "ears_app.h"
#include <assert.h>
#include <malloc.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <time.h>

struct sample { long rss, pss; };
struct run { unsigned ready; struct sample opened; };
static struct sample memory(void) {
    FILE *f=fopen("/proc/self/smaps_rollup","r");assert(f);
    struct sample r={-1,-1};char line[256];
    while(fgets(line,sizeof line,f)) {
        long n; if(sscanf(line,"Rss: %ld kB",&n)==1)r.rss=n;
        if(sscanf(line,"Pss: %ld kB",&n)==1)r.pss=n;
    }
    fclose(f);assert(r.rss>0&&r.pss>=0);return r;
}
static uint32_t next(void *p){struct run *r=p;r->opened=memory();r->ready++;return 0;}
static void take(void *p,float *out,size_t n){(void)p;(void)out;(void)n;abort();}
static uint32_t told(void *p,uint8_t *out,size_t n){(void)p;(void)out;(void)n;abort();}
static void said(void *p,const uint8_t *out,size_t n){(void)p;(void)out;(void)n;abort();}
static void failed(void *p){(void)p;abort();}
static uint32_t stopped(void *p){(void)p;return 0;}
static uint8_t *read_file(const char *path,size_t *n){
    FILE *f=fopen(path,"rb");assert(f);assert(fseek(f,0,SEEK_END)==0);long size=ftell(f);assert(size>0);rewind(f);
    uint8_t *p=malloc((size_t)size);assert(p);assert(fread(p,1,(size_t)size,f)==(size_t)size);fclose(f);*n=(size_t)size;return p;
}
int main(int argc,char **argv){
    assert(argc==4);size_t vad_len,more_len;uint8_t *vad=read_file(argv[2],&vad_len),*more=read_file(argv[3],&more_len);
    for(int i=1;i<=5;i++) {
        malloc_trim(0);struct sample before=memory();struct run r={0};
        struct ears_app app={&r,next,take,told,said,failed,stopped};
        struct timespec start,stop;clock_gettime(CLOCK_MONOTONIC,&start);
        int result=ears_open(&app,(const uint8_t*)argv[1],strlen(argv[1]),NULL,0,vad,vad_len,more,more_len,2);
        clock_gettime(CLOCK_MONOTONIC,&stop);assert(result==0&&r.ready==1);
        struct sample closed=memory();malloc_trim(0);struct sample trimmed=memory();
        double ms=(stop.tv_sec-start.tv_sec)*1000.0+(stop.tv_nsec-start.tv_nsec)/1000000.0;
        printf("cycle=%d open_ready=%u result=%d elapsed_ms=%.2f before_rss_kib=%ld before_pss_kib=%ld ready_rss_kib=%ld ready_pss_kib=%ld closed_rss_kib=%ld closed_pss_kib=%ld trimmed_rss_kib=%ld trimmed_pss_kib=%ld\n",
            i,r.ready,result,ms,before.rss,before.pss,r.opened.rss,r.opened.pss,closed.rss,closed.pss,trimmed.rss,trimmed.pss);fflush(stdout);
        assert(r.opened.rss>before.rss&&trimmed.rss<r.opened.rss);
    }
    free(vad);free(more);return 0;
}
