package com.diamon.ptc.remote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.diamon.ptc.R;
import com.diamon.ptc.pro.ProPassManager;

/**
 * Servicio en primer plano que mantiene viva la sesión SSH + ACP.
 *
 * <p>Google Play exige un Foreground Service con notificación visible para
 * trabajo en segundo plano de larga duración. Aquí el tipo es {@code dataSync}
 * porque la tarea es transferir archivos del proyecto; no se ejecutan binarios
 * descargados dentro del proceso Android.
 */
public final class RemoteAgentService extends Service {
    private static final String CHANNEL_ID = "remote_agent";
    private static final int NOTIFICATION_ID = 0x43504943; // "CPIC"

    private static final String ACTION_CONNECT = "com.diamon.ptc.remote.action.CONNECT";
    private static final String ACTION_DISCONNECT = "com.diamon.ptc.remote.action.DISCONNECT";
    private static final String ACTION_SYNC = "com.diamon.ptc.remote.action.SYNC";
    private static final String EXTRA_PROFILE_ID = "profile_id";
    /** Cada cuánto se comprueba si el pase Pro temporal sigue vigente. */
    private static final long PRO_WATCH_INTERVAL_MS = 5000L;

    private RemoteAgentController controller;
    private RemoteAgentRuntime.Listener notificationListener;
    /** Evita volver a publicar la notificación mientras el servicio se apaga. */
    private volatile boolean stopping = false;
    private final Handler proHandler = new Handler(Looper.getMainLooper());
    private final Runnable proWatcher = new Runnable() {
        @Override
        public void run() {
            if (controller == null) {
                return;
            }
            if (ProPassManager.isProActive(RemoteAgentService.this)
                    || RemoteAgentRuntime.get().isAgentBusy()) {
                // Con el agente trabajando no se corta la sesión: se vuelve a
                // comprobar en el siguiente ciclo hasta que termine el turno.
                proHandler.postDelayed(this, PRO_WATCH_INTERVAL_MS);
                return;
            }
            // El pase expiró: se cierra la sesión y se retira la notificación
            // sin dejar un aviso persistente en la bandeja del sistema.
            handleDisconnect();
        }
    };

    public static void start(Context context, String profileId) {
        Intent intent = new Intent(context, RemoteAgentService.class);
        intent.setAction(ACTION_CONNECT);
        intent.putExtra(EXTRA_PROFILE_ID, profileId);
        ContextCompat.startForegroundService(context, intent);
    }

    public static void stop(Context context) {
        // stopService destruye el servicio, pero la notificación en primer
        // plano puede quedar visible un instante o si el servicio ya no corre.
        // Se cancela explícitamente al desconectar o al expirar el pase Pro.
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
        context.stopService(new Intent(context, RemoteAgentService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        notificationListener = new RemoteAgentRuntime.Listener() {
            @Override
            public void onConnectionState(SshTransport.State state, String message) {
                updateNotification(message);
            }

            @Override
            public void onAgentState(AcpClient.State state, String message) {
                updateNotification(message);
            }

            @Override
            public void onSyncStatus(String message) {
                updateNotification(message);
            }

            @Override
            public void onError(String message, Throwable error) {
                updateNotification(message);
            }
        };
        RemoteAgentRuntime.get().addListener(notificationListener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            // Sin Intent no hay perfil al que reconectar: no tiene sentido que
            // el sistema reinicie el servicio y lo deje sin notificación.
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        switch (intent.getAction()) {
            case ACTION_CONNECT:
                handleConnect(intent.getStringExtra(EXTRA_PROFILE_ID));
                break;
            case ACTION_DISCONNECT:
                // El servicio pudo arrancar solo para desconectar; hay que
                // entrar en primer plano antes de poder detenerlo.
                goForeground(getString(R.string.remote_notification_title));
                handleDisconnect();
                break;
            case ACTION_SYNC:
                goForeground(getString(R.string.remote_notification_title));
                RemoteAgentRuntime.get().syncNow();
                break;
            default:
                goForeground(getString(R.string.remote_notification_title));
                break;
        }
        return START_NOT_STICKY;
    }

    private void handleConnect(String profileId) {
        stopping = false;
        goForeground(getString(R.string.remote_notification_connecting));
        proHandler.removeCallbacks(proWatcher);

        RemoteProfile profile = profileId == null ? null : new RemoteProfileStore(this).find(profileId);
        if (profile == null) {
            updateNotification(getString(R.string.remote_error_profile_missing));
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }

        if (controller != null) {
            controller.shutdown();
            controller = null;
        }
        try {
            controller = new RemoteAgentController(
                    this,
                    profile,
                    new SecureStore(this),
                    new HostKeyStore(this),
                    RemoteAgentRuntime.get().createControllerListener());
        } catch (RuntimeException error) {
            updateNotification(getString(R.string.remote_error_profile_missing));
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        RemoteAgentRuntime.get().bindController(controller);
        proHandler.removeCallbacks(proWatcher);
        proHandler.postDelayed(proWatcher, PRO_WATCH_INTERVAL_MS);
    }

    private void handleDisconnect() {
        stopping = true;
        proHandler.removeCallbacks(proWatcher);
        if (controller != null) {
            controller.shutdown();
            controller = null;
        }
        RemoteAgentRuntime.get().unbindController();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void goForeground(String text) {
        Notification notification = buildNotification(text);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(String text) {
        if (stopping) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(text));
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, RemoteAgentActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent syncIntent = new Intent(this, RemoteAgentService.class);
        syncIntent.setAction(ACTION_SYNC);
        PendingIntent syncAction = PendingIntent.getService(this, 1, syncIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Intent stopIntent = new Intent(this, RemoteAgentService.class);
        stopIntent.setAction(ACTION_DISCONNECT);
        PendingIntent stopAction = PendingIntent.getService(this, 2, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle(getString(R.string.remote_notification_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(0, getString(R.string.remote_notification_sync), syncAction)
                .addAction(0, getString(R.string.remote_notification_disconnect), stopAction)
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.remote_notification_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.remote_notification_channel_description));
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    @Override
    public void onDestroy() {
        stopping = true;
        proHandler.removeCallbacks(proWatcher);
        if (notificationListener != null) {
            RemoteAgentRuntime.get().removeListener(notificationListener);
        }
        if (controller != null) {
            controller.shutdown();
            controller = null;
        }
        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
        RemoteAgentRuntime.get().notifyServiceStopped();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
