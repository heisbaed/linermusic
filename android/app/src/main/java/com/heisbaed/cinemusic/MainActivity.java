package com.heisbaed.cinemusic;







import android.Manifest;



import android.app.Activity;



import android.app.AlertDialog;



import android.content.*;



import android.content.pm.PackageManager;



import android.graphics.Color;



import android.net.Uri;



import android.os.*;



import android.webkit.*;



import android.view.View;



import android.util.Log;

import android.view.*;



import android.view.animation.*;



import android.window.OnBackInvokedCallback;



import org.json.JSONObject;



import java.io.*;



import java.net.*;



import java.nio.charset.StandardCharsets;



import java.text.SimpleDateFormat;



import java.util.*;



import java.util.concurrent.*;







public class MainActivity extends Activity {



    private static final String ORIGIN = "https://appassets.androidplatform.net";



    private static volatile String databaseHost = "";



    private static volatile String authHost = "";



    private static final int FILE_CHOOSER = 43;



    private static final int SAVE_FILE = 44;
    private static final int TV_VOICE = 45;



    private final ExecutorService network = Executors.newFixedThreadPool(4);



    private final ConcurrentHashMap<String, HttpURLConnection> requests = new ConcurrentHashMap<>();



    private final Set<String> pending = ConcurrentHashMap.newKeySet();



    private final java.util.concurrent.atomic.AtomicBoolean visitorWarmed = new java.util.concurrent.atomic.AtomicBoolean();



    private WebView web;
    private CineSplashView startupSplash;



    private ValueCallback<Uri[]> fileChooser;



    private String saveFileRequestId;



    private String saveFileContent;



    private JSONObject pendingAuthLink;



    private volatile String pendingSongLink = "";
    private volatile String pendingTvLink = "";
    private volatile boolean pendingPlayerOpen;

    private static final String APP_DOWNLOAD_URL = "https://cinemusic.web.app/download";



    private OnBackInvokedCallback backCallback;



    private final Handler googleHandler = new Handler(Looper.getMainLooper());



    private CancellationSignal googleCancellation;



    private String googleRequestId;



    private Runnable googleTimeout;



    private final BroadcastReceiver events = new BroadcastReceiver() {



        @Override public void onReceive(Context context, Intent intent) {



            try { emit(intent.getStringExtra("type"), new JSONObject(intent.getStringExtra("data"))); }



            catch (Exception ignored) {}



        }



    };







