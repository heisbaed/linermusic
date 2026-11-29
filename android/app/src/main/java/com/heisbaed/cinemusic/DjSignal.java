package com.heisbaed.cinemusic;

import java.util.Arrays;

/** Bounded audio measurements. Estimates are deliberately rejected when ambiguous. */
final class DjSignal {
    static final int RATE=11025, FFT=1024, HOP=128;
    static final class Profile {
        double bpm, confidence, beatMs, barMs, barConfidence, rms, peak, energy, keyConfidence;
        int key=-1;
        double offsetMs;
        double leadingSilenceMs,trailingSilenceMs,entryMs,entryConfidence;
        boolean introUncertain;
        boolean rhythmic(){return bpm>=55&&bpm<=200&&confidence>=.62;}
    }
    private static final double[] MAJOR={6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88};
    private static final double[] MINOR={6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17};
    static Profile analyse(float[] pcm,double offsetMs){
        Profile p=new Profile();p.offsetMs=offsetMs;
        if(pcm.length<RATE*2)return p;
        double square=0;for(float v:pcm){square+=v*v;p.peak=Math.max(p.peak,Math.abs(v));}
        p.rms=Math.sqrt(square/pcm.length);p.energy=Math.min(1,p.rms/.25);
        int quietWindow=RATE/10;
        for(int from=0;from+quietWindow<=Math.min(pcm.length,RATE*30);from+=quietWindow){double power=0;for(int i=from;i<from+quietWindow;i++)power+=pcm[i]*pcm[i];if(Math.sqrt(power/quietWindow)>.003)break;p.leadingSilenceMs=(from+quietWindow)*1000d/RATE;}
        for(int end=pcm.length;end>=quietWindow;end-=quietWindow){double power=0;for(int i=end-quietWindow;i<end;i++)power+=pcm[i]*pcm[i];if(Math.sqrt(power/quietWindow)>.003)break;p.trailingSilenceMs=(pcm.length-end+quietWindow)*1000d/RATE;}
        if(p.rms<.002||pcm.length<RATE*10)return p;
        int count=(pcm.length-FFT)/HOP+1;
        double[] onset=new double[count],lowOnset=new double[count],re=new double[FFT],im=new double[FFT],previous=new double[FFT/2],magnitude=new double[FFT/2],chroma=new double[12];
        double[] window=new double[FFT];for(int i=0;i<FFT;i++)window[i]=.5-.5*Math.cos(2*Math.PI*i/(FFT-1));
        for(int frame=0;frame<count;frame++){
            if((frame&63)==0&&Thread.currentThread().isInterrupted())return p;
            for(int i=0;i<FFT;i++){re[i]=pcm[frame*HOP+i]*window[i];im[i]=0;}
            fft(re,im);double flux=0,bassFlux=0;
            for(int k=2;k<FFT/2;k++)magnitude[k]=Math.log1p(12*Math.hypot(re[k],im[k])/FFT);
            for(int k=2;k<FFT/2;k++){
                double mag=magnitude[k];
                double change=Math.max(0,mag-previous[k]);flux+=change*(k<28?3:k<160?1:.35);if(k<28)bassFlux+=change*3;previous[k]=mag;
                double hz=(double)k*RATE/FFT;
                if(k>2&&k<FFT/2-1&&hz>130&&hz<3500&&mag>.004&&mag>magnitude[k-1]&&mag>magnitude[k+1]){
                    double den=magnitude[k-1]-2*mag+magnitude[k+1],delta=Math.abs(den)>1e-9?.5*(magnitude[k-1]-magnitude[k+1])/den:0;
                    double midi=69+12*Math.log((k+Math.max(-.5,Math.min(.5,delta)))*RATE/FFT/440)/Math.log(2);
                    int note=(int)Math.round(midi);double weight=Math.pow(Math.cos((midi-note)*Math.PI),2);chroma[Math.floorMod(note,12)]+=mag*mag*weight;
                }
            }
            onset[frame]=flux;lowOnset[frame]=bassFlux/Math.max(1e-9,flux);
        }
        double[] sums=new double[count+1];for(int i=0;i<count;i++)sums[i+1]=sums[i]+onset[i];double var=0;int radius=Math.max(1,RATE/HOP/2);
        for(int i=0;i<count;i++){int from=Math.max(0,i-radius),to=Math.min(count,i+radius+1);double baseline=(sums[to]-sums[from])/(to-from);onset[i]=Math.log1p(Math.max(0,onset[i]-baseline*.65)/Math.max(1e-7,baseline));var+=onset[i]*onset[i];}
        if(var<1e-8)return p;
        double averageOnset=Arrays.stream(onset).average().orElse(0);double[] rhythm=new double[count];for(int i=0;i<count;i++)rhythm[i]=onset[i]-averageOnset;
        double fps=(double)RATE/HOP,best=0;int lag=0;
        int lo=(int)Math.ceil(60*fps/200),hi=Math.min(count/3,(int)Math.floor(60*fps/55));
        double[] scores=new double[hi+1];
        for(int l=lo;l<=hi;l++){
            double a=0,b=0,c=0;
            for(int i=l;i<count;i++){a+=rhythm[i]*rhythm[i-l];b+=rhythm[i]*rhythm[i];c+=rhythm[i-l]*rhythm[i-l];}
            scores[l]=a/Math.max(1e-9,Math.sqrt(b*c));
            // Prefer the shortest strong pulse over its exact slower multiples.
            double weighted=scores[l]*(1-.08*(l-lo)/Math.max(1,hi-lo));
            if(weighted>best){best=weighted;lag=l;}
        }
        if(lag==0)return p;
        int strongest=lag;
        // Integer-frame rounding can make a slower multiple win. Recover a strong
        // shorter pulse only when the autocorrelation also supports that pulse.
        for(int l=lo+1;l<strongest;l++){double multiple=strongest/(double)l;if(multiple>=1.8&&Math.abs(multiple-Math.rint(multiple))<.12&&scores[l]>=scores[strongest]*.78&&scores[l]>=scores[l-1]&&scores[l]>=scores[l+1]){lag=l;break;}}
        double refined=lag;
        if(lag>lo&&lag<hi){double den=scores[lag-1]-2*scores[lag]+scores[lag+1];if(Math.abs(den)>1e-8)refined+=Math.max(-.5,Math.min(.5,.5*(scores[lag-1]-scores[lag+1])/den));}
        p.bpm=60*fps/refined;
        // Independent halves must agree at the candidate period.
        double first=periodScore(rhythm,0,count/2,lag),second=periodScore(rhythm,count/2,count,lag);
        p.confidence=Math.max(0,Math.min(1,Math.min(scores[lag],Math.min(first,second))));
        double bestPhase=-1;int phase=0;
        for(int i=0;i<lag;i++){double sum=0;for(double t=i;t<count;t+=refined){int at=(int)Math.round(t);if(at<count)sum+=onset[at];}if(sum>bestPhase){bestPhase=sum;phase=i;}}
        double pulseSum=0;int hits=0,covered=0;double average=Arrays.stream(onset).average().orElse(0);
        for(double t=phase;t<count;t+=refined){int at=(int)Math.round(t);if(at<count){double local=onset[at];if(at>0)local=Math.max(local,onset[at-1]);if(at+1<count)local=Math.max(local,onset[at+1]);pulseSum+=local;hits++;if(local>average*1.2)covered++;}}
        double contrast=hits>0?Math.max(0,Math.min(1,(pulseSum/hits/Math.max(1e-8,average)-1)/3)):0;
        double stability=Math.min(first,second);
        p.confidence=Math.max(0,Math.min(1,stability*1.2+contrast*.25+(hits>0?covered/(double)hits:0)*.15));
        if(stability<.22)p.confidence=Math.min(p.confidence,.5);
        p.beatMs=offsetMs+(phase*HOP+FFT/2d)*1000/RATE;
        p.entryMs=Math.max(0,p.beatMs-offsetMs);
        for(double t=phase;t+3*refined<count;t+=refined){boolean sustained=true;for(int b=0;b<4;b++){int at=(int)Math.round(t+b*refined);double strength=onset[at];if(at>0)strength=Math.max(strength,onset[at-1]);if(at+1<count)strength=Math.max(strength,onset[at+1]);if(strength<average*(b==0?1.2:.7)){sustained=false;break;}}if(sustained){p.entryMs=(t*HOP+FFT/2d)*1000/RATE;break;}}
        // Locate the first sustained measured pulse after a non-rhythmic intro.
        // This is a DJ cue point, not semantic speech/music classification.
        int span=(int)(fps*8),step=Math.max(1,(int)(fps*.5));double entryScore=0,entryFrame=0;
        for(int from=0;from+span<count;from+=step){
            double left=periodScore(rhythm,from,from+span/2,lag),right=periodScore(rhythm,from+span/2,from+span,lag);
            if(Math.min(left,right)<.45)continue;
            double local=0;for(int i=from;i<from+span;i++)local+=onset[i];local/=span;
            double firstBeat=phase+Math.ceil((from-phase)/refined)*refined;
            boolean found=false;
            for(double t=firstBeat;t<from+fps*2&&t+3*refined<count;t+=refined){boolean strong=true;int bassHits=0;
                for(int beatAt=0;beatAt<4;beatAt++){int at=(int)Math.round(t+beatAt*refined);double hit=onset[at];if(at>0)hit=Math.max(hit,onset[at-1]);if(at+1<count)hit=Math.max(hit,onset[at+1]);double lowHit=Math.max(lowOnset[at],Math.max(at>0?lowOnset[at-1]:0,at+1<count?lowOnset[at+1]:0));if(beatAt==0&&lowHit<=.38){strong=false;break;}if(lowHit>.38)bassHits++;if(hit<local*(beatAt==0?1.2:.7)){strong=false;break;}}
                if(strong&&bassHits>=2){entryFrame=t;entryScore=Math.min(1,Math.min(left,right)*1.25+.12);found=true;break;}
            }
            if(found)break;
        }
        int prefixEnd=(int)Math.max(0,entryFrame-lag);boolean earlierMusic=false;
        if(prefixEnd>fps*3){for(int l=lo;l<=hi;l++)if(periodScore(rhythm,0,prefixEnd,l)>.48){earlierMusic=true;break;}}
        if(entryScore>=.72&&!earlierMusic){
            p.entryMs=(entryFrame*HOP+FFT/2d)*1000/RATE;p.entryConfidence=entryScore;
            if(p.entryMs>1400&&entryScore>=.82)p.confidence=Math.max(p.confidence,Math.min(.9,entryScore));
        }else p.entryConfidence=p.rhythmic()&&p.leadingSilenceMs>=p.entryMs-350?p.confidence:0;
        p.introUncertain=p.entryMs>1400&&p.entryConfidence<.7;
        double[] accents=new double[4];int beat=0;
        for(double t=phase;t<count;t+=refined,beat++){int at=(int)Math.round(t);if(at<count)accents[beat%4]+=onset[at];}
        int strong=0;for(int i=1;i<4;i++)if(accents[i]>accents[strong])strong=i;
        double total=Arrays.stream(accents).sum();p.barConfidence=total>0?Math.max(0,Math.min(1,(accents[strong]/total-.25)/.35)):0;
        p.barMs=p.beatMs+strong*60000/p.bpm;
        double top=-2,runner=-2;
        for(int mode=0;mode<2;mode++)for(int root=0;root<12;root++){
            double score=correlation(chroma,mode==0?MAJOR:MINOR,root);
            if(score>top){runner=top;top=score;p.key=root+12*mode;}else runner=Math.max(runner,score);
        }
        p.keyConfidence=Math.max(0,Math.min(1,(top-.35)*1.4+Math.max(0,top-runner)*2));
        if(p.keyConfidence<.62)p.key=-1;
        return p;
    }
    private static double periodScore(double[] v,int from,int to,int lag){if(to-from<=lag)return 0;double mean=0;for(int i=from;i<to;i++)mean+=v[i];mean/=to-from;double x=0,a=0,b=0;for(int i=from+lag;i<to;i++){double u=v[i]-mean,w=v[i-lag]-mean;x+=u*w;a+=u*u;b+=w*w;}return x/Math.max(1e-9,Math.sqrt(a*b));}
    private static double correlation(double[] chroma,double[] template,int root){double m=Arrays.stream(chroma).average().orElse(0),n=Arrays.stream(template).average().orElse(0),x=0,a=0,b=0;for(int i=0;i<12;i++){double u=chroma[(i+root)%12]-m,v=template[i]-n;x+=u*v;a+=u*u;b+=v*v;}return x/Math.max(1e-9,Math.sqrt(a*b));}
    private static void fft(double[] r,double[] im){int n=r.length;for(int i=1,j=0;i<n;i++){int bit=n>>1;for(;(j&bit)!=0;bit>>=1)j^=bit;j^=bit;if(i<j){double t=r[i];r[i]=r[j];r[j]=t;}}for(int len=2;len<=n;len<<=1){double angle=-2*Math.PI/len,wr=Math.cos(angle),wi=Math.sin(angle);for(int i=0;i<n;i+=len){double ur=1,ui=0;for(int j=0;j<len/2;j++){int a=i+j,b=a+len/2;double vr=r[b]*ur-im[b]*ui,vi=r[b]*ui+im[b]*ur;r[b]=r[a]-vr;im[b]=im[a]-vi;r[a]+=vr;im[a]+=vi;double t=ur*wr-ui*wi;ui=ur*wi+ui*wr;ur=t;}}}}
    static double matchedRate(Profile out,Profile in,double currentRate,double limit){
        if(out==null||in==null||!out.rhythmic()||!in.rhythmic())return 1;
        double best=1,error=Double.MAX_VALUE;
        for(double octave:new double[]{.5,1,2}){double rate=out.bpm*currentRate/(in.bpm*octave),delta=Math.abs(Math.log(rate));if(rate>=1-limit&&rate<=1+limit&&delta<error){best=rate;error=delta;}}
        return best;
    }
    static boolean compatibleKey(Profile a,Profile b){if(a==null||b==null||a.key<0||b.key<0)return false;int d=Math.floorMod(a.key%12-b.key%12,12);return a.key==b.key||a.key/12==b.key/12&&(d==5||d==7)||a.key/12!=b.key/12&&(a.key/12==0?Math.floorMod(b.key-a.key,12)==9:Math.floorMod(a.key-b.key,12)==9);}
    static double gain(Profile p){return p==null||p.rms<.002?1:Math.max(.35,Math.min(1,.14/p.rms));}
}
