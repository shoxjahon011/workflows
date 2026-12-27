package uz.viki;

import android.app.*;
import android.content.Intent;
import android.hardware.camera2.CameraManager;
import android.media.*;
import android.os.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.*;

public class VikiService extends Service implements RecognitionListener {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechService speech;
    private MediaPlayer player;
    private int oldVolume;
    private long wokeUntil;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "STOP".equals(i.getAction())) { stopRing(); return START_STICKY; }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("viki", "Viki", NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 0,
                new Intent(this, VikiService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "viki")
                .setContentTitle("Viki tinglayapti").setContentText("Signalni to'xtatish uchun bosing")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentIntent(stop).build());
        if (speech == null) {
            StorageService.unpack(this, "model", "model", this::listen, e -> stopSelf());
        }
        return START_STICKY;
    }

    private void listen(Model model) {
        if (speech != null) return;
        try {
            speech = new SpeechService(new Recognizer(model, 16000f), 16000f);
            speech.startListening(this);
        } catch (Exception e) { stopSelf(); }
    }

    private void handle(String json) {
        String s;
        try { s = new JSONObject(json).optString("text"); } catch (Exception e) { return; }
        s = s.toLowerCase().replaceAll("['‘’ʻʼ`]", "");
        if (s.isEmpty()) return;
        boolean name = s.matches("(?s).*(vik+i|vika|wiki|вики).*");
        long now = SystemClock.elapsedRealtime();
        if (!name && now > wokeUntil) return;

        if (s.contains("toxta") || s.contains("boldi")) stopRing();
        else if (s.contains("qayer") || s.contains("belgi") || s.contains("jiringla")) ring();
        else if (s.contains("fonar") || s.contains("chiroq")) torch(!s.contains("ochir"));
        else if (name) { wokeUntil = now + 6000; beep(); return; }
        else return;
        wokeUntil = 0;
    }

    private void beep() {
        new ToneGenerator(AudioManager.STREAM_MUSIC, 80).startTone(ToneGenerator.TONE_PROP_BEEP, 200);
    }

    // Signal "budilnik" kanalida chalinadi: jim rejimda ham eshitiladi
    private void ring() {
        if (player != null) return;
        try {
            AudioManager am = getSystemService(AudioManager.class);
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            player.setDataSource(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
            player.setLooping(true);
            player.prepare();
            player.start();
            handler.postDelayed(this::stopRing, 60000);
        } catch (Exception e) { stopRing(); }
    }

    private void stopRing() {
        handler.removeCallbacksAndMessages(null);
        if (player == null) return;
        player.release();
        player = null;
        getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0);
    }

    private void torch(boolean on) {
        try {
            CameraManager cm = getSystemService(CameraManager.class);
            cm.setTorchMode(cm.getCameraIdList()[0], on);
        } catch (Exception ignored) { }
    }

    @Override public void onResult(String h) { handle(h); }
    @Override public void onFinalResult(String h) { handle(h); }
    @Override public void onPartialResult(String h) { }
    @Override public void onError(Exception e) { stopSelf(); }
    @Override public void onTimeout() { }

    @Override public void onDestroy() {
        stopRing();
        if (speech != null) { speech.stop(); speech.shutdown(); speech = null; }
        super.onDestroy();
    }
}
