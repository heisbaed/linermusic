package com.heisbaed.cinemusic;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;
import java.util.*;

final class BoundedAudioChecks {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static final class Source implements DataSource {
        final byte[] bytes; final List<DataSpec> ranges=new ArrayList<>(); long position,end; boolean active;
        Source(int size){bytes=new byte[size];for(int i=0;i<size;i++)bytes[i]=(byte)(i*31);}
        public void addTransferListener(TransferListener listener){}
        public long open(DataSpec spec){check(!active,"Previous range was not closed");active=true;check(spec.length>0&&spec.length<=BoundedAudioSource.CHUNK_BYTES,"Unbounded audio request");ranges.add(spec);position=spec.position;end=Math.min(bytes.length,position+spec.length);return end-position;}
        public int read(byte[] buffer,int offset,int length){if(position>=end)return C.RESULT_END_OF_INPUT;int count=(int)Math.min(length,end-position);System.arraycopy(bytes,(int)position,buffer,offset,count);position+=count;return count;}
        public Uri getUri(){return Uri.parse("https://test.googlevideo.com/videoplayback");}
        public Map<String,List<String>> getResponseHeaders(){return Collections.singletonMap("content-range",Collections.singletonList("bytes "+ranges.get(ranges.size()-1).position+"-"+(end-1)+"/"+bytes.length));}
        public void close(){active=false;}
    }
    static void verify()throws Exception{
        Source source=new Source(3*BoundedAudioSource.CHUNK_BYTES+137);BoundedAudioSource bounded=new BoundedAudioSource(()->source);
        check(bounded.open(new DataSpec.Builder().setUri(source.getUri()).build())==source.bytes.length,"Full length was replaced by first chunk length");
        byte[] buffer=new byte[17003];int total=0,count;while((count=bounded.read(buffer,0,buffer.length))!=C.RESULT_END_OF_INPUT){for(int i=0;i<count;i++)check(buffer[i]==source.bytes[total+i],"Bytes missing or duplicated at chunk boundary");total+=count;}
        check(total==source.bytes.length&&source.ranges.size()==4,"Playback ended after first audio chunk");bounded.close();
        long seek=BoundedAudioSource.CHUNK_BYTES+73;check(bounded.open(new DataSpec.Builder().setUri(source.getUri()).setPosition(seek).setLength(200).build())==200,"Seek range length changed");
        count=bounded.read(buffer,0,buffer.length);check(count==200&&buffer[0]==source.bytes[(int)seek],"Seek returned wrong audio bytes");check(bounded.read(buffer,0,1)==C.RESULT_END_OF_INPUT,"Finite range exceeded requested end");bounded.close();
        check(!source.active,"Audio connection leaked");
    }
}
