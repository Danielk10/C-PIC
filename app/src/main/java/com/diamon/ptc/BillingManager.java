package com.diamon.ptc;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.util.Collections;
import java.util.List;

/**
 * Gestiona la compra in-app "Pro de por vida" (producto {@code remove_ads})
 * usando Google Play Billing Library 8.3.0.
 *
 * <p>Encapsula la conexión con BillingClient, la consulta de productos,
 * el flujo de compra, el reconocimiento (acknowledge) y la restauración
 * de compras previas. Guarda un flag local en SharedPreferences para
 * decidir rápidamente si mostrar anuncios o no y si el agente ACP/SSH
 * está desbloqueado de forma permanente.</p>
 */
public class BillingManager implements PurchasesUpdatedListener {

    private static final String TAG = "BillingManager";

    /** ID del producto configurado en Google Play Console. */
    public static final String PRODUCT_ID = "remove_ads";

    private static final String PREFS_NAME = "billing_prefs";
    private static final String KEY_ADS_REMOVED = "ads_removed";

    /** Ventana anti-doble-toque para evitar lanzar dos ProxyBillingActivity seguidas. */
    private static final long LAUNCH_DEBOUNCE_MS = 2000L;

    /**
     * Google Play es el único instalador que responde correctamente al flujo
     * de compra. En instalaciones sideloaded (APK de GitHub, ADB, etc.) Play
     * Store puede devolver un PendingIntent nulo y ProxyBillingActivity de
     * billing 8.3.0 lanza NullPointerException en onCreate.
     */
    @VisibleForTesting
    static final String PLAY_STORE_PACKAGE = "com.android.vending";

    /** Callback que notifica cambios de estado y precio. */
    public interface BillingListener {
        void onAdsRemovedChanged(boolean adsRemoved);
        void onPriceLoaded(String formattedPrice);
        default void onPurchasesRestored() {}
    }

    private final Context context;
    private final BillingClient billingClient;
    @Nullable
    private BillingListener listener;
    @Nullable
    private ProductDetails removeAdsDetails;
    private boolean isServiceConnected = false;
    private long lastLaunchTimestamp = 0L;
    @Nullable
    private Boolean playInstallOverride;
    @Nullable
    private Boolean playInstallAvailableCache;

    public BillingManager(@NonNull Context context, @Nullable BillingListener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;

        // Billing 8.x/9.x requiere PendingPurchasesParams explícito con enableOneTimeProducts()
        billingClient = BillingClient.newBuilder(this.context)
                .setListener(this)
                .enablePendingPurchases(
                        PendingPurchasesParams.newBuilder()
                                .enableOneTimeProducts()
                                .build()
                )
                .build();
    }

    // ──────────────────────────────────────────────────────────────
    //  Conexión
    // ──────────────────────────────────────────────────────────────

