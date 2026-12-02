package com.diamon.ptc.pro;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.diamon.ptc.BillingManager;
import com.google.firebase.FirebaseApp;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Pase Pro temporal de 15 minutos para C PIC Compiler.
 *
 * <p>Se activa al completar un anuncio recompensado de AdMob. Mientras está
 * activo elimina todos los anuncios y desbloquea las acciones Conectar y
 * Enviar del agente ACP/SSH. El pase se respalda con una firma SHA-256 en el
 * almacenamiento privado de la app y en Cloud Firestore ({@code pro_passes}),
 * de modo que se recupera tras limpiar datos o reinstalar en el mismo
 * dispositivo.</p>
 */
public final class ProPassManager {

    private static final String TAG = "ProPassManager";

    public static final String PREFS_NAME = "pro_pass_prefs";
    public static final String KEY_EXPIRE_TIME = "pro_pass_expire_time";

    /** Duración del pase gratuito: 15 minutos. */
    public static final long PASS_DURATION_MS = 15 * 60 * 1000L;

    private static final String BACKUP_FILENAME = ".cpic_pro_pass.dat";
    private static final String SALT = "C_PIC_PRO_PASS_SALT_V1";
    private static final String APP_TAG = "c_pic";

    public interface Listener {
        /** Se invoca en el hilo principal cuando cambia el estado del pase. */
        void onPassStateChanged();
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    @Nullable
    private Listener listener;
    private long pendingRestoredExpireTime;

    public ProPassManager(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!hasActivePass()) {
            restoreFromSignedBackup();
            restoreFromFirestore();
        }
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
        if (listener != null && pendingRestoredExpireTime > System.currentTimeMillis()) {
            long restored = pendingRestoredExpireTime;
            pendingRestoredExpireTime = 0L;
            mainHandler.post(() -> {
                if (this.listener != null && restored > System.currentTimeMillis()) {
                    this.listener.onPassStateChanged();
                }
            });
        }
    }

    /**
     * Activa (o renueva) el pase por 15 minutos desde el momento actual.
     *
     * @return la marca de tiempo de expiración resultante.
     */
    public synchronized long activatePass() {
        long expireTime = System.currentTimeMillis() + PASS_DURATION_MS;
        prefs.edit().putLong(KEY_EXPIRE_TIME, expireTime).apply();
        saveSignedBackup(expireTime);
        saveToFirestore(expireTime);
        notifyListener();
        return expireTime;
    }

    public boolean hasActivePass() {
        return System.currentTimeMillis() < getExpireTime();
    }

    public long getExpireTime() {
        return prefs.getLong(KEY_EXPIRE_TIME, 0L);
    }

    public long getRemainingMs() {
        return Math.max(0L, getExpireTime() - System.currentTimeMillis());
    }

    /**
     * Minutos restantes redondeados hacia arriba. Mientras el pase está activo
     * nunca devuelve 0: la interfaz muestra "1 min" hasta el vencimiento.
     */
    public int getRemainingMinutes() {
        return minutesRemaining(getExpireTime(), System.currentTimeMillis());
    }

    public String formatRemainingMinutes() {
        int minutes = getRemainingMinutes();
        if (minutes <= 0) {
            return context.getString(com.diamon.ptc.R.string.pro_pass_expired);
        }
        return context.getString(com.diamon.ptc.R.string.pro_pass_minutes, minutes);
    }

    /**
     * Indica si el usuario tiene acceso Pro, ya sea por compra permanente o
     * por un pase temporal activo.
     */
    public boolean isProActive(@Nullable BillingManager billingManager) {
        return (billingManager != null && billingManager.isAdsRemoved()) || hasActivePass();
    }

    // ──────────────────────────────────────────────────────────────
    //  Consultas estáticas (para anuncios y pantallas secundarias)
    // ──────────────────────────────────────────────────────────────