    @Override public void onCreate(Bundle state) {



        super.onCreate(state);



        setTheme(R.style.AppTheme);
        if (Build.VERSION.SDK_INT >= 31) {
            getSplashScreen().setOnExitAnimationListener(splash -> {
                splash.remove();
                if (startupSplash != null) startupSplash.reveal();
            });
        }

        configureNetworkHosts(this);



        receiveAuthLink(getIntent());



        boolean isTv = isTvDevice();



        int startupColor = "tv".equals(BuildConfig.CINE_PLATFORM)
            ? getSharedPreferences("cine_appearance",MODE_PRIVATE).getInt("background",Color.rgb(255,243,247)) : getColor(R.color.cine_startup_background);



        getWindow().getDecorView().setBackgroundColor(startupColor);



        web = new WebView(this);
        web.setBackgroundColor(startupColor);
        android.widget.FrameLayout content = new android.widget.FrameLayout(this);
        content.addView(web, new android.widget.FrameLayout.LayoutParams(-1, -1));
        startupSplash = new CineSplashView(this);
        content.addView(startupSplash, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(content);
        if (Build.VERSION.SDK_INT < 31) startupSplash.post(startupSplash::reveal);
        web.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);



        if (isTv) {

            web.setFocusable(true);

            web.setFocusableInTouchMode(true);

            web.requestFocus();

        }



        // Keep content clear of system bars, including Android 15/16 edge-to-edge enforcement.



        web.setOnApplyWindowInsetsListener((view, insets) -> {



            if (Build.VERSION.SDK_INT >= 30) {



                android.graphics.Insets safe = insets.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());



                view.setPadding(safe.left, safe.top, safe.right, safe.bottom);



                return android.view.WindowInsets.CONSUMED;



            } else view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());



            return insets.consumeSystemWindowInsets();



        });



        WebSettings settings = web.getSettings();



        settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);



        settings.setAllowFileAccess(false); settings.setAllowContentAccess(true);



        settings.setTextZoom(Math.round(100 * getResources().getConfiguration().fontScale));



        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);



        settings.setSupportMultipleWindows(false); settings.setMediaPlaybackRequiresUserGesture(true);



        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);



        web.addJavascriptInterface(new Bridge(), "CineAndroid");



        web.setWebChromeClient(new WebChromeClient() {



            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {



                if (fileChooser != null) fileChooser.onReceiveValue(null);



                fileChooser = callback;



                try {



                    Intent intent = params.createIntent().setAction(Intent.ACTION_OPEN_DOCUMENT)



                        .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);



                    startActivityForResult(intent, FILE_CHOOSER);



                } catch (Exception error) { fileChooser = null; callback.onReceiveValue(null); }



                return true;



            }



            @Override public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {



                if (!url.startsWith(ORIGIN + "/") || isFinishing()) { result.cancel(); return true; }



                new AlertDialog.Builder(MainActivity.this).setTitle("Cine music").setMessage(message)



                    .setPositiveButton(android.R.string.ok, (dialog, which) -> result.confirm())



                    .setNegativeButton(android.R.string.cancel, (dialog, which) -> result.cancel())



                    .setOnCancelListener(dialog -> result.cancel()).show();



                return true;



            }



        });



        web.setWebViewClient(new WebViewClient() {

            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // A low-memory renderer exit need not kill the native audio service.
                // This WebView is unusable: remove it before rebuilding the activity.
                long now=System.currentTimeMillis(),previous=getSharedPreferences("cine_ui_diagnostics",MODE_PRIVATE).getLong("renderer_exit_at",0);
                getSharedPreferences("cine_ui_diagnostics", MODE_PRIVATE).edit()
                    .putLong("renderer_exit_at",System.currentTimeMillis())
                    .putBoolean("renderer_crashed",detail.didCrash()).apply();
                if(view.getParent() instanceof ViewGroup)((ViewGroup)view.getParent()).removeView(view);
                view.removeJavascriptInterface("CineAndroid");
                if(web==view)web=null;
                view.destroy();
                if(!isFinishing()&&!isDestroyed()){
                    if(now-previous>=15000)recreate();
                    else{
                        // Avoid a hot restart loop under repeated memory pressure.
                        android.widget.LinearLayout recovery=new android.widget.LinearLayout(MainActivity.this);recovery.setOrientation(1);recovery.setGravity(Gravity.CENTER);recovery.setPadding(24,24,24,24);recovery.setBackgroundColor(Color.rgb(16,18,20));
                        android.widget.TextView message=new android.widget.TextView(MainActivity.this);message.setText("Reopen the Cine music screen");message.setTextSize(20);message.setTextColor(Color.WHITE);recovery.addView(message);
                        android.widget.Button reopen=new android.widget.Button(MainActivity.this);reopen.setText("Reopen screen");reopen.setMinHeight(48);reopen.setOnClickListener(v->{getSharedPreferences("cine_ui_diagnostics",MODE_PRIVATE).edit().putLong("renderer_exit_at",0).apply();recreate();});recovery.addView(reopen);setContentView(recovery);reopen.requestFocus();
                    }
                }
                return true;
            }



            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {



                Uri uri = request.getUrl();
                if ("GET".equals(request.getMethod()) && !request.isForMainFrame()) {
                    WebResourceResponse artwork = ArtworkCache.load(MainActivity.this, uri);
                    if (artwork != null) return artwork;
                }



                if (!ORIGIN.equals(uri.getScheme() + "://" + uri.getHost())) return null;



                String path = uri.getPath();



                if (path == null || path.equals("/")) path = "/index.html";



                if (path.contains("..") || path.contains("\\")) return response(403, "Forbidden", "text/plain", new byte[0]);



                try {



                    InputStream stream = getAssets().open(path.substring(1));



                    Map<String, String> headers = new HashMap<>();



                    headers.put("Cache-Control", path.endsWith(".html") || path.equals("/firebase-config.json") ? "no-store" : "public, max-age=31536000, immutable");



                    headers.put("X-Content-Type-Options", "nosniff");



                    return new WebResourceResponse(mime(path), "UTF-8", 200, "OK", headers, stream);



                } catch (IOException error) { return response(404, "Not Found", "text/plain", "Asset not found".getBytes(StandardCharsets.UTF_8)); }



            }



            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {



                String url = request.getUrl().toString();



                if (url.startsWith(ORIGIN + "/")) return false;



                if (request.isForMainFrame()) openExternalUrl(url);



                return true;



            }



            @Override public void onPageFinished(WebView view, String url) {



                if (url.startsWith(ORIGIN + "/")) {



                    publishState();



                }



            }



            @Override public void onReceivedSslError(WebView view, android.webkit.SslErrorHandler handler, android.net.http.SslError error) { handler.cancel(); }



        });



        IntentFilter filter = new IntentFilter(Events.ACTION);



        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, filter, Events.PERMISSION, null, Context.RECEIVER_NOT_EXPORTED);



        else registerReceiver(events, filter, Events.PERMISSION, null);



        if (Build.VERSION.SDK_INT >= 33) {



            backCallback = this::dispatchBack;



            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);



        }



        web.loadUrl(ORIGIN + "/index.html");



        web.requestApplyInsets();



    }







    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {



        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 7421) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (matches != null && !matches.isEmpty()) emit("djVoiceResult", Events.json("text", matches.get(0)));
                else emit("djVoiceCancelled", Events.json());
            } else emit("djVoiceCancelled", Events.json());
            return;
        }
        if (requestCode == TV_VOICE) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
                if (matches != null && !matches.isEmpty()) emit("tvVoiceResult", Events.json("text", matches.get(0)));
            }
            return;
        }



        if (requestCode == SAVE_FILE) { finishSaveFile(resultCode, data); return; }



        if (requestCode != FILE_CHOOSER || fileChooser == null) return;



        Uri[] selected = WebChromeClient.FileChooserParams.parseResult(resultCode, data);



        List<Uri> safe = new ArrayList<>();



        if (selected != null) for (Uri uri : selected) if (uri != null && "content".equals(uri.getScheme())) safe.add(uri);



        fileChooser.onReceiveValue(safe.isEmpty() ? null : safe.toArray(new Uri[0])); fileChooser = null;



    }



    private void finishSaveFile(int resultCode, Intent data) {



        String requestId = saveFileRequestId; saveFileRequestId = null;



        String text = saveFileContent; saveFileContent = null;



        if (requestId == null) return;



        Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;



        if (uri == null) { emit("fileSave", Events.json("id", requestId, "cancelled", true)); return; }



        try (OutputStream stream = getContentResolver().openOutputStream(uri, "w")) {



            if (stream == null) throw new IOException("The selected location could not be opened.");



            stream.write((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));



            emit("fileSave", Events.json("id", requestId, "saved", true));



        } catch (Exception error) { emit("fileSave", Events.json("id", requestId, "error", "The backup could not be saved.")); }



    }



    @Override protected void onNewIntent(Intent intent) {



        super.onNewIntent(intent); setIntent(intent); receiveAuthLink(intent); publishState();
        if(intent!=null&&intent.getBooleanExtra("cine_notifications",false))emit("openNotifications",new JSONObject());



    }



    private void receiveAuthLink(Intent intent) {
        if (intent != null && intent.getBooleanExtra("openPlayer", false)) { pendingPlayerOpen = true; intent.removeExtra("openPlayer"); }



        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) return;



        Uri uri = intent.getData();
        boolean tvLink = ((BuildConfig.CINE_LAB?"cinemusic-lab":"cinemusic").equals(uri.getScheme()) && "pair".equals(uri.getHost()))
            || ("https".equals(uri.getScheme()) && "cinemusic.web.app".equals(uri.getHost()) && "/tv-connect".equals(uri.getPath()));
        if (tvLink) {
            String id = uri.getQueryParameter("id"), mode = uri.getQueryParameter("mode");
            if (!isTvDevice() && id != null && id.matches("[a-f0-9]{32}") && ("link".equals(mode) || "search".equals(mode))) pendingTvLink = uri.toString();
            return;
        }



        // Handle cinemusic://song/XXXXX deep link

        if ("cinemusic".equals(uri.getScheme()) && "song".equals(uri.getHost()) && uri.getPathSegments().size() == 1) {



            String id = uri.getLastPathSegment();



            if (id != null && id.matches("[a-zA-Z0-9_-]{11}")) pendingSongLink = id;



            return;



        }



        // Handle https://cinemusic.web.app/song/XXXXX deep link

        if ("https".equals(uri.getScheme()) && "cinemusic.web.app".equals(uri.getHost()) && 

            uri.getPath().startsWith("/song/")) {



            String path = uri.getPath().substring(1); // Remove leading /

            String[] segments = path.split("/");

            if (segments.length >= 2 && segments[0].equals("song")) {

                String id = segments[1];

                if (id != null && id.matches("[a-zA-Z0-9_-]{11}")) pendingSongLink = id;

            }

            return;



        }



        // Handle app download link - if user doesn't have the app, redirect here from web

        if ("https".equals(uri.getScheme()) && "cinemusic.web.app".equals(uri.getHost()) && 

            ("/download".equals(uri.getPath()) || "/app".equals(uri.getPath()))) {

            // App is already installed, just open the app

            // The app store fallback is handled via the web fallback link

            return;

        }



        JSONObject action = authAction(uri.toString());



        if (action != null) pendingAuthLink = action;



    }



    static JSONObject authAction(String value) {



        try {



            Uri uri = Uri.parse(value);



            for (int depth = 0; depth < 3; depth++) {



                if (!validExternalUrl(uri.toString())) return null;



                String nested = uri.getQueryParameter("link");



                if (nested == null) break;



                uri = Uri.parse(nested);



            }



            if (!validExternalUrl(uri.toString()) || authHost.isEmpty() || !authHost.equalsIgnoreCase(uri.getHost()) || !"/__/auth/action".equals(uri.getPath())) return null;



            String mode = uri.getQueryParameter("mode"), code = uri.getQueryParameter("oobCode");



            if (!Arrays.asList("verifyEmail", "resetPassword", "verifyAndChangeEmail").contains(mode) || code == null || code.isEmpty() || code.length() > 4096) return null;



            return Events.json("url", uri.toString(), "mode", mode, "oobCode", code, "continueUrl", uri.getQueryParameter("continueUrl"));



        } catch (Exception ignored) { return null; }



    }



    private void publishState() {



        runOnUiThread(() -> {



            if (!isTvDevice()) network.execute(() -> {
                if (!isTvDevice()) emit("downloads", Events.json("items", new OfflineVault(MainActivity.this).list()));
                if (!isTvDevice()) emit("downloadJobs", Events.json("items", DownloadService.jobs(MainActivity.this)));
            });



            PlaybackService service = PlaybackService.instance;



            if (service != null) service.publish(); else CineConnect.get(MainActivity.this).accountChanged();



            if (pendingAuthLink != null) { emit("authLink", pendingAuthLink); pendingAuthLink = null; }



            if (!pendingTvLink.isEmpty()) emit("tvLink", Events.json());
            if (!pendingSongLink.isEmpty()) emit("songLink", Events.json("id",pendingSongLink));
            if (pendingPlayerOpen) emit("openPlayer", Events.json());

        });



    }







    static String mime(String path) {



        if (path.endsWith(".html")) return "text/html";



        if (path.endsWith(".js")) return "application/javascript";



        if (path.endsWith(".css")) return "text/css";



        if (path.endsWith(".svg")) return "image/svg+xml";



        if (path.endsWith(".png")) return "image/png";



        if (path.endsWith(".wasm")) return "application/wasm";



        return "application/octet-stream";



    }



    private WebResourceResponse response(int status, String reason, String mime, byte[] data) {



        return new WebResourceResponse(mime, "UTF-8", status, reason, Collections.emptyMap(), new ByteArrayInputStream(data));



    }



    private void emit(String type, JSONObject data) {



        if (web == null) return;



        runOnUiThread(() -> {



            if (web == null) return;



            String envelope = Events.json("type", type, "data", data).toString();



            // Large catalog responses are delivered in bounded messages to the WebView.



            String id = UUID.randomUUID().toString();



            for (int i = 0; i < envelope.length(); i += 48_000) {



                String chunk = envelope.substring(i, Math.min(envelope.length(), i + 48_000));



                boolean last = i + 48_000 >= envelope.length();



                web.evaluateJavascript("window.__cineChunk?.(" + JSONObject.quote(id) + "," + JSONObject.quote(chunk) + "," + last + ")", null);



            }



        });



    }







    static synchronized void configureNetworkHosts(Context context) {



        databaseHost = ""; authHost = "";



        try (InputStream input = context.getAssets().open("firebase-config.json")) {



            ByteArrayOutputStream bytes = new ByteArrayOutputStream(); byte[] buffer = new byte[1024]; int count;



            while ((count = input.read(buffer)) != -1) { if (bytes.size() + count > 32_768) return; bytes.write(buffer, 0, count); }



            JSONObject config = new JSONObject(bytes.toString("UTF-8"));



            String database = config.optString("databaseURL");



            if (validExternalUrl(database)) databaseHost = new URL(database).getHost().toLowerCase(Locale.ROOT);



            String domain = config.optString("authDomain");



            if (!domain.isEmpty() && validExternalUrl("https://" + domain) && new URL("https://" + domain).getFile().isEmpty()) authHost = domain.toLowerCase(Locale.ROOT);



        } catch (Exception ignored) { /* A missing config must not broaden the network allowlist. */ }



    }



    static boolean validExternalUrl(String value) {



        try {



            if (value == null || value.length() > 16_384 || value.matches("(?s).*[\\x00-\\x20\\\\].*")) return false;



            if (value.startsWith("mailto:")) return value.substring(7).split("\\?", 2)[0].matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");



            URL url = new URL(value);



            return "https".equals(url.getProtocol()) && !url.getHost().isEmpty() && url.getUserInfo() == null && (url.getPort() == -1 || url.getPort() == 443);



        } catch (Exception error) { return false; }



    }



    private void openExternalUrl(String value) {



        if (!validExternalUrl(value)) return;



        runOnUiThread(() -> {



            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(value)).addCategory(Intent.CATEGORY_BROWSABLE)); }



            catch (Exception ignored) {}



        });



    }



    static boolean allowedNetworkUrl(String value) {



        try {



            URL url = new URL(value); String host = url.getHost().toLowerCase(Locale.ROOT);



            if (!validExternalUrl(value)) return false;



            return host.equals("music.youtube.com") || host.equals("www.youtube.com") || host.equals("api.tryliner.fun")



                || host.equals("open.spotify.com") || host.equals("api.deezer.com") || host.equals("embed.music.apple.com") || host.equals("music.apple.com")



                || host.equals("lrclib.net") || host.equals("itunes.apple.com") || host.equals("musicbrainz.org") || host.endsWith(".googlevideo.com") || host.equals("identitytoolkit.googleapis.com")



                || host.equals("securetoken.googleapis.com") || host.equals("firebasevertexai.googleapis.com") || host.equals("firebaseinstallations.googleapis.com") || host.equals("firebaseappcheck.googleapis.com") || (!databaseHost.isEmpty() && host.equals(databaseHost));



        } catch (Exception error) { return false; }



    }



    static HttpURLConnection connection(String value) throws Exception {



        if (!allowedNetworkUrl(value)) throw new IOException("Unsupported network address");



        HttpURLConnection result = (HttpURLConnection) new URL(value).openConnection();



        result.setInstanceFollowRedirects(false); result.setConnectTimeout(15000); result.setReadTimeout(30000);



        result.setRequestProperty("User-Agent", "CineMusic/0.1.0 (Android)");



        return result;



    }







    private class Bridge {
        private int studioOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        private int studioSystemUi;
        private boolean studioActive;
        @JavascriptInterface public void djStudio(boolean enabled) {
            if(isTvDevice())return;
            runOnUiThread(()->{
                if(enabled&&!studioActive){studioActive=true;studioOrientation=getRequestedOrientation();studioSystemUi=getWindow().getDecorView().getSystemUiVisibility();setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|android.view.View.SYSTEM_UI_FLAG_FULLSCREEN|android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);}
                else if(!enabled&&studioActive){studioActive=false;setRequestedOrientation(studioOrientation);getWindow().getDecorView().setSystemUiVisibility(studioSystemUi);}
            });
        }



        @JavascriptInterface public String countryCode() {



            String country = "";



            try {



                android.telephony.TelephonyManager manager = (android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE);



                if (manager != null) {



                    country = manager.getNetworkCountryIso();



                    if (country == null || !country.matches("[A-Za-z]{2}")) country = manager.getSimCountryIso();



                }



            } catch (RuntimeException ignored) { /* Coarse region is optional; no location permission is requested. */ }



            if (country == null || !country.matches("[A-Za-z]{2}")) country = getResources().getConfiguration().getLocales().get(0).getCountry();



            return country != null && country.matches("[A-Za-z]{2}") ? country.toUpperCase(Locale.ROOT) : "";



        }



        @JavascriptInterface public void googleSignIn(String requestId, String webClientId, String nonce) {



            runOnUiThread(() -> startGoogleSignIn(requestId, webClientId, nonce));



        }



        @JavascriptInterface public void cancelGoogleSignIn() {



            runOnUiThread(() -> {



                String id = googleRequestId;



                CancellationSignal signal = googleCancellation;



                if (id != null) finishGoogleSignIn(id, null, null, true);



                if (signal != null) signal.cancel();



            });



        }



        @JavascriptInterface public String snapshot() {



            PlaybackService service = PlaybackService.instance;



            return CineConnect.get(MainActivity.this).snapshot();



        }



        @JavascriptInterface public void appReady() {
            runOnUiThread(() -> {
                if (startupSplash != null) {
                    startupSplash.dismiss();
                    startupSplash = null;
                }
            });
        }

        @JavascriptInterface public void ready() {



            publishState();



            if (!visitorWarmed.compareAndSet(false, true) || network.isShutdown()) return;



            try { network.execute(() -> {



                try {



                    StreamResolver.warm(() -> network.isShutdown() || Thread.currentThread().isInterrupted(), connection -> {



                        requests.put("visitor-warm", connection);



                        if (network.isShutdown()) connection.disconnect();



                    });



                } finally {



                    HttpURLConnection connection = requests.remove("visitor-warm");



                    if (connection != null) connection.disconnect();



                }



            }); } catch (RejectedExecutionException ignored) { /* Activity is closing. */ }



        }



        @JavascriptInterface public void sleepTimer(double minutes, boolean endOfSong) {



            runOnUiThread(() -> { if (PlaybackService.instance != null) PlaybackService.instance.sleepTimer(minutes, endOfSong); else emit("player", PlaybackService.idleSnapshot()); });



        }



        @JavascriptInterface public String authTokens() { return AuthStore.read(MainActivity.this).toString(); }

        @JavascriptInterface public void saveAuthTokens(String json) {
            AuthStore.write(MainActivity.this, json);
            CineConnect.get(MainActivity.this).accountChanged();
        }

        @JavascriptInterface public void clearAuthTokens() {
            AuthStore.clear(MainActivity.this);
            CineConnect.get(MainActivity.this).accountChanged();
        }

        @JavascriptInterface public String connectSnapshot() { return CineConnect.get(MainActivity.this).devices(); }

        @JavascriptInterface public void selectPlaybackDevice(String id) { CineConnect.get(MainActivity.this).transfer(id); }

        @JavascriptInterface public void setSystemBars(String color, boolean lightIcons) {



            if (color == null || !color.matches("#[0-9A-Fa-f]{6}")) return;



            runOnUiThread(() -> {



                try {



                    int background = Color.parseColor(color);



                    getSharedPreferences("cine_appearance", MODE_PRIVATE).edit().putInt("background", background).apply();



                    if (Build.VERSION.SDK_INT >= 31) {



                        int splashTheme = R.style.CineSplashPink;
                        if("tv".equals(BuildConfig.CINE_PLATFORM))splashTheme = background==Color.parseColor("#071F19") ? R.style.CineTvSplashGreen
                            : background==Color.parseColor("#F2F0EC") ? R.style.CineTvSplashLight
                            : background==Color.parseColor("#101112") ? R.style.CineTvSplashDark : R.style.CineTvSplashPink;



                        getSplashScreen().setSplashScreenTheme(splashTheme);



                    }



                    getWindow().getDecorView().setBackgroundColor(background);



                    if (web != null) web.setBackgroundColor(background);



                    getWindow().setStatusBarColor(background);



                    getWindow().setNavigationBarColor(background);



                    if (Build.VERSION.SDK_INT >= 30) {



                        WindowInsetsController controller = getWindow().getInsetsController();



                        int appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;



                        if (controller != null) controller.setSystemBarsAppearance(lightIcons ? appearance : 0, appearance);



                    } else {



                        int flags = getWindow().getDecorView().getSystemUiVisibility();



                        flags = lightIcons ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR



                            : flags & ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);



                        getWindow().getDecorView().setSystemUiVisibility(flags);



                    }



                } catch (Exception ignored) {}



            });



        }



        @JavascriptInterface public boolean isWifiConnected() {



            return DownloadService.isWifiConnected(MainActivity.this);



        }



        @JavascriptInterface public String musicNotificationState() { return NotificationHub.state(MainActivity.this).toString(); }
        @JavascriptInterface public void configureMusicNotification(String name,boolean enabled) {
            NotificationHub.configure(MainActivity.this,name,enabled);
            if(enabled)runOnUiThread(()->requestNotifications());
        }
        @JavascriptInterface public void notificationArtists(String json) { NotificationHub.artists(MainActivity.this,json); }
        @JavascriptInterface public void refreshMusicNotifications() {
            new Thread(()->{NotificationHub.check(MainActivity.this);emit("musicNotifications",NotificationHub.state(MainActivity.this));},"cine-activity-check").start();
        }
        @JavascriptInterface public boolean consumeNotificationOpen() {
            Intent intent=getIntent();if(intent==null||!intent.getBooleanExtra("cine_notifications",false))return false;
            intent.removeExtra("cine_notifications");return true;
        }
        @JavascriptInterface public void openNotificationSettings() {



            runOnUiThread(() -> {



                Intent intent = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)



                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());



                try { startActivity(intent); }
                catch (Exception unavailable) {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))); }
                    catch (Exception missing) { emit("systemSettingsError",Events.json("message","This TV does not expose notification settings for apps.")); }
                }



            });



        }



        @JavascriptInterface public boolean configureEqualizer(boolean enabled, String bandsJson) {



            try {



                org.json.JSONArray values = new org.json.JSONArray(bandsJson);



                if (values.length() != 5) return false;



                int[] bands = new int[5]; for (int i = 0; i < bands.length; i++) bands[i] = Math.max(-12, Math.min(12, values.getInt(i)));



                FutureTask<Boolean> apply = new FutureTask<>(() -> PlaybackService.instance == null || PlaybackService.instance.configureEqualizer(enabled, bands));



                runOnUiThread(apply);



                if (!apply.get(2, TimeUnit.SECONDS)) return false;



                getSharedPreferences("cine_audio", MODE_PRIVATE).edit().putBoolean("eq_enabled", enabled).putString("eq_bands", values.toString()).apply();



                return true;



            } catch (Exception ignored) { return false; }



        }



        @JavascriptInterface public void openMediaOutputPanel() {



            runOnUiThread(() -> {



                try { startActivity(new Intent("android.settings.panel.action.MEDIA_OUTPUT")); }



                catch (Exception ignored) { try { startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Exception ignoredAgain) {} }



            });



        }



        @JavascriptInterface public void background() { runOnUiThread(() -> moveTaskToBack(true)); }



        @JavascriptInterface public void openExternal(String url) { openExternalUrl(url); }



        @JavascriptInterface public String consumeTvLink() {
            String link = pendingTvLink; pendingTvLink = ""; return link;
        }
        @JavascriptInterface public boolean hasTvVoice() {
            return isTvDevice() && tvVoiceIntent().resolveActivity(getPackageManager()) != null;
        }
        @JavascriptInterface public void startTvVoice() {
            if (!isTvDevice()) return;
            runOnUiThread(() -> {
                try { startActivityForResult(tvVoiceIntent(), TV_VOICE); }
                catch (android.content.ActivityNotFoundException ignored) {}
            });
        }
        @JavascriptInterface public void showTvKeyboard() {
            if (!isTvDevice()) return;
            runOnUiThread(() -> {
                if (web != null) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .showSoftInput(web, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }
        @JavascriptInterface public void hideTvKeyboard() {
            if (!isTvDevice()) return;
            runOnUiThread(() -> {
                if (web != null) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(web.getWindowToken(), 0);
            });
        }
        @JavascriptInterface public void keepTvScreenOn(boolean enabled) {
            if (!isTvDevice()) return;
            runOnUiThread(() -> {
                if (enabled) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
        @JavascriptInterface public String consumeSongLink() { String id=pendingSongLink; pendingSongLink=""; return id; }
        @JavascriptInterface public boolean consumePlayerOpen() { boolean pending = pendingPlayerOpen; pendingPlayerOpen = false; return pending; }



        @JavascriptInterface public void share(String text) {



            if (text == null || text.length() > 16_384) return;



            runOnUiThread(() -> {



                try { startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share")); }



                catch (Exception ignored) {}



            });



        }



        @JavascriptInterface public void saveTextFile(String requestId, String fileName, String mimeType, String text) {



            if (requestId == null || requestId.isEmpty() || text == null) return;



            if (text.length() > 8_000_000) { emit("fileSave", Events.json("id", requestId, "error", "The backup is too large to save.")); return; }



            runOnUiThread(() -> {



                if (saveFileRequestId != null) { emit("fileSave", Events.json("id", requestId, "error", "Another file is already being saved.")); return; }



                String name = fileName == null ? "" : fileName.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();



                if (name.isEmpty()) name = "cine-playlists.json"; else if (name.length() > 120) name = name.substring(0, 120);



                String type = mimeType != null && mimeType.matches("[A-Za-z0-9.+-]+/[A-Za-z0-9.+-]+") ? mimeType : "application/octet-stream";



                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)



                    .setType(type).putExtra(Intent.EXTRA_TITLE, name);



                try { saveFileRequestId = requestId; saveFileContent = text; startActivityForResult(intent, SAVE_FILE); }



                catch (Exception error) { saveFileRequestId = null; saveFileContent = null; emit("fileSave", Events.json("id", requestId, "error", "The file picker could not be opened.")); }



            });



        }



        @JavascriptInterface public String getAppShareLink() {

            // Return the web-based sharing link that will redirect to app or store

            return "https://cinemusic.web.app/download";

        }



        @JavascriptInterface public String getSongShareLink(String songId) {

            if (songId == null || !songId.matches("[a-zA-Z0-9_-]{11}")) return null;

            return "https://cinemusic.web.app/song/" + songId;

        }



        @JavascriptInterface public boolean isTv() {

            return isTvDevice();

        }



        @JavascriptInterface public String appVersion() {

            return BuildConfig.VERSION_NAME;

        }



        @JavascriptInterface public boolean isAppInstalled() {

            return true; // This method is always called from within the app

        }



        @JavascriptInterface public boolean isLabBuild() {return BuildConfig.CINE_LAB;}
        @JavascriptInterface public void checkForUpdates() {
            if(BuildConfig.CINE_LAB){runOnUiThread(()->android.widget.Toast.makeText(MainActivity.this,"Private Lab build. Updates are provided directly for testing.",android.widget.Toast.LENGTH_LONG).show());return;}

            runOnUiThread(() -> {

                try {

                    startActivity(new Intent(MainActivity.this, UpdateActivity.class));

                } catch (Exception ignored) {}

            });

        }



        @JavascriptInterface public void autoCheckForUpdates() {
            if(BuildConfig.CINE_LAB)return;

            new Thread(() -> {

                try {

                    JSONObject data = UpdateActivity.fetchManifest();

                    long available = data.getLong("versionCode");

                    android.content.pm.PackageInfo installedInfo = getPackageManager().getPackageInfo(getPackageName(), 0);

                    long installed = Build.VERSION.SDK_INT >= 28 ? installedInfo.getLongVersionCode() : installedInfo.versionCode;

                    if (available <= installed) return;

                    long dismissed = getSharedPreferences("cine_updates", MODE_PRIVATE).getLong("dismissed_update", 0);

                    if (dismissed >= available) return;

                    String version = data.optString("version", "");

                    String notes = data.optString("releaseNotes", "");

                    runOnUiThread(() -> {

                        if (isFinishing() || isDestroyed()) return;

                        new AlertDialog.Builder(MainActivity.this)

                            .setTitle("Update Cine music")

                            .setMessage("Version " + version + " is available." + (notes.isEmpty() ? "" : "\n\n" + notes))

                            .setNegativeButton("Later", (dialog, which) -> getSharedPreferences("cine_updates", MODE_PRIVATE).edit().putLong("dismissed_update", available).apply())

                            .setPositiveButton("Update", (dialog, which) -> {

                                try { startActivity(new Intent(MainActivity.this, UpdateActivity.class).setAction("available")); } catch (Exception ignored) {}

                            }).show();

                    });

                } catch (Exception ignored) {}

            }, "cine-auto-update").start();

        }



        @JavascriptInterface public void queue(String json, boolean shuffle, String repeat) {



            runOnUiThread(() -> {



                try { CineConnect.get(MainActivity.this).queue(json, shuffle, repeat); }



                catch (Exception ignored) {}



            });



        }



        @JavascriptInterface public void request(String id, String optionsJson) {



            if (id.length() > 128 || optionsJson.length() > 2_000_000 || !pending.add(id)) return;



            network.execute(() -> {



                HttpURLConnection connection = null;



                try {



                    JSONObject options = new JSONObject(optionsJson);



                    connection = connection(options.getString("url")); requests.put(id, connection);



                    if (!pending.contains(id)) throw new InterruptedIOException("Request cancelled");



                    String method = options.optString("method", "GET");



                    if (!Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD").contains(method)) throw new IOException("Unsupported request method");



                    connection.setRequestMethod(method);



                    JSONObject headers = options.optJSONObject("headers");



                    if (headers != null) for (Iterator<String> it = headers.keys(); it.hasNext();) {



                        String name = it.next();



                        if (name.equalsIgnoreCase("host") || name.equalsIgnoreCase("content-length") || name.equalsIgnoreCase("connection")) continue;



                        connection.setRequestProperty(name.equalsIgnoreCase("x-liner-user-agent") ? "User-Agent" : name, headers.getString(name));



                    }



                    String host = connection.getURL().getHost();
                    if(host.equals("firebasevertexai.googleapis.com")||host.equals("firebaseappcheck.googleapis.com")||host.equals("firebaseinstallations.googleapis.com"))DjAttestation.attachAndroidHeaders(MainActivity.this,connection);



                    if (host.endsWith("youtube.com") || host.endsWith("googlevideo.com")) {



                        String origin = host.equals("www.youtube.com") ? "https://www.youtube.com" : "https://music.youtube.com";



                        connection.setRequestProperty("Origin", origin); connection.setRequestProperty("Referer", origin + "/");



                    }



                    if (options.has("body") && !method.equals("GET") && !method.equals("HEAD")) {



                        connection.setDoOutput(true);



                        try (OutputStream output = connection.getOutputStream()) { output.write(options.getString("body").getBytes(StandardCharsets.UTF_8)); }



                    }



                    int status = connection.getResponseCode();



                    InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();



                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();



                    if (input != null) try (InputStream stream = input) {



                        byte[] buffer = new byte[16 * 1024]; int read;



                        while ((read = stream.read(buffer)) != -1) {



                            if (!pending.contains(id)) throw new InterruptedIOException("Request cancelled");



                            if (bytes.size() + read > 8_000_000) throw new IOException("Response is too large");



                            bytes.write(buffer, 0, read);



                        }



                    }



                    JSONObject responseHeaders = new JSONObject();



                    for (Map.Entry<String, List<String>> entry : connection.getHeaderFields().entrySet()) {



                        if (entry.getKey() != null) responseHeaders.put(entry.getKey(), String.join(", ", entry.getValue()));



                    }



                    emit("http", Events.json("id", id, "status", status, "headers", responseHeaders,



                        "body", android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP)));



                } catch (Exception error) { emit("http", Events.json("id", id, "error", error.getMessage() == null ? "Network request failed" : error.getMessage())); }



                finally { pending.remove(id); requests.remove(id); if (connection != null) connection.disconnect(); }



            });



        }



        @JavascriptInterface public void cancel(String id) {



            pending.remove(id); HttpURLConnection connection = requests.remove(id); if (connection != null) connection.disconnect();



        }



        @JavascriptInterface public void play(String json) {



            runOnUiThread(() -> {



                try {



                    new JSONObject(json).getString("id");



                    requestNotifications();



                    CineConnect.get(MainActivity.this).play(json);



                } catch (Exception error) { emit("playerError", Events.json("message", "Could not start playback")); }



            });



        }



        @JavascriptInterface public void djLyricWindows(String id,String json){if(id!=null&&id.length()<=128&&json!=null&&json.length()<12000)CineConnect.get(MainActivity.this).lyrics(id,json);}

        @JavascriptInterface public void control(String action, double value) {



            if (!Arrays.asList("pause", "resume", "seek", "next", "previous", "stop", "setcrossfade", "setgapless", "setquality", "cue", "cuenext", "mixposition", "mixresume", "mixstyle", "djvolume", "djvoice").contains(action)) return;



            runOnUiThread(() -> {



                if (!CineConnect.get(MainActivity.this).route(action, value) && PlaybackService.instance != null) PlaybackService.instance.commandLocal(action, value);



            });



        }



        @JavascriptInterface public String downloads() { return isTvDevice() ? "[]" : new OfflineVault(MainActivity.this).list().toString(); }



        @JavascriptInterface public String appIcon() { return LauncherIcons.get(MainActivity.this); }
        @JavascriptInterface public boolean isNetworkConnected() { try{android.net.ConnectivityManager manager=getSystemService(android.net.ConnectivityManager.class);android.net.NetworkCapabilities active=manager==null?null:manager.getNetworkCapabilities(manager.getActiveNetwork());return active!=null&&active.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);}catch(Exception unavailable){return false;} }
        @JavascriptInterface public void openScreensaverSettings() { runOnUiThread(()->{try{startActivity(new Intent(android.provider.Settings.ACTION_DREAM_SETTINGS));}catch(Exception unavailable){emit("systemSettingsError",Events.json("message","Open your TV system settings and choose Cine music playback under Screensaver."));}}); }
        @JavascriptInterface public void openDjVoiceSettings(){runOnUiThread(()->{try{startActivity(new Intent("com.android.settings.TTS_SETTINGS"));}catch(Exception error){try{startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}catch(Exception ignored){}}});}
        @JavascriptInterface public void selectDjVoice(String language,String name){if(name!=null)DjSpeech.get(MainActivity.this).chooseVoice(language,name);}
        @JavascriptInterface public String djNaturalKey(String text,String language,String voice){return DjSpeech.get(MainActivity.this).naturalKey(text,language,voice);}
        @JavascriptInterface public boolean hasDjNatural(String key){return DjSpeech.get(MainActivity.this).hasNatural(key);}
        @JavascriptInterface public void djNaturalChunk(String key,String part,boolean last){DjSpeech.get(MainActivity.this).naturalChunk(key,part,last);}
        @JavascriptInterface public void previewDjNatural(String id,String key,double volume){DjSpeech.get(MainActivity.this).previewNatural(id,key,volume);}
        @JavascriptInterface public String djLevels(){PlaybackService service=PlaybackService.instance;return service==null?"{}":service.djLevels();}
        @JavascriptInterface public String djVoiceInfo() { return DjSpeech.get(MainActivity.this).info().toString(); }
        @JavascriptInterface public void requestDjAttestation(String id) { if(id!=null && id.length()<100)runOnUiThread(()->DjAttestation.request(MainActivity.this,id)); }
        @JavascriptInterface public String djFirebaseOptions() { return Events.json("apiKey",BuildConfig.CINE_DJ_API_KEY,"appId",BuildConfig.CINE_DJ_APP_ID,"androidAppId",BuildConfig.CINE_DJ_APP_ID,"projectId",BuildConfig.CINE_DJ_PROJECT_ID).toString(); }
        @JavascriptInterface public void speakDj(String id, String text, String language) { if(id!=null&&id.length()<100&&("en".equals(language)||"sw".equals(language)))DjSpeech.get(MainActivity.this).speak(id,text,language); }
        @JavascriptInterface public void speakDjAtVolume(String id,String text,String language,double volume) {if(id!=null&&id.length()<100&&Double.isFinite(volume)&&("en".equals(language)||"sw".equals(language)))DjSpeech.get(MainActivity.this).speak(id,text,language,(float)volume,null);}
        @JavascriptInterface public void stopDjVoice() { DjSpeech.stopIfActive(); }
        @JavascriptInterface public void artistArtwork(String id,String url){
            if(isTvDevice()||id==null||id.length()>128||url==null||url.length()>2048)return;
            try{java.net.URI address=new java.net.URI(url);String host=address.getHost();if(!"https".equals(address.getScheme())||address.getUserInfo()!=null||host==null||!(host.endsWith(".googleusercontent.com")||host.endsWith(".ggpht.com")))return;
                runOnUiThread(()->{if(PlaybackService.instance!=null)PlaybackService.instance.artistArtwork(id,url);});
            }catch(Exception ignored){}
        }
        @JavascriptInterface public boolean hasDjVoiceInput() { return tvVoiceIntent().resolveActivity(getPackageManager()) != null; }
        @JavascriptInterface public void listenDj(String language) { runOnUiThread(()->{try{startActivityForResult(tvVoiceIntent().putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT,"Tell Dj Cine what you would like to hear").putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,"sw".equals(language)?"sw-TZ":"en-US"),7421);}catch(Exception ignored){emit("djVoiceCancelled",Events.json());}}); }
        @JavascriptInterface public boolean setAppIcon(String name) { return LauncherIcons.set(MainActivity.this, name); }
        @JavascriptInterface public String downloadJobs() { return isTvDevice() ? "[]" : DownloadService.jobs(MainActivity.this).toString(); }



        @JavascriptInterface public void configureDownloads(boolean wifiOnly) {



            getSharedPreferences("cine_downloads", MODE_PRIVATE).edit().putBoolean("wifi_only", wifiOnly).apply();



            runOnUiThread(() -> { if (DownloadService.instance != null) DownloadService.instance.enforceWifi(); });



        }



        @JavascriptInterface public void cancelDownload(String id) { DownloadService.cancel(MainActivity.this, id, false); }



        @JavascriptInterface public void pauseDownload(String id) { DownloadService.cancel(MainActivity.this, id, true); }
        @JavascriptInterface public void prioritizeDownload(String id) { DownloadService.prioritize(MainActivity.this, id); }
        @JavascriptInterface public boolean requestMusicWidget() {
            android.appwidget.AppWidgetManager manager = android.appwidget.AppWidgetManager.getInstance(MainActivity.this);
            if (!manager.isRequestPinAppWidgetSupported()) return false;
            runOnUiThread(() -> {
                try { manager.requestPinAppWidget(new android.content.ComponentName(MainActivity.this, MusicWidgetProvider.class), null, null); }
                catch (Exception ignored) { Events.send(MainActivity.this, "widgetError", Events.json("message", "Add Cine music from your launcher's Widgets menu.")); }
            });
            return true;
        }



        @JavascriptInterface public void resumeDownload(String id) {



            String track = DownloadService.resumableTrack(MainActivity.this, id);



            if (track != null) startDownload(track, true);



        }



        @JavascriptInterface public void downloadMany(String tracksJson) { startDownloads(tracksJson, false); }
        @JavascriptInterface public void resumeDownloads(String idsJson) {
            try { startDownloads(DownloadService.resumableTracks(MainActivity.this, new org.json.JSONArray(idsJson)).toString(), true); }
            catch (Exception error) { emit("downloadError", Events.json("message", "Could not resume downloads.")); }
        }
        @JavascriptInterface public void pauseAllDownloads() { network.execute(() -> DownloadService.pauseAll(MainActivity.this)); }

        @JavascriptInterface public void download(String trackJson) {



            startDownload(trackJson, false);



        }



        @JavascriptInterface public void removeDownload(String id) {



            DownloadService.cancel(MainActivity.this, id, false);



            network.execute(() -> {



                try {



                    OfflineVault vault = new OfflineVault(MainActivity.this); vault.remove(id); DownloadService.forget(MainActivity.this, id);



                    emit("downloads", Events.json("items", vault.list())); emit("downloadJobs", Events.json("items", DownloadService.jobs(MainActivity.this)));



                }



                catch (Exception error) { emit("downloadError", Events.json("id", id, "message", "Could not remove this download")); }



            });



        }



    }



    private void startGoogleSignIn(String id, String clientId, String nonce) {



        if (id == null || !id.matches("[A-Za-z0-9_-]{1,128}")) return;



        if (web == null || web.getUrl() == null || !web.getUrl().startsWith(ORIGIN + "/") || isFinishing()) return;



        if (clientId == null || clientId.length() > 512 || !clientId.matches("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com")) {



            emit("googleAuth", Events.json("id", id, "error", "Google sign-in needs a configured Web OAuth client ID (googleWebClientId).")); return;



        }



        if (nonce == null || !nonce.matches("[A-Za-z0-9_-]{16,256}")) {



            emit("googleAuth", Events.json("id", id, "error", "Google sign-in requires a cryptographic nonce.")); return;



        }



        if (googleRequestId != null) {



            emit("googleAuth", Events.json("id", id, "error", "A Google sign-in request is already in progress.")); return;



        }



        googleRequestId = id;



        CancellationSignal signal = new CancellationSignal(); googleCancellation = signal;



        googleTimeout = () -> { finishGoogleSignIn(id, null, "Google sign-in timed out. Please try again.", false); signal.cancel(); };



        googleHandler.postDelayed(googleTimeout, 120_000);



        try {



            if (Build.VERSION.SDK_INT < 34) { startCompatGoogleSignIn(id, clientId, nonce, signal); return; }



            android.credentials.CredentialManager manager = getSystemService(android.credentials.CredentialManager.class);



            if (manager == null) { finishGoogleSignIn(id, null, "A Google credential provider is not available on this device.", false); return; }



            String prefix = "com.google.android.libraries.identity.googleid.";



            String type = prefix + "TYPE_GOOGLE_ID_TOKEN_CREDENTIAL";



            // Matches the cached Google ID SDK's GetGoogleIdOption bundle contract.



            Bundle data = new Bundle();



            data.putString(prefix + "BUNDLE_KEY_SERVER_CLIENT_ID", clientId);



            data.putString(prefix + "BUNDLE_KEY_NONCE", nonce);



            data.putBoolean(prefix + "BUNDLE_KEY_FILTER_BY_AUTHORIZED_ACCOUNTS", false);



            data.putBoolean(prefix + "BUNDLE_KEY_REQUEST_VERIFIED_PHONE_NUMBER", false);



            data.putBoolean(prefix + "BUNDLE_KEY_AUTO_SELECT_ENABLED", false);



            android.credentials.CredentialOption option = new android.credentials.CredentialOption.Builder(type, data, new Bundle(data))



                .setIsSystemProviderRequired(false).build();



            android.credentials.GetCredentialRequest request = new android.credentials.GetCredentialRequest.Builder(new Bundle()).addCredentialOption(option).build();



            manager.getCredential(this, request, signal, getMainExecutor(), new OutcomeReceiver<android.credentials.GetCredentialResponse, android.credentials.GetCredentialException>() {



                @Override public void onResult(android.credentials.GetCredentialResponse response) {



                    try {



                        android.credentials.Credential credential = response.getCredential();



                        String token = type.equals(credential.getType()) ? credential.getData().getString(prefix + "BUNDLE_KEY_ID_TOKEN") : null;



                        if (token == null || token.isEmpty() || token.length() > 32_768) { finishGoogleSignIn(id, null, "Google did not return a valid ID token.", false); return; }



                        finishGoogleSignIn(id, token, null, false);



                    } catch (RuntimeException error) { finishGoogleSignIn(id, null, "The Google credential provider returned an invalid response.", false); }



                }



                @Override public void onError(android.credentials.GetCredentialException error) {



                    boolean cancelled = android.credentials.GetCredentialException.TYPE_USER_CANCELED.equals(error.getType());



                    String message = android.credentials.GetCredentialException.TYPE_NO_CREDENTIAL.equals(error.getType())



                        ? "No Google credential is available. Enable a Google credential provider, add a Google account, and check the OAuth configuration."



                        : "Google sign-in failed. Check Google Play services, the Web OAuth client ID, and this app's Android signing configuration.";



                    if (android.credentials.GetCredentialException.TYPE_INTERRUPTED.equals(error.getType())) message = "Google sign-in was interrupted. Please try again.";



                    finishGoogleSignIn(id, null, cancelled ? null : message, cancelled);



                }



            });



        } catch (Exception | LinkageError error) {



            finishGoogleSignIn(id, null, "Google sign-in is unavailable. Check the device's Google credential provider and OAuth configuration.", false);



        }



    }



    private void startCompatGoogleSignIn(String id, String clientId, String nonce, CancellationSignal signal) {



        com.google.android.libraries.identity.googleid.GetGoogleIdOption option = new com.google.android.libraries.identity.googleid.GetGoogleIdOption.Builder()



            .setServerClientId(clientId).setNonce(nonce).setFilterByAuthorizedAccounts(false).setAutoSelectEnabled(false).build();



        androidx.credentials.GetCredentialRequest request = new androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(option).build();



        androidx.credentials.CredentialManager.create(this).getCredentialAsync(this, request, signal, command -> googleHandler.post(command),



            new androidx.credentials.CredentialManagerCallback<androidx.credentials.GetCredentialResponse, androidx.credentials.exceptions.GetCredentialException>() {



                @Override public void onResult(androidx.credentials.GetCredentialResponse response) {



                    try {



                        androidx.credentials.Credential credential = response.getCredential();



                        if (!com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {



                            finishGoogleSignIn(id, null, "Google did not return an ID token credential.", false); return;



                        }



                        String token = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();



                        if (token.isEmpty() || token.length() > 32_768) { finishGoogleSignIn(id, null, "Google did not return a valid ID token.", false); return; }



                        finishGoogleSignIn(id, token, null, false);



                    } catch (RuntimeException error) { finishGoogleSignIn(id, null, "The Google credential provider returned an invalid response.", false); }



                }



                @Override public void onError(androidx.credentials.exceptions.GetCredentialException error) {



                    boolean cancelled = error instanceof androidx.credentials.exceptions.GetCredentialCancellationException;



                    String message = error instanceof androidx.credentials.exceptions.NoCredentialException



                        ? "No Google credential is available. Add a Google account and check the OAuth configuration."



                        : "Google sign-in failed. Check Google Play services, the Web OAuth client ID, and this app's Android signing configuration.";



                    if (error instanceof androidx.credentials.exceptions.GetCredentialProviderConfigurationException) message = "A Google credential provider is unavailable. Enable or update Google Play services and try again.";



                    if (error instanceof androidx.credentials.exceptions.GetCredentialInterruptedException) message = "Google sign-in was interrupted. Please try again.";



                    finishGoogleSignIn(id, null, cancelled ? null : message, cancelled);



                }



            });



    }



    private void finishGoogleSignIn(String id, String token, String error, boolean cancelled) {



        if (!id.equals(googleRequestId)) return;



        if (googleTimeout != null) googleHandler.removeCallbacks(googleTimeout);



        googleRequestId = null; googleCancellation = null; googleTimeout = null;



        if (web != null && web.getUrl() != null && web.getUrl().startsWith(ORIGIN + "/")) {



            emit("googleAuth", Events.json("id", id, "idToken", token, "error", error, "cancelled", cancelled));



        }



    }



    private void startDownloads(String tracksJson, boolean resume) {
        if (isTvDevice()) return;
        if (tracksJson == null || tracksJson.length() > 524288) { emit("downloadError", Events.json("message", "Download selection is too large. Select fewer songs.")); return; }
        runOnUiThread(() -> {
            try {
                requestNotifications();
                startForegroundService(new Intent(MainActivity.this, DownloadService.class).putExtra("tracks", tracksJson).putExtra("resume", resume));
            } catch (Exception error) { emit("downloadError", Events.json("message", "Could not start downloads. Try again.")); }
        });
    }

    private void startDownload(String trackJson, boolean resume) {
        if (isTvDevice()) return;



        if (trackJson == null || trackJson.length() > 65_536) return;



        runOnUiThread(() -> {



            try {



                JSONObject track = new JSONObject(trackJson);



                String id = track.getString("id"); if (id.isEmpty() || id.length() > 256) return;



                requestNotifications();



                startForegroundService(new Intent(MainActivity.this, DownloadService.class).putExtra("track", trackJson).putExtra("resume", resume));



            } catch (Exception error) { emit("downloadError", Events.json("message", "Could not start this download")); }



        });



    }



    private void requestNotifications() {



        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {



            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 42);



        }



    }



    private void dispatchBack() {



        if (web == null) { moveTaskToBack(true); return; }



        web.evaluateJavascript("window.dispatchEvent(new Event('cine:back',{cancelable:true}))", result -> {



            if (!"false".equals(result)) moveTaskToBack(true);



        });



    }



    private boolean isTvDevice() {
        if ("tv".equals(BuildConfig.CINE_PLATFORM)) return true;
        if ("mobile".equals(BuildConfig.CINE_PLATFORM)) return false;

        android.app.UiModeManager uiModeManager = (android.app.UiModeManager) getSystemService(UI_MODE_SERVICE);

        boolean tvMode = uiModeManager != null && uiModeManager.getCurrentModeType() == android.content.res.Configuration.UI_MODE_TYPE_TELEVISION;

        boolean leanback = getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);

        return tvMode || leanback;

    }



    private Intent tvVoiceIntent() {
        return new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search Cine Music");
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {

        if (isTvDevice() && event.getAction() == KeyEvent.ACTION_DOWN) {
            if (Build.VERSION.SDK_INT >= 30 && web != null && web.getRootWindowInsets() != null
                && web.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime())) {
                int code = event.getKeyCode();
                if (code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_BACK || (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    return super.dispatchKeyEvent(event);
                }
            }

            int code = event.getKeyCode();

            String tvKey = null;

            switch (code) {

                case KeyEvent.KEYCODE_DPAD_UP: tvKey = "up"; break;

                case KeyEvent.KEYCODE_DPAD_DOWN: tvKey = "down"; break;

                case KeyEvent.KEYCODE_DPAD_LEFT: tvKey = "left"; break;

                case KeyEvent.KEYCODE_DPAD_RIGHT: tvKey = "right"; break;

                case KeyEvent.KEYCODE_DPAD_CENTER:

                case KeyEvent.KEYCODE_ENTER:

                case KeyEvent.KEYCODE_NUMPAD_ENTER: tvKey = "enter"; break;

                case KeyEvent.KEYCODE_BACK: tvKey = "back"; break;

                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: tvKey = "play_pause"; break;

                case KeyEvent.KEYCODE_MEDIA_PLAY: tvKey = "play"; break;

                case KeyEvent.KEYCODE_MEDIA_PAUSE: tvKey = "pause"; break;

                case KeyEvent.KEYCODE_MEDIA_NEXT: tvKey = "next"; break;

                case KeyEvent.KEYCODE_MEDIA_PREVIOUS: tvKey = "previous"; break;

            }

            if (tvKey != null) {
                if (code == KeyEvent.KEYCODE_BACK && event.getRepeatCount() > 0) return true;
                if ("enter".equals(tvKey) && event.getRepeatCount() > 0) return true;

                final String key = tvKey;

                if (web != null) {

                    web.post(() -> {
                        if (web == null) return;
                        web.evaluateJavascript("window.__cineTvKey?.(" + JSONObject.quote(key) + ")", result -> {
                            if ("back".equals(key) && !"true".equals(result)) moveTaskToBack(true);
                        });
                    });

                }

                return true;

            }

        }

        return super.dispatchKeyEvent(event);

    }



    @Override public void onBackPressed() { dispatchBack(); }



    // Keep Android's original uncaught-exception handler. Looking it up from
    // inside a replacement handler recursively calls that replacement.

    @Override protected void onStart() {
        super.onStart();
        CineConnect.get(this).foreground(true);
    }

    @Override protected void onStop() {
        CineConnect.get(this).foreground(false);
        super.onStop();
    }

    @Override protected void onDestroy() {



        googleRequestId = null; googleHandler.removeCallbacksAndMessages(null);



        if (googleCancellation != null) { googleCancellation.cancel(); googleCancellation = null; }



        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);



        if (fileChooser != null) { fileChooser.onReceiveValue(null); fileChooser = null; }



        unregisterReceiver(events); pending.clear(); for (HttpURLConnection value : requests.values()) value.disconnect(); network.shutdownNow();



        if (web != null) { web.removeJavascriptInterface("CineAndroid"); web.destroy(); web = null; }



        super.onDestroy();



    }



}



