package ly.anoma.hex.own;

/** Small, allocation-free easing and geometry helpers for the companion stage. */
final class BuddyMath {
    private BuddyMath() {}
    static final float PI=(float)Math.PI;
    static float clamp(float x,float low,float high){return Math.max(low,Math.min(high,x));}
    static float mix(float a,float b,float t){return a+(b-a)*t;}
    static float sin(float x){return (float)Math.sin(x);}
    static float cos(float x){return (float)Math.cos(x);}
    static float smooth(float u){u=clamp(u,0,1);return u*u*(3-2*u);}
    static float out(float u){u=clamp(u,0,1);return 1-(1-u)*(1-u)*(1-u);}
    // All stage geometry is finite, screen-local and a few thousand pixels
    // wide. The direct Euclidean length avoids general-purpose hypot scaling
    // for every ribbon sample while retaining the same curve geometry.
    static float length(float x,float y){return (float)Math.sqrt((double)x*x+(double)y*y);}
    static float fading(long age,long hold,long limit){return 1-smooth((age-hold)/(float)Math.max(1,limit-hold));}
    static float cubic(float a,float b,float c,float d,float t){float u=1-t;return u*u*u*a+3*u*u*t*b+3*u*t*t*c+t*t*t*d;}
    static float derivative(float a,float b,float c,float d,float t){float u=1-t;return 3*(u*u*(b-a)+2*u*t*(c-b)+t*t*(d-c));}
    static float random(int seed){int x=seed*0x45d9f3b;x^=x>>>16;x*=0x45d9f3b;x^=x>>>16;return (x&65535)/65535f;}
}
