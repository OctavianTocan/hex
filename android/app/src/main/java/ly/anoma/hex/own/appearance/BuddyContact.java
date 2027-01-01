package ly.anoma.hex.own;

/** A tiny mark lands inside the lower safe part of the actual painted key, even
 * when its rectangular touch target contains a tapered, rounded or hexagonal cap. */
public enum BuddyContact {
    Flat(.80f,.48f),Round(.74f,.37f),Facet(.76f,.38f),Honey(.73f,.39f),Space(.75f,.46f);
    private final float y,wide;
    BuddyContact(float y,float wide){this.y=y;this.wide=wide;}
    private float shortCap(float height,float buddyRadius){
        return height>0?BuddyMath.smooth((buddyRadius/height-.36f)/.30f):1;
    }
    private float fraction(float height,float buddyRadius){
        // On very short landscape/honey caps, move down and make the mark smaller
        // rather than allowing repeated stamps to cover the actual glyph.
        return y+.145f*shortCap(height,buddyRadius);
    }
    public float markY(float top,float height,float buddyRadius){return top+height*fraction(height,buddyRadius);}
    public float halfWidth(float width,float height,float buddyRadius){
        float vertical=1-fraction(height,buddyRadius);
        float horizontal=wide*(1-.29f*shortCap(height,buddyRadius));
        if(this==Facet)horizontal=Math.min(horizontal,.5f*vertical/.38f);
        if(this==Honey)horizontal=Math.min(horizontal,.5f*vertical/.25f);
        return Math.max(0,Math.min(width*horizontal,height*vertical*1.5f));
    }
}
