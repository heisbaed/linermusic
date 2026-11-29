package com.heisbaed.cinemusic;

import android.content.Context;
import android.media.*;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.*;
import java.net.HttpURLConnection;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Optional background measurements. Never blocks preparation or changes the queue itself. */
final class DjAnalysis {
    static final int REVISION=4;
    static final class Recording { DjSignal.Profile head,tail; long duration; }
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Cine rhythm analysis");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private final Map<String,Recording> memory=new ConcurrentHashMap<>();
    private final Map<String,Future<?>> jobs=new ConcurrentHashMap<>();
    private final Set<String> attempted=ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private final Map<String,Integer> tries=new ConcurrentHashMap<>();
    private final Map<String,Long> retryAt=new ConcurrentHashMap<>();
    DjAnalysis(Context context){this.context=context;}
    Recording get(String id){
        Recording cached=memory.get(id);if(cached!=null)return cached;
        try{String text=context.getSharedPreferences("cine_dj_measurements",0).getString(id,"");if(text.isEmpty())return null;JSONObject j=new JSONObject(text);if(j.optInt("revision")!=REVISION)return null;Recording r=new Recording();r.head=read(j.getJSONObject("head"));r.tail=read(j.getJSONObject("tail"));r.duration=j.getLong("duration");memory.put(id,r);return r;}catch(Exception ignored){return null;}
    }
    void request(String id,String storageId,String url,long duration,Runnable complete){
        if(closed||id.isEmpty()||get(id)!=null||jobs.containsKey(id)||tries.getOrDefault(id,0)>=2||SystemClock.elapsedRealtime()<retryAt.getOrDefault(id,0L))return;
        tries.put(id,tries.getOrDefault(id,0)+1);retryAt.put(id,SystemClock.elapsedRealtime()+15000);attempted.add(id);
        if(jobs.size()>=2){attempted.remove(id);return;}
        FutureTask<Void> task=new FutureTask<>(()->{
            byte[] offline=null;RangeSource network=null;MediaExtractor extractor=new MediaExtractor();
            String stage="source";
            try{
                if(Thread.currentThread().isInterrupted()||closed)return null;
                if(new OfflineVault(context).contains(storageId)){
                    offline=new OfflineVault(context).open(storageId);
                    if(offline.length>16*1024*1024)return null;
                    final byte[] bytes=offline;
                    extractor.setDataSource(new MediaDataSource(){public int readAt(long p,byte[] out,int o,int n){if(p>=bytes.length)return -1;int size=(int)Math.min(n,bytes.length-p);System.arraycopy(bytes,(int)p,out,o,size);return size;}public long getSize(){return bytes.length;}public void close(){}});
                }else{
                    if(url==null||url.isEmpty())return null;
                    android.net.ConnectivityManager net=(android.net.ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
                    network=new RangeSource(url,net!=null&&net.isActiveNetworkMetered()?1024*1024:2*1024*1024);extractor.setDataSource(network);
                }
                MediaFormat format=null;
                for(int i=0;i<extractor.getTrackCount();i++){MediaFormat f=extractor.getTrackFormat(i);if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){extractor.selectTrack(i);format=f;break;}}
                if(format==null)return null;
                long total=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION)/1000:duration;
                stage="head";float[] head=decode(extractor,format,0,36_000);
                long tailAt=Math.max(0,total-24_000);
                stage="tail";float[] tail=head;boolean tailKnown=total<=head.length*1000L/DjSignal.RATE+250;
                if(!tailKnown)try{tail=decode(extractor,format,tailAt,24_000);tailKnown=tail.length>=Math.min(24000,total-tailAt)*DjSignal.RATE/1000-DjSignal.RATE/2;}catch(Exception unavailable){if(Thread.currentThread().isInterrupted())throw unavailable;}
                stage="signal";Recording r=new Recording();r.duration=total;r.head=DjSignal.analyse(head,0);r.tail=tailKnown?(tail==head?r.head:DjSignal.analyse(tail,tailAt)):new DjSignal.Profile();
                Arrays.fill(head,0);if(tail!=head)Arrays.fill(tail,0);
                if(closed||Thread.currentThread().isInterrupted())return null;
                memory.put(id,r);
                android.content.SharedPreferences prefs=context.getSharedPreferences("cine_dj_measurements",0);
                android.content.SharedPreferences.Editor edit=prefs.edit();
                if(prefs.getAll().size()>=128){String first=prefs.getAll().keySet().iterator().next();edit.remove(first);memory.remove(first);}
                edit.putString(id,new JSONObject().put("revision",REVISION).put("duration",total).put("head",json(r.head)).put("tail",json(r.tail)).toString()).apply();
                main.post(()->{if(!closed)complete.run();});
            }catch(Exception unavailable){if(BuildConfig.CINE_LAB)context.getSharedPreferences("cine_dj_measurements_debug",0).edit().putString("last",Events.json("stage",stage,"id",id,"error",unavailable.getClass().getSimpleName(),"reason",unavailable.getMessage()==null?"":unavailable.getMessage().replaceAll("https?://\\S+","[source]")).toString()).apply();}
            finally{extractor.release();if(network!=null)network.close();if(offline!=null)Arrays.fill(offline,(byte)0);jobs.remove(id);}
            return null;
        });jobs.put(id,task);worker.execute(task);
    }
    void retain(String current,String next){for(Map.Entry<String,Future<?>> e:jobs.entrySet())if(!e.getKey().equals(current)&&!e.getKey().equals(next)){e.getValue().cancel(true);jobs.remove(e.getKey());attempted.remove(e.getKey());}}
    void close(){closed=true;for(Future<?> f:jobs.values())f.cancel(true);jobs.clear();worker.shutdownNow();}
    static JSONObject json(DjSignal.Profile p){return Events.json("bpm",p.bpm,"confidence",p.confidence,"beatMs",p.beatMs,"barMs",p.barMs,"barConfidence",p.barConfidence,"rms",p.rms,"peak",p.peak,"energy",p.energy,"key",p.key,"keyConfidence",p.keyConfidence,"offsetMs",p.offsetMs,"leadingSilenceMs",p.leadingSilenceMs,"trailingSilenceMs",p.trailingSilenceMs,"entryMs",p.entryMs,"entryConfidence",p.entryConfidence,"introUncertain",p.introUncertain);}
    private static DjSignal.Profile read(JSONObject j){DjSignal.Profile p=new DjSignal.Profile();p.bpm=j.optDouble("bpm",0);p.confidence=j.optDouble("confidence",0);p.beatMs=j.optDouble("beatMs",0);p.barMs=j.optDouble("barMs",0);p.barConfidence=j.optDouble("barConfidence",0);p.rms=j.optDouble("rms",0);p.peak=j.optDouble("peak",0);p.energy=j.optDouble("energy",0);p.key=j.optInt("key",-1);p.keyConfidence=j.optDouble("keyConfidence",0);p.offsetMs=j.optDouble("offsetMs",0);p.leadingSilenceMs=j.optDouble("leadingSilenceMs",0);p.trailingSilenceMs=j.optDouble("trailingSilenceMs",0);p.entryMs=j.optDouble("entryMs",0);p.entryConfidence=j.optDouble("entryConfidence",0);p.introUncertain=j.optBoolean("introUncertain");return p;}
    private static float[] decode(MediaExtractor source,MediaFormat format,long start,long length) throws Exception{
        source.seekTo(start*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        MediaCodec codec=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
        float[] mono=new float[(int)(length*DjSignal.RATE/1000)];int written=0;boolean ended=false;
        long deadline=SystemClock.elapsedRealtime()+10000;int rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE),channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),encoding=AudioFormat.ENCODING_PCM_16BIT;
        MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
        try{codec.configure(format,null,null,0);codec.start();
            while(written<mono.length&&SystemClock.elapsedRealtime()<deadline&&!Thread.currentThread().isInterrupted()){
                if(!ended){int input=codec.dequeueInputBuffer(1000);if(input>=0){ByteBuffer b=codec.getInputBuffer(input);int size=source.readSampleData(b,0);long time=source.getSampleTime();if(size<0||time>(start+length+1000)*1000){codec.queueInputBuffer(input,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);ended=true;}else{codec.queueInputBuffer(input,0,size,time,0);source.advance();}}}
                int output=codec.dequeueOutputBuffer(info,1000);
                if(output==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){MediaFormat f=codec.getOutputFormat();rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);if(f.containsKey(MediaFormat.KEY_PCM_ENCODING))encoding=f.getInteger(MediaFormat.KEY_PCM_ENCODING);}
                else if(output>=0){ByteBuffer b=codec.getOutputBuffer(output).duplicate().order(ByteOrder.LITTLE_ENDIAN);b.position(info.offset);b.limit(info.offset+info.size);int bytes=encoding==AudioFormat.ENCODING_PCM_FLOAT?4:2,frames=info.size/Math.max(1,channels*bytes);
                    for(int frame=0;frame<frames;frame++){double time=info.presentationTimeUs/1000d+frame*1000d/rate;float sample=0;for(int c=0;c<channels;c++)sample+=encoding==AudioFormat.ENCODING_PCM_FLOAT?b.getFloat():b.getShort()/32768f;int at=(int)Math.round((time-start)*DjSignal.RATE/1000);if(at>=written&&at<mono.length){while(written<at)mono[written++]=sample/channels;mono[written++]=sample/channels;}}
                    codec.releaseOutputBuffer(output,false);if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }
            }
        }finally{try{codec.stop();}catch(Exception ignored){}codec.release();}
        if(Thread.currentThread().isInterrupted())throw new InterruptedException();
        return Arrays.copyOf(mono,written);
    }
    /** A strict traffic/deadline bound, with no plaintext audio written to disk. */
    private static final class RangeSource extends MediaDataSource {
        private static final int BLOCK=65536;
        private final int limit;
        private final Thread requester=Thread.currentThread();
        private final String url;private final long deadline=SystemClock.elapsedRealtime()+20000;
        private final LinkedHashMap<Long,byte[]> blocks=new LinkedHashMap<>();private long size=-1;private int transferred;private volatile boolean stopped;
        RangeSource(String url,int limit)throws Exception{this.limit=limit;if(!MainActivity.allowedNetworkUrl(url)||!new java.net.URL(url).getHost().endsWith(".googlevideo.com"))throw new IOException("Unsupported analysis source");this.url=url;}
        private byte[] block(long index)throws IOException{
            if(stopped||requester.isInterrupted()||SystemClock.elapsedRealtime()>deadline)throw new IOException("Analysis cancelled");
            byte[] cached=blocks.get(index);if(cached!=null)return cached;
            if(transferred+BLOCK>limit)throw new IOException("Analysis budget reached");
            HttpURLConnection connection=null;
            try{connection=MainActivity.connection(url);connection.setConnectTimeout(1500);connection.setReadTimeout(1500);long first=index*BLOCK;connection.setRequestProperty("Range","bytes="+first+"-"+(first+BLOCK-1));connection.setRequestProperty("User-Agent","Mozilla/5.0");connection.setRequestProperty("Referer","https://music.youtube.com/");int code=connection.getResponseCode();String range=connection.getHeaderField("Content-Range");
                if(code==206&&range!=null){size=Long.parseLong(range.substring(range.lastIndexOf('/')+1));}
                else if(code==200&&first==0&&connection.getContentLengthLong()>0&&connection.getContentLengthLong()<=BLOCK){size=connection.getContentLengthLong();}
                else throw new IOException("Range analysis unavailable");
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream input=connection.getInputStream()){byte[] buffer=new byte[8192];int n;while((n=input.read(buffer))!=-1){transferred+=n;if(bytes.size()+n>BLOCK||transferred>limit||stopped||requester.isInterrupted())throw new IOException("Analysis budget reached");bytes.write(buffer,0,n);}}
                cached=bytes.toByteArray();if(blocks.size()>=16){Long old=blocks.keySet().iterator().next();Arrays.fill(blocks.remove(old),(byte)0);}blocks.put(index,cached);return cached;
            }catch(Exception error){throw error instanceof IOException?(IOException)error:new IOException("Analysis source unavailable");}finally{if(connection!=null)connection.disconnect();}
        }
        @Override public synchronized int readAt(long position,byte[] buffer,int offset,int requested)throws IOException{if(requested==0)return 0;if(position<0)return -1;byte[] b=block(position/BLOCK);if(size>=0&&position>=size)return -1;int at=(int)(position%BLOCK),count=Math.min(requested,b.length-at);if(count<=0)return -1;System.arraycopy(b,at,buffer,offset,count);return count;}
        @Override public synchronized long getSize()throws IOException{if(size<0)block(0);return size;}
        @Override public synchronized void close(){stopped=true;for(byte[] b:blocks.values())Arrays.fill(b,(byte)0);blocks.clear();}
    }
}
