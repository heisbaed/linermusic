package com.heisbaed.cinemusic;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Anonymous public-source resolution shared by playback and the encrypted download vault. */
final class StreamResolver {
    private static final String SESSION_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";
    private static final String MEDIA_AGENT = "Mozilla/5.0";
    private static final int MEDIA_PROBE_BYTES = 4096;
    private static final Pattern VISITOR = Pattern.compile("Cg[s-v][A-Za-z0-9_-]{20,}(?:%3D|=){0,2}");
    private static final String[][] PROFILES = {
        // Supported upstream visionOS context; unlike web clients these return direct audio.
        {"VISIONOS", "1.02", "101", "https://www.youtube.com", SESSION_AGENT},
        // Independent public audio fallback. Do not retry obsolete VR contexts
        // or fabricate newer client versions when the first source is unavailable.
        {"IOS_PRODUCER", "0.147.945", "92", "https://www.youtube.com", "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"}
    };
    private static volatile VisitorSession session;
    private static volatile String[] preferredProfile;
    private static final Map<String, CachedStream> streams = new LinkedHashMap<>(8, .75f, true);
    private static final Map<String, CachedStream> recovered = new LinkedHashMap<>(8,.75f,true);
    private static final Map<String,List<String>> alternatives = new LinkedHashMap<>(16,.75f,true);
    private static final class CachedStream {
        final String url,sourceId;
        final long deadline;
        CachedStream(String url, long remainingMs,String sourceId) { this.url = url;this.sourceId=sourceId; this.deadline = System.nanoTime() + remainingMs * 1_000_000; }
    }
    static synchronized void invalidate(String videoId) {
        Set<String> failedSources=new HashSet<>();for(Map.Entry<String,CachedStream> e:recovered.entrySet())if(e.getKey().equals(videoId)||e.getKey().startsWith(videoId+":"))failedSources.add(e.getValue().sourceId);
        streams.keySet().removeIf(key -> key.equals(videoId) || key.startsWith(videoId + ":")||failedSources.stream().anyMatch(id->key.equals(id)||key.startsWith(id+":")));
        recovered.keySet().removeIf(key -> key.equals(videoId) || key.startsWith(videoId + ":"));
        List<String> ids=alternatives.get(videoId);
        if(ids!=null)streams.keySet().removeIf(key->ids.stream().anyMatch(id->key.equals(id)||key.startsWith(id+":")));
    }
    static synchronized String resolvedId(String id,String quality){CachedStream selected=recovered.get(cacheKey(id,normalizeQuality(quality)));return selected==null?id:selected.sourceId;}
    private static String cacheKey(String videoId, String quality) {
        return "auto".equals(quality) ? videoId : videoId + ":" + quality;
    }
    private static synchronized String cachedStream(String videoId, String quality) {
        String key = cacheKey(videoId, quality);
        CachedStream stream = streams.get(key);
        if (stream == null) return null;
        if (stream.deadline <= System.nanoTime()) { streams.remove(key); return null; }
        return stream.url;
    }
    private static synchronized void cacheStream(String videoId, String quality, String url) {
        // Reuse only a successfully probed, unexpired URL. Keep URLs in memory,
        // for at most two minutes, and leave a full minute before source expiry.
        try {
            String query = new URL(url).getQuery();
            if (query == null) return;
            for (String part : query.split("&")) if (part.startsWith("expire=")) {
                long expiresSeconds = Long.parseLong(part.substring(7));
                long nowSeconds = System.currentTimeMillis() / 1000;
                if (expiresSeconds <= nowSeconds + 60) return;
                long remaining = Math.min(120, expiresSeconds - nowSeconds - 60) * 1000;
                streams.put(cacheKey(videoId, quality), new CachedStream(url, remaining,videoId));
                while (streams.size() > 8) streams.remove(streams.keySet().iterator().next());
                return;
            }
        } catch (Exception ignored) { /* Unparseable expiry requires fresh resolution. */ }
    }
    static void warm(BooleanSupplier cancelled, Consumer<HttpURLConnection> connected) {
        try { visitorData(new Request(cancelled, connected), false); }
        catch (Exception ignored) { /* Warm-up is optional; playback reports its own failures. */ }
    }

