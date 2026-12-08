package com.heisbaed.cinemusic;
import org.json.*;import java.lang.reflect.*;import java.util.concurrent.*;import android.content.*;import android.net.*;
public class PlaybackRoutingRegression {
 static int assertions;static void check(boolean b,String m){assertions++;if(!b)throw new AssertionError(m);}
 static Field field(String name)throws Exception{Field f=CineConnect.class.getDeclaredField(name);f.setAccessible(true);return f;}
 static void call(CineConnect c,String name)throws Exception{Method m=CineConnect.class.getDeclaredMethod(name);m.setAccessible(true);m.invoke(c);}
 public static void main(String[]a)throws Exception{
  Context context=new Context();CineConnect c=CineConnect.get(context);ScheduledExecutorService worker=(ScheduledExecutorService)field("worker").get(c);worker.shutdownNow();worker.awaitTermination(2,TimeUnit.SECONDS);
  ConnectivityManager.connected=true;MainActivity.requests=0;Events.errors=0;
  // A real saved-song request with expired credentials and mobile data enabled.
  c.play(Events.json("id","saved-first","downloadBytes",100).toString());
  check(PlaybackService.lastId.equals("saved-first"),"Downloaded song waited for cloud login");
  check(MainActivity.requests==0,"Downloaded song made a cloud request");check(Events.errors==0,"Downloaded song emitted a device error");
  check(!c.route("resume",0)&&!c.route("next",0),"Downloaded controls were routed to cloud");
  field("state").set(c,Events.json("owner","dead-TV","expiresAt",System.currentTimeMillis()+90000,"updatedAt",System.currentTimeMillis()));
  call(c,"tick");check(MainActivity.requests==0,"Background tick refreshed token during local playback");check(PlaybackService.pauses==0,"Cloud state paused a local download");
  Method execute=CineConnect.class.getDeclaredMethod("execute",String.class,JSONObject.class);execute.setAccessible(true);execute.invoke(c,"play",Events.json("id","old-network-song"));check(PlaybackService.lastId.equals("saved-first"),"Late cloud command replaced saved song");
  Method shared=CineConnect.class.getDeclaredMethod("playShared",JSONObject.class,boolean.class,long.class);shared.setAccessible(true);
  shared.invoke(c,Events.json("id","late-cloud-track"),false,0L);
  check(PlaybackService.lastId.equals("saved-first"),"In-flight cloud adoption replaced local saved audio");
  c.play(Events.json("id","saved-second").toString());check(PlaybackService.lastId.equals("saved-second"),"Rapid download selection lost newest request");check(MainActivity.requests==0,"Rapid selection used network");
  // Explicit This device selection must work with mobile connectivity disabled.
  ConnectivityManager.connected=false;c.transfer(new JSONObject(c.devices()).getString("deviceId"));check(MainActivity.requests==0,"Selecting local output required network");
  long now=100000;check(!PlaybackRouting.remoteAvailable("phone","TV",now+90000,now-36000,now),"Stale device remained selected");check(PlaybackRouting.remoteAvailable("phone","TV",now+90000,now-5000,now),"Fresh remote device was rejected");check(!PlaybackRouting.remoteAvailable("phone","phone",now+90000,now,now),"Self was routed remotely");
  check(!PlaybackRouting.currentRequest(1,2,"listener","listener"),"Old asynchronous request was accepted");check(!PlaybackRouting.currentRequest(2,2,"listener","new-account"),"Signed-out request was accepted");
  check(PlaybackRouting.profileDeadline(0,14000,2)==7000,"First stream client consumed fallback deadline");
  // A cloud/token outage on a new online request must fall back to this phone.
  field("standalonePlayback").set(c,false);field("state").set(c,new JSONObject());field("network").set(c,false);ConnectivityManager.connected=true;
  ScheduledExecutorService testWorker=Executors.newSingleThreadScheduledExecutor();field("worker").set(c,testWorker);
  int errors=Events.errors;c.play(Events.json("id","online-song").toString());testWorker.submit(()->{}).get(3,TimeUnit.SECONDS);testWorker.shutdownNow();
  check(PlaybackService.lastId.equals("online-song"),"Cloud token failure blocked online playback dispatch");check(Events.errors==errors,"Cloud token failure leaked selected-device error");check((boolean)field("standalonePlayback").get(c),"Local fallback was not retained");
  check(PlaybackRouting.localDownload(false,true,false,0),"Saved native entry was not local");check(PlaybackRouting.localDownload(false,false,true,0),"Missing marked download could silently stream");check(!PlaybackRouting.localDownload(true,false,false,0),"TV streaming became download-only");
  // Exercise the actual resolver under a short total deadline, with no sockets.
  MainActivity.resolverFixture=true;
  Class<?> requestType=Class.forName("com.heisbaed.cinemusic.StreamResolver$Request");
  Constructor<?> constructor=requestType.getDeclaredConstructor(java.util.function.BooleanSupplier.class,java.util.function.Consumer.class,long.class);constructor.setAccessible(true);
  Object budget=constructor.newInstance((java.util.function.BooleanSupplier)()->false,(java.util.function.Consumer<java.net.HttpURLConnection>)connection->{},System.nanoTime()+400_000_000L);
  Method resolve=StreamResolver.class.getDeclaredMethod("resolve",String.class,String.class,requestType);resolve.setAccessible(true);
  String resolved=(String)resolve.invoke(null,"fixture0001","auto",budget);
  check(resolved.startsWith("https://fixture.googlevideo.com/"),"Independent stream fallback did not return valid audio");
  check(MainActivity.primaryRequests==1&&MainActivity.fallbackRequests==1,"Slow primary starved the second stream client");
  MainActivity.resolverFixture=false;
  System.out.println("PASS: "+assertions+" assertions against actual CineConnect; saved playback made zero network requests. Online cloud calls were rejected by local stubs.");
 }
}
