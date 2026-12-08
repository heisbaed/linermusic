package com.heisbaed.cinemusic;
import android.content.*;import org.json.*;import java.net.*;import java.io.*;
class BuildConfig{static final boolean CINE_LAB=true;static final String CINE_PLATFORM="mobile";}
class AuthStore{static JSONObject saved=Events.json("localId","listener","emailVerified",true,"idToken","expired","refreshToken","saved","expiresAt",0);static JSONObject read(Context c){return saved;}static void write(Context c,String s)throws Exception{saved=new JSONObject(s);}}
class MainActivity{static int requests;static boolean resolverFixture;static int primaryRequests,fallbackRequests;static void configureNetworkHosts(Context c){}static boolean allowedNetworkUrl(String s){return true;}static HttpURLConnection connection(String s)throws IOException{requests++;if(resolverFixture)return new ResolverConnection(new URL(s));throw new IOException("Network forbidden by regression harness");}}
class Events{static int errors;static JSONObject json(Object...v){JSONObject j=new JSONObject();try{for(int i=0;i<v.length;i+=2)j.put((String)v[i],v[i+1]);return j;}catch(Exception e){throw new RuntimeException(e);}}static void send(Context c,String name,JSONObject data){if(name.equals("playerError"))errors++;}}
class OfflineVault{OfflineVault(Context c){}boolean hasEntry(String id){return id.startsWith("saved");}}
class ConnectCommandStream{ConnectCommandStream(Context c,String d,String id,Runnable r){}void watch(String s){}boolean connected(){return false;}}
class MixEnvelope{static String style(String s){return s;}}
class PlaybackService{static PlaybackService instance=new PlaybackService();static String lastId="",command="";static int plays,pauses;static JSONObject idleSnapshot(){return Events.json("status","idle");}static Intent intent(Context c){return new Intent();}void present(JSONObject v){}void playLocal(JSONObject p){lastId=p.optString("id");plays++;}void commandLocal(String s,double d){command=s;if(s.equals("pause"))pauses++;}void setQueue(JSONArray q,boolean s,String r){}void lyricWindows(String id,JSONArray windows){}}

class ResolverConnection extends HttpURLConnection {
 final ByteArrayOutputStream body=new ByteArrayOutputStream();ResolverConnection(URL u){super(u);}public void disconnect(){}public boolean usingProxy(){return false;}public void connect(){}public OutputStream getOutputStream(){return body;}
 public int getResponseCode()throws IOException{
  if(url.getPath().endsWith("/player")){
   if(body.toString().contains("VISIONOS")){MainActivity.primaryRequests++;try{Thread.sleep(getReadTimeout()+3);}catch(InterruptedException e){Thread.currentThread().interrupt();}throw new java.net.SocketTimeoutException("Synthetic primary client timeout");}
   MainActivity.fallbackRequests++;
  }
  return 200;
 }
 public String getContentType(){return "audio/mp4";}
 public InputStream getInputStream(){
  if(url.getPath().equals("/videoplayback")){byte[] bytes=new byte[20];bytes[4]='f';bytes[5]='t';bytes[6]='y';bytes[7]='p';return new ByteArrayInputStream(bytes);}
  if(url.getPath().endsWith("/player"))return new ByteArrayInputStream(Events.json("playabilityStatus",Events.json("status","OK"),"videoDetails",Events.json("videoId","fixture0001"),"streamingData",Events.json("adaptiveFormats",new JSONArray().put(Events.json("mimeType","audio/mp4","itag",140,"url","https://fixture.googlevideo.com/videoplayback?expire="+(System.currentTimeMillis()/1000+180))))).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
  return new ByteArrayInputStream("[]".getBytes());
 }
}