    public static boolean hasActivePass(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_EXPIRE_TIME, 0L) > System.currentTimeMillis();
    }

    public static boolean isProActive(@NonNull Context context) {
        return BillingManager.isAdsRemoved(context) || hasActivePass(context);
    }

    @VisibleForTesting
    public static int minutesRemaining(long expireTime, long now) {
        if (expireTime <= now) {
            return 0;
        }
        long remaining = expireTime - now;
        return (int) ((remaining + TimeUnit.MINUTES.toMillis(1) - 1)
                / TimeUnit.MINUTES.toMillis(1));
    }

    // ──────────────────────────────────────────────────────────────
    //  Respaldo local firmado
    // ──────────────────────────────────────────────────────────────

    private String deviceId() {
        try {
            String id = Settings.Secure.getString(
                    context.getContentResolver(), Settings.Secure.ANDROID_ID);
            return id == null || id.isEmpty() ? "unknown_device" : id;
        } catch (Exception error) {
            return "unknown_device";
        }
    }

    private String signatureFor(long expireTime) {
        try {
            String payload = deviceId() + ":" + expireTime + ":" + SALT;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte value : bytes) {
                builder.append(String.format(Locale.US, "%02x", value));
            }
            return builder.toString();
        } catch (Exception error) {
            return "";
        }
    }

    private void saveSignedBackup(long expireTime) {
        new Thread(() -> {
            try {
                File dir = context.getFilesDir();
                if (dir != null && !dir.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                }
                File backup = new File(dir, BACKUP_FILENAME);
                try (FileWriter writer = new FileWriter(backup)) {
                    writer.write(expireTime + ":" + signatureFor(expireTime));
                    writer.flush();
                }
            } catch (Exception error) {
                Log.w(TAG, "No se pudo guardar el respaldo local del pase", error);
            }
        }, "CpicProPassBackup").start();
    }

    private void restoreFromSignedBackup() {
        try {
            File backup = new File(context.getFilesDir(), BACKUP_FILENAME);
            if (!backup.exists() || !backup.canRead()) {
                return;
            }
            String line;
            try (BufferedReader reader = new BufferedReader(new FileReader(backup))) {
                line = reader.readLine();
            }
            if (line == null) {
                return;
            }
            String[] parts = line.split(":");
            if (parts.length != 2) {
                return;
            }
            long expireTime = Long.parseLong(parts[0]);
            String expected = parts[1];
            String actual = signatureFor(expireTime);
            if (expected.equals(actual) && expireTime > System.currentTimeMillis()
                    && expireTime > getExpireTime()) {
                prefs.edit().putLong(KEY_EXPIRE_TIME, expireTime).apply();
                pendingRestoredExpireTime = expireTime;
                Log.i(TAG, "Pase Pro restaurado desde el respaldo local firmado");
                notifyListener();
            }
        } catch (Exception error) {
            Log.w(TAG, "Respaldo local del pase inválido o ilegible", error);
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Respaldo en Cloud Firestore
    // ──────────────────────────────────────────────────────────────

    private FirebaseFirestore firestore() {
        // La base se creó con el ID "default" (no "(default)") para no exigir
        // facturación en el proyecto de Firebase.
        return FirebaseFirestore.getInstance(FirebaseApp.getInstance(), "default");
    }

    private void saveToFirestore(long expireTime) {
        new Thread(() -> {
            try {
                FirebaseFirestore db = firestore();
                Map<String, Object> data = new HashMap<>();
                data.put("deviceId", deviceId());
                data.put("expireTime", expireTime);
                data.put("updatedAt", FieldValue.serverTimestamp());
                data.put("active", true);
                data.put("app", APP_TAG);
                db.collection("pro_passes")
                        .document(deviceId())
                        .set(data, SetOptions.merge())
                        .addOnSuccessListener(unused ->
                                Log.d(TAG, "Pase Pro respaldado en Firestore"))
                        .addOnFailureListener(error ->
                                Log.w(TAG, "No se pudo respaldar el pase en Firestore", error));
            } catch (Throwable error) {
                Log.w(TAG, "Firestore no disponible para guardar el pase", error);
            }
        }, "CpicProPassFirestore").start();
    }

    private void restoreFromFirestore() {
        try {
            FirebaseFirestore db = firestore();
            db.collection("pro_passes")
                    .document(deviceId())
                    .get()
                    .addOnSuccessListener(snapshot -> {
                        if (snapshot == null || !snapshot.exists()) {
                            return;
                        }
                        Long expireTime = snapshot.getLong("expireTime");
                        if (expireTime == null
                                || expireTime <= System.currentTimeMillis()
                                || expireTime <= getExpireTime()) {
                            return;
                        }
                        prefs.edit().putLong(KEY_EXPIRE_TIME, expireTime).apply();
                        saveSignedBackup(expireTime);
                        pendingRestoredExpireTime = expireTime;
                        Log.i(TAG, "Pase Pro recuperado desde Firestore");
                        notifyListener();
                    })
                    .addOnFailureListener(error ->
                            Log.w(TAG, "No se pudo consultar el pase en Firestore", error));
        } catch (Throwable error) {
            Log.w(TAG, "Firestore no disponible para restaurar el pase", error);
        }
    }

    private void notifyListener() {
        if (listener != null) {
            mainHandler.post(() -> {
                if (listener != null) {
                    listener.onPassStateChanged();
                }
            });
        }
    }
}
