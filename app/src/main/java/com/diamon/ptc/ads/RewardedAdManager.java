package com.diamon.ptc.ads;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.ads.AdError;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;

import java.util.ArrayList;
import java.util.List;

/**
 * Carga y muestra el anuncio recompensado del Pase Pro de 15 minutos.
 *
 * <p>Inicializa MobileAds de forma perezosa para que el video también funcione
 * cuando el usuario tiene un pase activo y, por tanto, no se cargan banners ni
 * intersticiales. Mantiene un único anuncio precargado y lo renueva después de
 * cada visualización.</p>
 */
public final class RewardedAdManager {

    private static final String TAG = "RewardedAdManager";
    private static final long AD_TTL_MS = 45 * 60 * 1000L;
    private static final long LOAD_TIMEOUT_MS = 20_000L;

    public interface ShowCallback {
        void onUserEarnedReward();

        void onAdDismissed();

        void onUnavailable(@Nullable String message);
    }

    private static final Object INIT_LOCK = new Object();
    private static boolean initStarted;
    private static boolean initialized;
    private static final List<Runnable> INIT_WAITERS = new ArrayList<>();

    private final Context context;
    private final String adUnitId;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    private RewardedAd rewardedAd;
    private long loadedAt;
    private boolean loading;
    @Nullable
    private Activity pendingActivity;
    @Nullable
    private ShowCallback pendingCallback;
    private boolean destroyed;

    public RewardedAdManager(@NonNull Context context, @NonNull String adUnitId) {
        this.context = context.getApplicationContext();
        this.adUnitId = adUnitId;
    }

    public boolean isReady() {
        return rewardedAd != null && System.currentTimeMillis() - loadedAt < AD_TTL_MS;
    }

    /** Precarga el video sin mostrarlo. */
    public void preload() {
        if (destroyed || isReady() || loading) {
            return;
        }
        load();
    }

    /**
     * Muestra el video. Si todavía no está cargado, lo carga y lo muestra en
     * cuanto esté listo. El callback se invoca en el hilo principal.
     */
    public void show(@NonNull Activity activity,
                     @NonNull ShowCallback callback) {
        if (destroyed || activity.isFinishing() || activity.isDestroyed()) {
            callback.onUnavailable(null);
            return;
        }
        if (isReady()) {
            present(activity, callback);
            return;
        }
        pendingActivity = activity;
        pendingCallback = callback;
        if (!loading) {
            load();
        }
    }

    public void destroy() {
        destroyed = true;
        rewardedAd = null;
        pendingActivity = null;
        pendingCallback = null;
        mainHandler.removeCallbacksAndMessages(null);
    }

    // ──────────────────────────────────────────────────────────────
    //  Carga
    // ──────────────────────────────────────────────────────────────

    private void load() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::load);
            return;
        }
        if (destroyed || loading || isReady()) {
            return;
        }
        loading = true;
        ensureInitialized(context, () -> {
            if (destroyed) {
                loading = false;
                return;
            }
            RewardedAd.load(context, adUnitId, new AdRequest.Builder().build(),
                    new RewardedAdLoadCallback() {
                        @Override
                        public void onAdLoaded(@NonNull RewardedAd ad) {
                            loading = false;
                            rewardedAd = ad;
                            loadedAt = System.currentTimeMillis();
                            Log.d(TAG, "Rewarded ad loaded");
                            Activity activity = pendingActivity;
                            ShowCallback callback = pendingCallback;
                            if (activity != null && callback != null
                                    && !activity.isFinishing() && !activity.isDestroyed()) {
                                present(activity, callback);
                            }
                        }

                        @Override
                        public void onAdFailedToLoad(@NonNull LoadAdError error) {
                            loading = false;
                            rewardedAd = null;
                            Log.w(TAG, "Rewarded ad failed to load: " + error.getMessage());
                            failPending(error.getMessage());
                        }
                    });
        });
        mainHandler.postDelayed(() -> {
            if (loading) {
                loading = false;
                failPending("timeout");
            }
        }, LOAD_TIMEOUT_MS);
    }

    private void present(@NonNull Activity activity, @NonNull ShowCallback callback) {
        final RewardedAd ad = rewardedAd;
        if (ad == null) {
            callback.onUnavailable(null);
            return;
        }
        rewardedAd = null;
        pendingActivity = null;
        pendingCallback = null;

        ad.setFullScreenContentCallback(new FullScreenContentCallback() {
            @Override
            public void onAdDismissedFullScreenContent() {
                preload();
                callback.onAdDismissed();
            }

            @Override
            public void onAdFailedToShowFullScreenContent(@NonNull AdError adError) {
                Log.w(TAG, "Rewarded ad failed to show: " + adError.getMessage());
                preload();
                callback.onUnavailable(adError.getMessage());
            }
        });
        ad.show(activity, rewardItem -> callback.onUserEarnedReward());
    }

    private void failPending(@Nullable String message) {
        Activity activity = pendingActivity;
        ShowCallback callback = pendingCallback;
        pendingActivity = null;
        pendingCallback = null;
        if (callback != null) {
            callback.onUnavailable(message);
        }
        if (activity == null) {
            Log.d(TAG, "Rewarded ad unavailable: " + message);
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Inicialización única de MobileAds
    // ──────────────────────────────────────────────────────────────

    private static void ensureInitialized(Context context, Runnable action) {
        synchronized (INIT_LOCK) {
            if (initialized) {
                action.run();
                return;
            }
            INIT_WAITERS.add(action);
            if (initStarted) {
                return;
            }
            initStarted = true;
            Context appContext = context.getApplicationContext();
            MobileAds.initialize(appContext, status -> {
                synchronized (INIT_LOCK) {
                    initialized = true;
                }
                flushWaiters();
            });
        }
    }

    private static void flushWaiters() {
        List<Runnable> waiters;
        synchronized (INIT_LOCK) {
            waiters = new ArrayList<>(INIT_WAITERS);
            INIT_WAITERS.clear();
        }
        Handler mainHandler = new Handler(Looper.getMainLooper());
        for (Runnable waiter : waiters) {
            mainHandler.post(waiter);
        }
    }
}