    /** Inicia la conexión con Google Play Billing. */
    public void startConnection() {
        if (billingClient.isReady()) {
            isServiceConnected = true;
            queryActivePurchases();
            queryProducts();
            return;
        }

        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    isServiceConnected = true;
                    Log.d(TAG, "Billing client connected.");
                    // Restaurar compras existentes y obtener detalles del producto
                    queryActivePurchases();
                    queryProducts();
                } else {
                    isServiceConnected = false;
                    Log.w(TAG, "Billing setup failed: " + billingResult.getDebugMessage());
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                isServiceConnected = false;
                Log.w(TAG, "Billing service disconnected. Will retry on next request.");
            }
        });
    }

    // ──────────────────────────────────────────────────────────────
    //  Consulta de productos
    // ──────────────────────────────────────────────────────────────

    /** Consulta los detalles del producto remove_ads en Google Play. */
    private void queryProducts() {
        QueryProductDetailsParams.Product product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(PRODUCT_ID)
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(Collections.singletonList(product))
                .build();

        billingClient.queryProductDetailsAsync(params, (billingResult, queryResult) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                    && queryResult != null
                    && queryResult.getProductDetailsList() != null
                    && !queryResult.getProductDetailsList().isEmpty()) {
                removeAdsDetails = queryResult.getProductDetailsList().get(0);
                Log.d(TAG, "Product details loaded: " + removeAdsDetails.getName());
                
                ProductDetails.OneTimePurchaseOfferDetails offerDetails = removeAdsDetails.getOneTimePurchaseOfferDetails();
                if (offerDetails != null && listener != null) {
                    listener.onPriceLoaded(offerDetails.getFormattedPrice());
                }
            } else {
                removeAdsDetails = null;
                Log.w(TAG, "Failed to load product details: " + billingResult.getDebugMessage());
            }
        });
    }

    // ──────────────────────────────────────────────────────────────
    //  Flujo de compra
    // ──────────────────────────────────────────────────────────────

    /**
     * Lanza el flujo de compra de Google Play para el producto "Quitar Anuncios".
     *
     * <p>Incluye salvaguardas contra el crash interno de Google Play Billing
     * {@code ProxyBillingActivity.onCreate -> PendingIntent.getIntentSender() on null},
     * que ocurre cuando Google Play Services no entrega un PendingIntent válido en
     * dispositivos de prueba automatizada (Firebase Test Lab / Pre-Launch Report),
     * cuando el cliente no está listo, ante toques duplicados o cuando la app
     * no fue instalada desde Google Play (APK sideloaded).</p>
     *
     * @param activity Activity desde donde se lanza (necesaria para la UI de Play).
     * @return {@code true} si el flujo se lanzó correctamente,
     *         {@code false} si el producto no está disponible, el servicio no está listo
     *         o la instalación no proviene de Google Play.
     */
    public boolean launchPurchaseFlow(@NonNull Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            Log.w(TAG, "Activity not valid. Cannot launch purchase flow.");
            return false;
        }

        if (isRunningInTestLab(activity)) {
            Log.w(TAG, "Purchase flow disabled on automated test devices.");
            return false;
        }

        if (!isPlayInstallAvailable()) {
            Log.w(TAG, "Cannot launch purchase flow: app was not installed from Google Play.");
            return false;
        }

        if (removeAdsDetails == null) {
            Log.w(TAG, "Product details not available. Cannot launch purchase flow.");
            queryProducts();
            return false;
        }

        if (!billingClient.isReady()) {
            Log.w(TAG, "Billing client not ready. Reconnecting...");
            isServiceConnected = false;
            startConnection();
            return false;
        }

        long now = System.currentTimeMillis();
        if (now - lastLaunchTimestamp < LAUNCH_DEBOUNCE_MS) {
            Log.w(TAG, "Purchase flow already launched recently. Ignoring duplicate request.");
            return false;
        }

        BillingFlowParams.ProductDetailsParams productDetailsParams =
                BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(removeAdsDetails)
                        .build();

        BillingFlowParams billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(Collections.singletonList(productDetailsParams))
                .build();

        BillingResult result;
        try {
            result = billingClient.launchBillingFlow(activity, billingFlowParams);
        } catch (Throwable e) {
            Log.e(TAG, "launchBillingFlow threw an exception", e);
            return false;
        }

        boolean success = result != null
                && result.getResponseCode() == BillingClient.BillingResponseCode.OK;
        if (success) {
            lastLaunchTimestamp = now;
        }
        return success;
    }

    /**
     * Indica si el flujo de Play Billing es seguro en esta instalación.
     *
     * <p>Google Play es el único instalador que responde con un
     * {@code PendingIntent} válido. En APK sideloaded el servicio de billing
     * puede devolver un {@code PendingIntent} nulo y
     * {@code ProxyBillingActivity.onCreate} de billing 8.3.0 lanza
     * {@code NullPointerException} antes de que la app pueda capturarlo.</p>
     */
    public boolean isPlayInstallAvailable() {
        if (playInstallOverride != null) {
            return playInstallOverride;
        }
        if (playInstallAvailableCache == null) {
            playInstallAvailableCache = detectPlayInstallAvailable();
        }
        return playInstallAvailableCache;
    }

    @SuppressWarnings("deprecation")
    private boolean detectPlayInstallAvailable() {
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) {
                return false;
            }

            String installer = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                InstallSourceInfo info = pm.getInstallSourceInfo(context.getPackageName());
                if (info != null) {
                    installer = info.getInstallingPackageName();
                    if (installer == null) {
                        installer = info.getInitiatingPackageName();
                    }
                }
            } else {
                installer = pm.getInstallerPackageName(context.getPackageName());
            }

            if (!isPlayInstaller(installer)) {
                Log.w(TAG, "Play Billing blocked: installer is " + installer
                        + ", not " + PLAY_STORE_PACKAGE);
                return false;
            }

            ApplicationInfo playStore = pm.getApplicationInfo(PLAY_STORE_PACKAGE, 0);
            boolean enabled = playStore != null && playStore.enabled;
            Log.i(TAG, "Play Billing install source verified: " + installer
                    + ", Play Store enabled=" + enabled);
            return enabled;
        } catch (Exception e) {
            Log.w(TAG, "Play Billing blocked: unable to verify install source", e);
            return false;
        }
    }

    @VisibleForTesting
    static boolean isPlayInstaller(@Nullable String installerPackage) {
        return PLAY_STORE_PACKAGE.equals(installerPackage);
    }

    @VisibleForTesting
    public void setPlayInstallOverride(@Nullable Boolean playInstallOverride) {
        this.playInstallOverride = playInstallOverride;
        this.playInstallAvailableCache = playInstallOverride;
    }

    /**
     * Detecta si la app se ejecuta en Firebase Test Lab (usado también por el
     * informe previo al lanzamiento de Google Play Console).
     */
    static boolean isRunningInTestLab(@NonNull Context context) {
        try {
            ContentResolver resolver = context.getContentResolver();
            if (resolver == null) {
                return false;
            }
            return "true".equals(Settings.System.getString(resolver, "firebase.test.lab"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ──────────────────────────────────────────────────────────────
    //  Procesamiento de compras
    // ──────────────────────────────────────────────────────────────

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult billingResult,
                                   @Nullable List<Purchase> purchases) {
        int responseCode = billingResult.getResponseCode();
        lastLaunchTimestamp = 0L;

        if (responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            handlePurchases(purchases);
        } else if (responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
            Log.d(TAG, "User canceled the purchase.");
        } else if (responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
            // El usuario ya tiene la compra — restaurar el flag
            Log.d(TAG, "Item already owned. Restoring...");
            setAdsRemoved(true);
        } else {
            Log.w(TAG, "Purchase update error: " + billingResult.getDebugMessage());
        }
    }

    /**
     * Procesa la lista de compras: si contiene remove_ads, hace acknowledge
     * (si no está reconocida) y activa el flag local.
     */
    private void handlePurchases(@NonNull List<Purchase> purchases) {
        for (Purchase purchase : purchases) {
            if (purchase.getProducts().contains(PRODUCT_ID)) {
                if (purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                    if (!purchase.isAcknowledged()) {
                        acknowledgePurchase(purchase);
                    } else {
                        setAdsRemoved(true);
                    }
                } else if (purchase.getPurchaseState() == Purchase.PurchaseState.PENDING) {
                    Log.d(TAG, "Purchase is pending. Ads will be removed once completed.");
                }
            }
        }
    }

    /**
     * Reconoce (acknowledge) una compra para que Google Play no la revoque
     * automáticamente después de 3 días.
     */
    private void acknowledgePurchase(@NonNull Purchase purchase) {
        AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.getPurchaseToken())
                .build();

        billingClient.acknowledgePurchase(params, billingResult -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                Log.d(TAG, "Purchase acknowledged successfully.");
                setAdsRemoved(true);
            } else {
                Log.w(TAG, "Failed to acknowledge purchase: " + billingResult.getDebugMessage());
            }
        });
    }

    // ──────────────────────────────────────────────────────────────
    //  Restauración de compras
    // ──────────────────────────────────────────────────────────────

    /**
     * Consulta las compras activas del usuario para restaurar la compra
     * en caso de reinstalación o cambio de dispositivo.
     */
    private void queryActivePurchases() {
        QueryPurchasesParams params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build();

        billingClient.queryPurchasesAsync(params, (billingResult, purchases) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                boolean hasRemoveAds = false;
                for (Purchase purchase : purchases) {
                    if (purchase.getProducts().contains(PRODUCT_ID)
                            && purchase.getPurchaseState() == Purchase.PurchaseState.PURCHASED) {
                        hasRemoveAds = true;
                        // Acknowledge si todavía no está reconocida
                        if (!purchase.isAcknowledged()) {
                            acknowledgePurchase(purchase);
                        }
                        break;
                    }
                }
                SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                boolean previousValue = prefs.getBoolean(KEY_ADS_REMOVED, false);
                setAdsRemoved(hasRemoveAds);
                if (hasRemoveAds && !previousValue && listener != null) {
                    listener.onPurchasesRestored();
                }
            } else {
                Log.w(TAG, "Failed to query purchases: " + billingResult.getDebugMessage());
            }
        });
    }

    // ──────────────────────────────────────────────────────────────
    //  Flag local (SharedPreferences)
    // ──────────────────────────────────────────────────────────────

    /**
     * Guarda el estado de "anuncios eliminados" en SharedPreferences
     * y notifica al listener.
     */
    private void setAdsRemoved(boolean value) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean previousValue = prefs.getBoolean(KEY_ADS_REMOVED, false);

        prefs.edit().putBoolean(KEY_ADS_REMOVED, value).apply();

        // Solo notificar si el valor cambió
        if (value != previousValue && listener != null) {
            listener.onAdsRemovedChanged(value);
        }
    }

    /**
     * Comprueba si se deben mostrar anuncios.
     *
     * @param context Contexto de la aplicación.
     * @return {@code true} si se deben mostrar anuncios (no se ha comprado remove_ads),
     *         {@code false} si el usuario ya compró.
     */
    public static boolean shouldShowAds(@NonNull Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return !prefs.getBoolean(KEY_ADS_REMOVED, false);
    }

    /**
     * Indica si el usuario compró Pro de por vida. Es el inverso de
     * {@link #shouldShowAds(Context)} y no depende de que BillingClient esté
     * conectado en este momento.
     */
    public static boolean isAdsRemoved(@NonNull Context context) {
        return !shouldShowAds(context);
    }

    /** Versión de instancia de {@link #isAdsRemoved(Context)}. */
    public boolean isAdsRemoved() {
        return isAdsRemoved(context);
    }

    /**
     * Precio formateado por Google Play para la compra Pro, o {@code null} si
     * todavía no se han cargado los detalles del producto.
     */
    @Nullable
    public String getFormattedPrice() {
        ProductDetails.OneTimePurchaseOfferDetails offerDetails =
                removeAdsDetails == null ? null : removeAdsDetails.getOneTimePurchaseOfferDetails();
        return offerDetails == null ? null : offerDetails.getFormattedPrice();
    }

    /** Vuelve a consultar el producto para refrescar precio y disponibilidad. */
    public void refreshProducts() {
        queryProducts();
    }

    /**
     * Indica si los detalles del producto están cargados y disponibles para compra.
     */
    public boolean isProductAvailable() {
        return removeAdsDetails != null;
    }

    /**
     * Indica si el servicio de billing está conectado.
     */
    public boolean isServiceConnected() {
        return isServiceConnected;
    }

    /**
     * Desconecta el BillingClient. Llamar en onDestroy de la Activity.
     */
    public void destroy() {
        if (billingClient.isReady()) {
            billingClient.endConnection();
        }
    }
}
