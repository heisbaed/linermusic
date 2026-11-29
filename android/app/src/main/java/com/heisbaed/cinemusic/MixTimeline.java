package com.heisbaed.cinemusic;

/** Monotonic auto transition with a user-held position and continuous release. */
final class MixTimeline {
    private long started,duration;
    private final long total;
    private float from,held;
    private boolean manual;
    MixTimeline(long now,long duration){this.started=now;this.duration=this.total=Math.max(250,duration);}
    float position(long now){return manual?held:Math.max(0,Math.min(1,from+(1-from)*Math.max(0,now-started)/(float)duration));}
    boolean manual(){return manual;}
    void delay(long milliseconds){started+=Math.max(0,milliseconds);}
    long remaining(long now){return manual?0:Math.max(0,duration-Math.max(0,now-started));}
    void hold(float value){held=Math.max(0,Math.min(1,value));manual=true;}
    void resume(long now){from=held;started=now;duration=Math.max(250,(long)(total*(1-from)));manual=false;}
}