    private static final class VisitorSession {
        final String data;
        final long expires = System.nanoTime() + 30L * 60 * 1_000_000_000;
        VisitorSession(String data) { this.data = data; }
    }
    private static final class SourceFailure extends IOException {
        final boolean bot, terminal;
        SourceFailure(String message, boolean bot, boolean terminal) { super(message); this.bot = bot; this.terminal = terminal; }
    }
    private static final class Request {
        final BooleanSupplier cancelled;
        final Consumer<HttpURLConnection> connected;
        final long deadline;
        Request(BooleanSupplier cancelled, Consumer<HttpURLConnection> connected) { this(cancelled,connected,System.nanoTime()+22L*1_000_000_000); }
        Request(BooleanSupplier cancelled, Consumer<HttpURLConnection> connected,long deadline) { this.cancelled = cancelled; this.connected = connected;this.deadline=deadline; }
        void check() throws InterruptedIOException {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media request cancelled");
            if (System.nanoTime() >= deadline) throw new InterruptedIOException("YouTube audio resolution timed out. Please try again.");
        }
        HttpURLConnection open(String url, String agent) throws Exception {
            check();
            HttpURLConnection connection = MainActivity.connection(url);
            try {
                connected.accept(connection); check();
                int remaining = (int)Math.max(1, (deadline - System.nanoTime()) / 1_000_000);
                connection.setConnectTimeout(Math.min(5000, remaining)); connection.setReadTimeout(Math.min(6500, remaining));
                connection.setRequestProperty("User-Agent", agent);
                // This resolver must never inherit source-account cookies or Cine credentials.
                connection.setRequestProperty("Cookie", "");
                return connection;
            } catch (Exception error) { connection.disconnect(); throw error; }
        }
        byte[] read(HttpURLConnection connection, int cap, boolean partial) throws Exception {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[Math.min(8192, cap)];
                while (bytes.size() < cap) {
                    check();
                    int count = input.read(buffer, 0, Math.min(buffer.length, cap - bytes.size()));
                    if (count == -1) return bytes.toByteArray();
                    bytes.write(buffer, 0, count);
                }
                check();
                if (!partial && input.read() != -1) throw new IOException("YouTube response exceeded the resolver byte limit");
            }
            return bytes.toByteArray();
        }
    }

    static String resolve(String videoId) throws Exception {
        return resolve(videoId, "auto", () -> false, connection -> {});
    }
    static String resolve(String videoId, BooleanSupplier cancelled, Consumer<HttpURLConnection> connected) throws Exception {
        return resolve(videoId, "auto", cancelled, connected);
    }
    static String resolve(String videoId, String quality, BooleanSupplier cancelled, Consumer<HttpURLConnection> connected) throws Exception {
        return resolve(videoId,quality,new Request(cancelled,connected));
    }
    static String resolveTrack(JSONObject song,String quality,BooleanSupplier cancelled,Consumer<HttpURLConnection> connected)throws Exception{
        String id=song.optString("id"),normalized=normalizeQuality(quality),key=cacheKey(id,normalized);
        Request request=new Request(cancelled,connected,System.nanoTime()+32L*1_000_000_000);
        request.check();
        synchronized(StreamResolver.class){CachedStream stream=recovered.get(key);if(stream!=null&&stream.deadline>System.nanoTime())return stream.url;recovered.remove(key);}
        Exception original;
        try{return resolve(id,normalized,new Request(cancelled,connected,Math.min(request.deadline,System.nanoTime()+14L*1_000_000_000)));}
        catch(Exception failure){request.check();original=failure;}
        // Match the recording before trying other uploads. Do not replace a
        // requested song with a cover, tribute, live edit, remix or preview.
        List<String> known=new ArrayList<>();Set<String> tried=new HashSet<>();
        synchronized(StreamResolver.class){List<String> cached=alternatives.get(id);if(cached!=null)known.addAll(cached);}
        JSONArray hints=song.optJSONArray("alternateIds");if(hints!=null)for(int i=0;i<Math.min(4,hints.length());i++){String other=hints.optString(i);if(other.matches("[a-zA-Z0-9_-]{11}")&&!other.equals(id)&&!known.contains(other))known.add(other);}
        String recoveredUrl=tryAlternatives(id,key,normalized,known,tried,request);if(recoveredUrl!=null)return recoveredUrl;
        List<String> found=Collections.emptyList();
        try{found=lookupAlternatives(song,new Request(cancelled,connected,Math.min(request.deadline,System.nanoTime()+6L*1_000_000_000)));}catch(Exception ignored){request.check();}
        if(!found.isEmpty())synchronized(StreamResolver.class){alternatives.put(id,found);while(alternatives.size()>64)alternatives.remove(alternatives.keySet().iterator().next());}
        recoveredUrl=tryAlternatives(id,key,normalized,found,tried,request);if(recoveredUrl!=null)return recoveredUrl;
        throw PlaybackFailure.from(original);
    }
    private static String tryAlternatives(String original,String key,String quality,List<String> ids,Set<String> tried,Request request)throws Exception{
        for(String other:ids){
            if(other.equals(original)||!other.matches("[a-zA-Z0-9_-]{11}")||!tried.add(other)||tried.size()>4)continue;
            request.check();
            try{
                String url=resolve(other,quality,new Request(request.cancelled,request.connected,Math.min(request.deadline,System.nanoTime()+7L*1_000_000_000)));
                synchronized(StreamResolver.class){CachedStream cached=streams.get(cacheKey(other,quality));if(cached!=null){recovered.put(key,cached);while(recovered.size()>8)recovered.remove(recovered.keySet().iterator().next());}}
                return url;
            }catch(Exception ignored){request.check();}
        }
        return null;
    }
    private static List<String> lookupAlternatives(JSONObject song,Request request)throws Exception{
        String artist=song.optString("artist"),title=MediaTitles.display(song.optString("title"),artist);
        if(title.isEmpty()||artist.isEmpty()||song.optLong("durationMs")<=0)return Collections.emptyList();
        JSONObject client=Events.json("clientName","WEB_REMIX","clientVersion","1.20260911.08.00","hl","en","gl","TZ");
        VisitorSession visitor=session;if(visitor!=null&&visitor.expires>System.nanoTime())client.put("visitorData",visitor.data);
        JSONObject body=Events.json("query",title+" "+artist,"params","EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D","context",Events.json("client",client,"user",Events.json("lockedSafetyMode",false)));
        HttpURLConnection connection=request.open("https://music.youtube.com/youtubei/v1/search?prettyPrint=false",SESSION_AGENT);
        try{
            connection.setRequestMethod("POST");connection.setDoOutput(true);connection.setRequestProperty("Content-Type","application/json");connection.setRequestProperty("X-YouTube-Client-Name","67");connection.setRequestProperty("X-YouTube-Client-Version","1.20260911.08.00");connection.setRequestProperty("Origin","https://music.youtube.com");
            byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);connection.setFixedLengthStreamingMode(payload.length);
            try(OutputStream output=connection.getOutputStream()){request.check();output.write(payload);}
            if(connection.getResponseCode()!=200)return Collections.emptyList();
            return RecordingAlternatives.parse(new JSONObject(new String(request.read(connection,1_500_000,false),StandardCharsets.UTF_8)),song);
        }finally{connection.disconnect();}
    }
    private static String resolve(String videoId,String quality,Request budget)throws Exception{
        if (videoId == null || !videoId.matches("[a-zA-Z0-9_-]{11}")) throw new IOException("Unsupported track");
        final String resolvedQuality = normalizeQuality(quality);
        budget.check();
        String cached = cachedStream(videoId, resolvedQuality);
        if (cached != null) { budget.check(); return cached; }
        String visitor = visitorData(new Request(budget.cancelled, budget.connected, Math.min(budget.deadline, System.nanoTime() + 3_000_000_000L)), false);
        List<String> failures = new ArrayList<>();
        boolean refreshed = false;
        List<String[]> profiles=new ArrayList<>(Arrays.asList(PROFILES));
        String[] preferred=preferredProfile;if(preferred!=null){profiles.remove(preferred);profiles.add(0,preferred);}
        for (int profileIndex = 0; profileIndex < profiles.size(); profileIndex++) {
            budget.check();
            String[] profile = profiles.get(profileIndex);
            // A slow first client must leave time for the independent fallback.
            Request request = new Request(budget.cancelled, budget.connected,
                PlaybackRouting.profileDeadline(System.nanoTime(), budget.deadline, profiles.size() - profileIndex));
            for (int attempt = 0; attempt < 2; attempt++) {
                request.check();
                try {
                    JSONObject response = player(videoId, profile, visitor, request);
                    JSONObject status = response.optJSONObject("playabilityStatus");
                    if (status == null) throw new IOException("YouTube returned no playability status");
                    String state = status.optString("status");
                    String reason = sourceReason(status);
                    if (!"OK".equals(state)) {
                        String detail = status.toString().toLowerCase(Locale.ROOT);
                        boolean bot = "LOGIN_REQUIRED".equals(state) && (detail.contains("not a bot") || detail.contains("unusual traffic") || detail.contains("automated queries"));
                        boolean clientOnly = detail.contains("not available on this app") || detail.contains("not supported by this client");
                        String message = bot ? "YouTube blocked anonymous playback with a bot check (LOGIN_REQUIRED). Cine sign-in does not authorize YouTube."
                            : "LOGIN_REQUIRED".equals(state) ? "YouTube rejected public playback (LOGIN_REQUIRED): " + reason + ". Cine sign-in cannot unlock source restrictions."
                            : "YouTube source unavailable (" + safe(state) + "): " + reason;
                        throw new SourceFailure(message, bot, !bot && !clientOnly && finalRestriction(state,detail));
                    }
                    JSONObject details = response.optJSONObject("videoDetails");
                    if (details == null || !videoId.equals(details.optString("videoId"))) throw new IOException("YouTube returned a different or missing video identity");
                    if (details.optBoolean("isAgeRestricted")) throw new SourceFailure("YouTube has age-restricted this source. Cine sign-in cannot unlock it.", false, true);
                    JSONObject data = response.optJSONObject("streamingData");
                    if (data != null && data.optJSONArray("licenseInfos") != null && data.optJSONArray("licenseInfos").length() > 0) throw new SourceFailure("YouTube requires DRM playback for this source. It is unavailable here.", false, true);
                    JSONArray formats = data == null ? null : data.optJSONArray("adaptiveFormats");
                    List<JSONObject> candidates = new ArrayList<>();
                    boolean ciphered = false, protectedAudio = false;
                    if (formats != null) for (int i = 0; i < formats.length(); i++) {
                        JSONObject format = formats.optJSONObject(i);
                        if (format == null || !format.optString("mimeType").startsWith("audio/")) continue;
                        ciphered |= format.has("signatureCipher") || format.has("cipher");
                        if ((format.optJSONArray("drmFamilies") != null && format.optJSONArray("drmFamilies").length() > 0) || !format.optString("drmTrackType").isEmpty()) { protectedAudio = true; continue; }
                        if (mediaUrl(format.optString("url"))) candidates.add(format);
                    }
                    candidates.sort(Comparator.comparingInt(format -> preference(format.optInt("itag"), resolvedQuality)));
                    if (candidates.isEmpty() && protectedAudio) throw new SourceFailure("YouTube returned only DRM-protected audio. It is unavailable here.", false, true);
                    if (candidates.isEmpty()) throw new IOException(ciphered ? "YouTube returned signature-ciphered audio, not a usable direct stream" : "YouTube returned no direct public audio formats");
                    List<String> rejected = new ArrayList<>();
                    for (int i = 0; i < Math.min(4, candidates.size()); i++) {
                        JSONObject candidate = candidates.get(i);
                        try {
                            String url = candidate.getString("url");
                            probe(url, request);
                            request.check();
                            preferredProfile=profile;
                            cacheStream(videoId, resolvedQuality, url);
                            return url;
                        } catch (Exception error) { request.check(); rejected.add("itag " + candidate.optInt("itag") + ": " + safe(error.getMessage())); }
                    }
                    throw new IOException(String.join(", ", rejected));
                } catch (SourceFailure error) {
                    budget.check();
                    failures.add(profile[0] + " " + profile[1] + ": " + error.getMessage());
                    if (error.terminal) throw new PlaybackFailure("unavailable",false,"This recording is unavailable from its source. Try another recording or a completed download.",String.join("; ",failures));
                    if (error.bot && !refreshed) {
                        refreshed = true;
                        visitor = visitorData(request, true);
                        if (!visitor.isEmpty()) continue;
                    }
                    break;
                } catch (Exception error) {
                    budget.check();
                    failures.add(profile[0] + " " + profile[1] + ": " + safe(error.getMessage()));
                    if (System.nanoTime() >= request.deadline) break;
                    if (!refreshed && attempt == 0 && error.getMessage() != null
                        && (error.getMessage().contains("HTTP 403") || error.getMessage().contains("HTTP 410"))) {
                        refreshed = true;
                        visitor = visitorData(request, true);
                        continue;
                    }
                    break;
                }
            }
        }
        throw PlaybackFailure.from(new IOException("Public audio resolution failed. " + String.join("; ", failures)));
    }

    private static String visitorData(Request request, boolean refresh) throws Exception {
        request.check();
        VisitorSession cached = session;
        if (!refresh && cached != null && cached.expires > System.nanoTime()) return cached.data;
        if (refresh && session == cached) session = null;
        HttpURLConnection connection = null;
        try {
            connection = request.open("https://www.youtube.com/sw.js_data", SESSION_AGENT);
            connection.setConnectTimeout(2500); connection.setReadTimeout(3000);
            if (connection.getResponseCode() != 200) return "";
            String text = new String(request.read(connection, 1_000_000, false), StandardCharsets.UTF_8);
            String data = "";
            try {
                String json = text.startsWith(")]}'") ? text.substring(text.indexOf('\n') + 1) : text;
                data = new JSONArray(json).getJSONArray(0).getJSONArray(2).getJSONArray(0).getJSONArray(0).getString(13);
                if (!VISITOR.matcher(data).matches()) data = "";
            } catch (JSONException ignored) {}
            if (data.isEmpty()) { java.util.regex.Matcher match = VISITOR.matcher(text); if (match.find()) data = match.group(); }
            if (!data.isEmpty()) { session = new VisitorSession(data); return data; }
        } catch (Exception error) { request.check(); }
        finally { if (connection != null) connection.disconnect(); }
        // A failed warm-up may still allow an ordinary anonymous request; never fabricate a visitor.
        return "";
    }

    private static JSONObject player(String id, String[] profile, String visitor, Request request) throws Exception {
        JSONObject client = Events.json("clientName", profile[0], "clientVersion", profile[1], "hl", "en", "gl", "TZ", "userAgent", profile[4]);
        if (profile[0].equals("IOS_PRODUCER")) {
            client.put("osName", "iPhone").put("osVersion", "18.3.2.22D82").put("deviceMake", "Apple").put("deviceModel", "iPhone16,2");
        } else {
            client.put("osName", "visionOS").put("osVersion", profile[1].equals("1.02") ? "26.5.23O471" : "26.6.0.23O770").put("deviceMake", "Apple").put("deviceModel", "RealityDevice17,1");
            if (profile[1].equals("1.04")) client.put("platform", "MOBILE");
        }
        if (!visitor.isEmpty()) client.put("visitorData", visitor);
        JSONObject body = Events.json("videoId", id, "context", Events.json("client", client, "user", Events.json("lockedSafetyMode", false)));
        HttpURLConnection connection = request.open(profile[3] + "/youtubei/v1/player?prettyPrint=false", profile[4]);
        try {
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json"); connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("X-YouTube-Client-Name", profile[2]); connection.setRequestProperty("X-YouTube-Client-Version", profile[1]);
            connection.setRequestProperty("Origin", profile[3]); connection.setRequestProperty("Referer", profile[3] + "/");
            if (!visitor.isEmpty()) connection.setRequestProperty("X-Goog-Visitor-Id", visitor);
            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) { request.check(); output.write(payload); }
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("YouTube player returned HTTP " + code);
            return new JSONObject(new String(request.read(connection, 2_000_000, false), StandardCharsets.UTF_8));
        } finally { connection.disconnect(); }
    }

    private static void probe(String source, Request request) throws Exception {
        String url = source; // Match the player: bounded Range header on the original signed URL.
        for (int redirect = 0; redirect <= 2; redirect++) {
            if (!mediaUrl(url)) throw new IOException("YouTube returned an unsupported media host");
            HttpURLConnection connection = request.open(url, MEDIA_AGENT);
            try {
                connection.setRequestProperty("Range", "bytes=0-4095"); connection.setRequestProperty("Referer", "https://music.youtube.com/");
                int code = connection.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirect == 2) throw new IOException("YouTube media redirect limit reached");
                    url = new URL(new URL(url), location).toString(); continue;
                }
                if (code != 200 && code != 206) throw new IOException("YouTube media returned HTTP " + code);
                String type = connection.getContentType();
                if (type == null || !type.toLowerCase(Locale.ROOT).startsWith("audio/")) throw new IOException("YouTube did not return an audio MIME type");
                byte[] sample = request.read(connection, MEDIA_PROBE_BYTES, true);
                boolean mp4 = sample.length >= 12 && sample[4] == 'f' && sample[5] == 't' && sample[6] == 'y' && sample[7] == 'p';
                boolean webm = sample.length >= 4 && (sample[0] & 255) == 0x1a && (sample[1] & 255) == 0x45 && (sample[2] & 255) == 0xdf && (sample[3] & 255) == 0xa3;
                if (!mp4 && !webm) throw new IOException("YouTube returned an invalid audio container");
                return;
            } finally { connection.disconnect(); }
        }
    }

    private static boolean mediaUrl(String value) {
        try { URL url = new URL(value); return MainActivity.allowedNetworkUrl(value) && url.getHost().toLowerCase(Locale.ROOT).endsWith(".googlevideo.com") && url.getPath().equals("/videoplayback"); }
        catch (Exception error) { return false; }
    }
    private static String normalizeQuality(String quality) {
        return "low".equals(quality) || "normal".equals(quality) || "high".equals(quality) ? quality : "auto";
    }
    private static int preference(int itag, String quality) {
        switch (quality) {
            case "low": switch (itag) { case 139: return 0; case 249: return 1; case 250: return 2; case 140: return 3; case 251: return 4; default: return 5; }
            case "normal": switch (itag) { case 140: return 0; case 251: return 1; case 250: return 2; case 139: return 3; case 249: return 4; default: return 5; }
            case "high": switch (itag) { case 251: return 0; case 140: return 1; case 250: return 2; case 249: return 3; case 139: return 4; default: return 5; }
            default: switch (itag) { case 140: return 0; case 139: return 1; case 251: return 2; case 250: return 3; case 249: return 4; default: return 5; }
        }
    }
    static boolean finalRestriction(String state,String detail){
        String value=detail.toLowerCase(Locale.ROOT);
        return "AGE_CHECK_REQUIRED".equals(state)||value.contains("age-restricted")||value.contains("confirm your age")||value.contains("video is private")||value.contains("removed by the uploader")||value.contains("deleted by the uploader");
    }
    private static String sourceReason(JSONObject status) {
        String reason = status.optString("reason");
        JSONObject screen = status.optJSONObject("errorScreen");
        JSONObject renderer = screen == null ? null : screen.optJSONObject("playerErrorMessageRenderer");
        if (reason.isEmpty() && renderer != null) {
            JSONObject text = renderer.optJSONObject("reason");
            if (text != null) {
                reason = text.optString("simpleText");
                JSONArray runs = text.optJSONArray("runs");
                if (reason.isEmpty() && runs != null) for (int i = 0; i < runs.length(); i++) { JSONObject run = runs.optJSONObject(i); if (run != null) reason += run.optString("text"); }
            }
        }
        return reason.isEmpty() ? "The source did not permit public playback." : safe(reason);
    }
    private static String safe(String value) {
        if (value == null || value.isEmpty()) return "YouTube network request failed";
        String text = value.replaceAll("https?://\\S+", "[source URL omitted]").replaceAll("[\\r\\n\\t]+", " ");
        return text.substring(0, Math.min(240, text.length()));
    }
}
