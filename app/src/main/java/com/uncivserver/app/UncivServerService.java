package com.uncivserver.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.File;
import java.util.List;

/**
 * Foreground service that hosts the {@link UncivHttpServer} so it keeps running
 * even while the screen is off. Also holds a partial wake lock so the CPU is
 * not suspended while players exchange save files.
 */
public class UncivServerService extends Service {

    public static final String PREFS_NAME = "unciv_server_settings";
    public static final String KEY_PORT = "port";

    private static final String CHANNEL_ID = "unciv_server_channel";
    private static final String WAKELOCK_TAG = "UncivServer:wake";
    private static final int NOTIFICATION_ID = 1;

    private static volatile UncivServerService instance;

    private UncivHttpServer server;
    private PowerManager.WakeLock wakeLock;
    private int port = 8080;

    public static UncivServerService getInstance() {
        return instance;
    }

    public static boolean isServerRunning() {
        UncivServerService service = instance;
        return service != null && service.server != null && service.server.isAlive();
    }

    public static int getPort() {
        UncivServerService service = instance;
        return service != null ? service.port : 8080;
    }

    public static File getStorageDir() {
        UncivServerService service = instance;
        return service != null ? service.server.getStorageDir() : null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        acquireWakeLock();
        startForeground(NOTIFICATION_ID, buildNotification());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        port = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getInt(KEY_PORT, 8080);
        startServerIfNeeded();
        if (server != null) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.notify(NOTIFICATION_ID, buildNotification());
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopServer();
        releaseWakeLock();
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private synchronized void startServerIfNeeded() {
        if (server != null && server.isAlive() && server.getListeningPort() == port) {
            return;
        }
        stopServer();
        File storageDir = new File(getFilesDir(), "MultiplayerFiles");
        try {
            server = new UncivHttpServer(port, storageDir);
            server.start(fi.iki.elonen.NanoHTTPD.SOCKET_READ_TIMEOUT, false);
        } catch (Exception e) {
            server = null;
            android.util.Log.e("UncivServer", "Failed to start server on port " + port, e);
        }
    }

    private synchronized void stopServer() {
        if (server != null) {
            try {
                server.stop();
            } catch (Exception ignored) {
            }
            server = null;
        }
    }

    private void acquireWakeLock() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG);
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire();
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Server status",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shows whether the local Unciv server is running");
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent activityIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, activityIntent,
                PendingIntent.FLAG_IMMUTABLE);

        List<String> urls = NetworkUtils.getServerUrls(port);
        String text = server != null && server.isAlive()
                ? "Running on " + (urls.isEmpty() ? "port " + port : urls.get(0))
                : "Starting on port " + port;

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        return builder
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Unciv Local Server")
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(pendingIntent)
                .build();
    }
}
