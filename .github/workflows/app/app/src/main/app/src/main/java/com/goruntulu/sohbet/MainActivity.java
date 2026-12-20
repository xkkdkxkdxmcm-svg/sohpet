package com.goruntulu.sohbet;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final int REQ_PERM = 1;

    private WebView web;
    private AudioManager audio;
    private Ringtone ringtone;
    private Vibrator vibrator;
    private PermissionRequest pendingPerm;
    private boolean permDialogOpen = false;
    private boolean pageLoaded = false;
    private volatile boolean pageReady = false;
    private boolean retried = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable readyCheck = new Runnable() {
        @Override
        public void run() {
            if (pageReady || web == null) return;
            if (!retried) {
                retried = true;
                web.reload();
                handler.postDelayed(readyCheck, 7000);
            } else {
                Toast.makeText(MainActivity.this,
                        "Sayfa başlatılamadı. Android System WebView / Chrome güncel mi kontrol et.",
                        Toast.LENGTH_LONG).show();
            }
        }
    };

    private void loadPage() {
        if (pageLoaded || web == null) return;
        pageLoaded = true;
        web.loadUrl("https://" + HOST + "/assets/index.html");
        handler.postDelayed(readyCheck, 7000);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        handlePermission(request);
                    }
                });
            }
        });

        web.addJavascriptInterface(new Bridge(), "Android");

        List<String> missing = new ArrayList<String>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA);
        }
        if (!missing.isEmpty()) {
            permDialogOpen = true;
            requestPermissions(missing.toArray(new String[0]), REQ_PERM);
        } else {
            loadPage();
        }
    }

    private String androidPermFor(String resource) {
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) {
            return Manifest.permission.RECORD_AUDIO;
        }
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) {
            return Manifest.permission.CAMERA;
        }
        return null;
    }

    private void grantAllowed(PermissionRequest request) {
        List<String> ok = new ArrayList<String>();
        for (String res : request.getResources()) {
            String p = androidPermFor(res);
            if (p != null && checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) {
                ok.add(res);
            }
        }
        if (ok.isEmpty()) {
            request.deny();
        } else {
            request.grant(ok.toArray(new String[0]));
        }
    }

    private void handlePermission(PermissionRequest request) {
        Uri origin = request.getOrigin();
        if (origin == null || !HOST.equals(origin.getHost())) {
            request.deny();
            return;
        }
        List<String> missing = new ArrayList<String>();
        for (String res : request.getResources()) {
            String p = androidPermFor(res);
            if (p != null && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !missing.contains(p)) {
                missing.add(p);
            }
        }
        if (missing.isEmpty()) {
            grantAllowed(request);
            return;
        }
        pendingPerm = request;
        if (!permDialogOpen) {
            permDialogOpen = true;
            requestPermissions(missing.toArray(new String[0]), REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERM) return;
        permDialogOpen = false;
        if (pendingPerm != null) {
            PermissionRequest r = pendingPerm;
            pendingPerm = null;
            grantAllowed(r);
        }
        loadPage();
    }

    private void stopRingInternal() {
        try {
            if (ringtone != null) {
                ringtone.stop();
                ringtone = null;
            }
        } catch (Exception ignored) {
        }
        try {
            if (vibrator != null) {
                vibrator.cancel();
            }
        } catch (Exception ignored) {
        }
    }

    public class Bridge {

        @JavascriptInterface
        public void callStarted(final boolean speaker) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    audio.setSpeakerphoneOn(speaker);
                    setVolumeControlStream(AudioManager.STREAM_VOICE_CALL);
                }
            });
        }

        @JavascriptInterface
        public void setSpeaker(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    audio.setSpeakerphoneOn(on);
                }
            });
        }

        @JavascriptInterface
        public void callEnded() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    audio.setSpeakerphoneOn(false);
                    audio.setMode(AudioManager.MODE_NORMAL);
                    setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE);
                }
            });
        }

        @JavascriptInterface
        public void startRing() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    stopRingInternal();
                    try {
                        Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                        ringtone = RingtoneManager.getRingtone(MainActivity.this, uri);
                        if (ringtone != null) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                ringtone.setLooping(true);
                            }
                            ringtone.play();
                        }
                    } catch (Exception ignored) {
                    }
                    try {
                        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                        if (vibrator != null) {
                            vibrator.vibrate(new long[]{0, 800, 800}, 0);
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void pageReady() {
            pageReady = true;
        }

        @JavascriptInterface
        public void jsError(final String msg) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, "Hata: " + msg, Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void stopRing() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    stopRingInternal();
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!permDialogOpen) {
            loadPage();
        }
        if (web != null) {
            web.evaluateJavascript("window.onAppResume && window.onAppResume()", null);
        }
    }

    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopRingInternal();
        try {
            audio.setSpeakerphoneOn(false);
            audio.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {
        }
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
