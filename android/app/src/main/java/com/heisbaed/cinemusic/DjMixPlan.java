package com.heisbaed.cinemusic;

/** Decisions in source-media time; execution uses monotonic wall time and actual player speed. */
final class DjMixPlan {
    double startMs,cueMs,rate=1,seconds;
    boolean matched,barAligned;
    static DjMixPlan create(DjSignal.Profile outgoing,DjSignal.Profile incoming,double speed,long duration,double seconds,double limit,boolean phrase){
        DjMixPlan p=new DjMixPlan();p.seconds=seconds;p.startMs=Math.max(0,duration-seconds*1000);
        if(seconds<.25||outgoing==null||incoming==null||!outgoing.rhythmic()||!incoming.rhythmic())return p;
        double rate=DjSignal.matchedRate(outgoing,incoming,speed,limit);
        double ratio=outgoing.bpm*speed/(incoming.bpm*rate);
        double octave=Math.abs(ratio-2)<.03?2:Math.abs(ratio-.5)<.03?.5:1;
        if(Math.abs(ratio-octave)>.02)return p;
        double period=60000/outgoing.bpm,grid=outgoing.beatMs;
        if(phrase&&outgoing.barConfidence>.65){period*=4;grid=outgoing.barMs;p.barAligned=true;}
        p.startMs=Math.max(0,grid+Math.floor((p.startMs-grid)/period)*period);
        if(duration-p.startMs<1200){p.startMs=Math.max(0,duration-seconds*1000);p.barAligned=false;return p;}
        p.cueMs=Math.max(0,incoming.beatMs-incoming.offsetMs);
        double incomingPeriod=60000/incoming.bpm;
        if(incoming.entryConfidence>=.7&&incoming.entryMs>p.cueMs)p.cueMs+=Math.ceil((incoming.entryMs-p.cueMs)/incomingPeriod)*incomingPeriod;
        // Extended cueing is allowed only across measured near-silence, never
        // a guessed spoken intro or an intentional instrumental opening.
        if(p.cueMs>(incoming.entryConfidence>=.7?30000:1400)||incoming.introUncertain){p.cueMs=0;p.barAligned=false;return p;}
        p.seconds=Math.min(seconds,(duration-p.startMs)/1000);p.rate=rate;p.matched=true;return p;
    }
}
